package github.io.vv1sion.exProtect.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import github.io.vv1sion.exProtect.ExProtect;
import github.io.vv1sion.exProtect.migration.CoreProtectImporter;
import github.io.vv1sion.exProtect.migration.ImportException;
import github.io.vv1sion.exProtect.model.LookupFilter;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import github.io.vv1sion.exProtect.platform.Tasks;
import github.io.vv1sion.exProtect.text.TimeFormat;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

public final class ExProtectCommand {

    private static final long MIN_PURGE_MILLIS = TimeUnit.DAYS.toMillis(1);
    private static final long IMPORT_REPORT_MILLIS = TimeUnit.SECONDS.toMillis(10);
    private static final List<String> PERMISSIONS = List.of(
        "exprotect.reload", "exprotect.purge", "exprotect.status", "exprotect.rollback", "exprotect.restore", "exprotect.import");

    private final ExProtect plugin;

    public ExProtectCommand(ExProtect plugin) {
        this.plugin = plugin;
    }

    public LiteralCommandNode<CommandSourceStack> node() {
        return Commands.literal("exprotect")
            .requires(source -> PERMISSIONS.stream().anyMatch(source.getSender()::hasPermission))
            .executes(context -> {
                context.getSource().getSender().sendMessage(plugin.getLanguage().component("command.usage"));
                return Command.SINGLE_SUCCESS;
            })
            .then(Commands.literal("reload")
                .requires(source -> source.getSender().hasPermission("exprotect.reload"))
                .executes(this::reload))
            .then(Commands.literal("undo")
                .requires(source -> source.getSender().hasPermission("exprotect.rollback") || source.getSender().hasPermission("exprotect.restore"))
                .executes(context -> {
                    plugin.getRollbackService().undo(context.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                }))
            .then(Commands.literal("status")
                .requires(source -> source.getSender().hasPermission("exprotect.status"))
                .executes(this::status))
            .then(Commands.literal("purge")
                .requires(source -> source.getSender().hasPermission("exprotect.purge"))
                .then(Commands.argument("filter", StringArgumentType.greedyString())
                    .suggests((context, builder) -> {
                        List.of("t:30d", "t:60d", "t:90d").forEach(builder::suggest);
                        return builder.buildFuture();
                    })
                    .executes(context -> purge(context, StringArgumentType.getString(context, "filter").trim()))))
            .then(Commands.literal("import")
                .requires(source -> source.getSender().hasPermission("exprotect.import"))
                .then(Commands.literal("coreprotect")
                    .executes(context -> importCoreProtect(context.getSource().getSender()))))
            .build();
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        var sender = context.getSource().getSender();
        plugin.reload();
        sender.sendMessage(plugin.getLanguage().component("reload.done"));
        if (sender instanceof Player player) {
            PlatformAdapter.play(player, plugin.getConfig().getString("sounds.reload", ""), 1f, 1.2f);
        }
        return Command.SINGLE_SUCCESS;
    }

    private int status(CommandContext<CommandSourceStack> context) {
        var sender = context.getSource().getSender();
        Tasks.async(plugin, () -> new long[] {plugin.getRepository().approximateCount(), plugin.getDatabase().sizeBytes()})
            .whenComplete((stats, error) -> Tasks.on(plugin, sender, () -> {
                if (error != null) {
                    plugin.getLogger().log(Level.SEVERE, "Status query failed", error);
                    sender.sendMessage(plugin.getLanguage().component("error.query-failed"));
                    return;
                }
                sender.sendMessage(plugin.getLanguage().component("status.info",
                    Placeholder.unparsed("entries", String.valueOf(stats[0])),
                    Placeholder.unparsed("pending", String.valueOf(plugin.getLogWriter().pending())),
                    Placeholder.unparsed("size", String.format("%.1f", stats[1] / 1024.0 / 1024.0)),
                    Placeholder.unparsed("rollback", plugin.getRollbackService().isRunning() ? "✔" : "✘")));
            }));
        return Command.SINGLE_SUCCESS;
    }

    private int purge(CommandContext<CommandSourceStack> context, String input) {
        var sender = context.getSource().getSender();
        LookupFilter filter;
        try {
            filter = LookupParser.parse(input, explicitRadius(input) ? origin(context) : null, 0, plugin.getConfig().getInt("lookup.max-radius", 100));
        } catch (LookupException e) {
            return CommandSupport.error(plugin, sender, e.key(), e.value());
        }
        if (filter.since() == 0) {
            sender.sendMessage(plugin.getLanguage().component("error.time-required"));
            return Command.SINGLE_SUCCESS;
        }
        var before = filter.since();
        var age = System.currentTimeMillis() - before;
        if (age < MIN_PURGE_MILLIS) {
            return CommandSupport.error(plugin, sender, "error.purge-too-recent", "1d");
        }
        var criteria = new LookupFilter(filter.input(), filter.actors(), filter.excludedActors(), 0, filter.area(),
            filter.actions(), filter.targets(), filter.excludedTargets());
        var unfiltered = criteria.area() == null && criteria.actors().isEmpty() && criteria.excludedActors().isEmpty()
            && criteria.actions().isEmpty() && criteria.targets().isEmpty() && criteria.excludedTargets().isEmpty();
        sender.sendMessage(plugin.getLanguage().component("purge.started", Placeholder.unparsed("time", TimeFormat.duration(age))));
        var repository = plugin.getRepository();
        Tasks.async(plugin, () -> unfiltered ? repository.purge(before) : repository.purge(criteria, before))
            .whenComplete((removed, error) -> Tasks.on(plugin, sender, () -> done(sender, removed, error)));
        return Command.SINGLE_SUCCESS;
    }

    private static boolean explicitRadius(String input) {
        for (var token : input.split("\\s+")) {
            var lower = token.toLowerCase(Locale.ROOT);
            if (lower.startsWith("r:") || lower.startsWith("radius:")) {
                return true;
            }
        }
        return false;
    }

    private static Location origin(CommandContext<CommandSourceStack> context) {
        return context.getSource().getExecutor() instanceof Entity entity ? entity.getLocation() : null;
    }

    private int importCoreProtect(CommandSender sender) {
        var importer = plugin.getImporter();
        if (importer.isRunning()) {
            sender.sendMessage(plugin.getLanguage().component("import.running"));
            return Command.SINGLE_SUCCESS;
        }
        sender.sendMessage(plugin.getLanguage().component("import.started"));
        var started = System.currentTimeMillis();
        var lastReport = new AtomicLong(started);
        Tasks.async(plugin, () -> importer.run(progress -> {
            var now = System.currentTimeMillis();
            var previous = lastReport.get();
            if (now - previous >= IMPORT_REPORT_MILLIS && lastReport.compareAndSet(previous, now)) {
                Tasks.on(plugin, sender, () -> sender.sendMessage(plugin.getLanguage().component("import.progress",
                    Placeholder.unparsed("count", String.valueOf(progress.imported())),
                    Placeholder.unparsed("table", progress.table()))));
            }
        })).whenComplete((result, error) -> Tasks.on(plugin, sender, () -> imported(sender, result, error, started)));
        return Command.SINGLE_SUCCESS;
    }

    private void imported(CommandSender sender, CoreProtectImporter.Result result, Throwable error, long started) {
        var cause = error instanceof CompletionException completion && completion.getCause() != null ? completion.getCause() : error;
        if (cause instanceof ImportException importError) {
            CommandSupport.error(plugin, sender, importError.key(), importError.value());
            return;
        }
        if (cause != null) {
            plugin.getLogger().log(Level.SEVERE, "CoreProtect import failed", cause);
            CommandSupport.error(plugin, sender, "import.failed", String.valueOf(cause.getMessage()));
            return;
        }
        sender.sendMessage(plugin.getLanguage().component(result.cancelled() ? "import.cancelled" : "import.done",
            Placeholder.unparsed("source", result.source()),
            Placeholder.unparsed("count", String.valueOf(result.imported())),
            Placeholder.unparsed("skipped", String.valueOf(result.skipped())),
            Placeholder.unparsed("lost", String.valueOf(result.metaLost())),
            Placeholder.unparsed("time", TimeFormat.duration(System.currentTimeMillis() - started))));
        if (sender instanceof Player player) {
            PlatformAdapter.play(player, plugin.getConfig().getString("sounds.rollback-done", ""), 1f, 1f);
        }
    }

    private void done(CommandSender sender, Long removed, Throwable error) {
        if (error != null) {
            plugin.getLogger().log(Level.SEVERE, "Purge failed", error);
            sender.sendMessage(plugin.getLanguage().component("error.query-failed"));
            return;
        }
        sender.sendMessage(plugin.getLanguage().component("purge.done", Placeholder.unparsed("count", String.valueOf(removed))));
    }
}

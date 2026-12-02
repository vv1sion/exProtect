package github.io.vv1sion.exProtect;

import github.io.vv1sion.exProtect.alert.AlertNotifier;
import github.io.vv1sion.exProtect.alert.GriefDetector;
import github.io.vv1sion.exProtect.api.ExProtectApi;
import github.io.vv1sion.exProtect.command.ExProtectCommand;
import github.io.vv1sion.exProtect.command.InspectCommand;
import github.io.vv1sion.exProtect.command.LookupCommand;
import github.io.vv1sion.exProtect.command.RollbackCommand;
import github.io.vv1sion.exProtect.config.AlertSettings;
import github.io.vv1sion.exProtect.config.ConfigUpdater;
import github.io.vv1sion.exProtect.config.LoggingSettings;
import github.io.vv1sion.exProtect.inspect.InspectorService;
import github.io.vv1sion.exProtect.listener.BlockListener;
import github.io.vv1sion.exProtect.listener.BucketListener;
import github.io.vv1sion.exProtect.listener.ContainerListener;
import github.io.vv1sion.exProtect.listener.EntityListener;
import github.io.vv1sion.exProtect.listener.EnvironmentListener;
import github.io.vv1sion.exProtect.listener.ExplosionListener;
import github.io.vv1sion.exProtect.listener.FireListener;
import github.io.vv1sion.exProtect.listener.GuiListener;
import github.io.vv1sion.exProtect.listener.HopperListener;
import github.io.vv1sion.exProtect.listener.InspectorListener;
import github.io.vv1sion.exProtect.listener.InteractListener;
import github.io.vv1sion.exProtect.listener.ItemListener;
import github.io.vv1sion.exProtect.listener.KillListener;
import github.io.vv1sion.exProtect.listener.LiquidListener;
import github.io.vv1sion.exProtect.listener.MessageListener;
import github.io.vv1sion.exProtect.listener.PistonListener;
import github.io.vv1sion.exProtect.listener.SessionListener;
import github.io.vv1sion.exProtect.listener.SignListener;
import github.io.vv1sion.exProtect.migration.CoreProtectImporter;
import github.io.vv1sion.exProtect.platform.PlatformAdapter;
import github.io.vv1sion.exProtect.rollback.RollbackService;
import github.io.vv1sion.exProtect.storage.Database;
import github.io.vv1sion.exProtect.storage.LogRepository;
import github.io.vv1sion.exProtect.storage.LogWriter;
import github.io.vv1sion.exProtect.text.Language;
import github.io.vv1sion.exProtect.tracking.CauseTracker;
import github.io.vv1sion.exProtect.worldedit.WorldEditLogger;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExProtect extends JavaPlugin {

    private static final int BSTATS_PLUGIN_ID = 35310;
    private static final long PURGE_INTERVAL_MINUTES = 360;
    private static final long REJECTED_INITIAL_DELAY_SECONDS = 10;
    private static final long CLEANUP_INTERVAL_SECONDS = 30;

    private Language language;
    private volatile LoggingSettings loggingSettings;
    private volatile AlertSettings alertSettings;
    private Database database;
    private LogWriter logWriter;
    private LogRepository repository;
    private InspectorService inspector;
    private RollbackService rollbackService;
    private CauseTracker causeTracker;
    private CoreProtectImporter importer;
    private HopperListener hopperListener;
    private ExProtectApi api;
    private WorldEditLogger worldEditLogger;
    private ScheduledTask flushTask;
    private ScheduledTask purgeTask;
    private ScheduledTask cleanupTask;
    private ScheduledTask rejectedTask;
    private Metrics metrics;

    @Override
    public void onEnable() {
        ConfigUpdater.update(this, "config.yml");
        saveDefaultConfig();
        reloadConfig();

        language = new Language(this);
        try {
            database = Database.open(getConfig(), getDataFolder());
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to open the database - disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("Using " + database.dialect().displayName() + " storage.");
        repository = new LogRepository(database);
        try {
            logWriter = new LogWriter(database, getDataFolder().toPath(), getLogger());
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Failed to open the log spool - disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        inspector = new InspectorService();
        causeTracker = new CauseTracker();
        try {
            rollbackService = new RollbackService(this);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Failed to open the undo history - disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        api = new ExProtectApi(this);
        logWriter.onWritten(api.andThen(new GriefDetector(this, new AlertNotifier(this))));
        getServer().getServicesManager().register(ExProtectApi.class, api, this, ServicePriority.Normal);
        importer = new CoreProtectImporter(logWriter, repository, getDataFolder().getParentFile());

        PlatformAdapter.setFloodgateAvailable(getServer().getPluginManager().isPluginEnabled("floodgate"));

        var pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(new BlockListener(this), this);
        pluginManager.registerEvents(new BucketListener(this), this);
        pluginManager.registerEvents(new ExplosionListener(this), this);
        pluginManager.registerEvents(new FireListener(this), this);
        pluginManager.registerEvents(new LiquidListener(this), this);
        pluginManager.registerEvents(new PistonListener(this), this);
        pluginManager.registerEvents(new SignListener(this), this);
        pluginManager.registerEvents(new EnvironmentListener(this), this);
        pluginManager.registerEvents(new ContainerListener(this), this);
        hopperListener = new HopperListener(this);
        pluginManager.registerEvents(hopperListener, this);
        pluginManager.registerEvents(new EntityListener(this), this);
        pluginManager.registerEvents(new KillListener(this), this);
        pluginManager.registerEvents(new ItemListener(this), this);
        pluginManager.registerEvents(new InteractListener(this), this);
        pluginManager.registerEvents(new MessageListener(this), this);
        pluginManager.registerEvents(new SessionListener(this), this);
        pluginManager.registerEvents(new InspectorListener(this), this);
        pluginManager.registerEvents(new GuiListener(this), this);
        if (pluginManager.isPluginEnabled("WorldEdit") || pluginManager.isPluginEnabled("FastAsyncWorldEdit")) {
            worldEditLogger = new WorldEditLogger(this);
            worldEditLogger.register();
            getLogger().info("Logging WorldEdit changes.");
            if (pluginManager.isPluginEnabled("FastAsyncWorldEdit")) {
                getLogger().warning("FastAsyncWorldEdit detected: block changes are logged through its batch pipeline, block entity data changes and spawned entities cannot be logged.");
            }
        }

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            var commands = event.registrar();
            commands.register(new InspectCommand(this).node(), "Toggle the block inspector", List.of("ins"));
            commands.register(new LookupCommand(this).node(), "Look up logged changes", List.of("lu"));
            commands.register(new RollbackCommand(this, true).node(), "Roll back logged changes", List.of("rb"));
            commands.register(new RollbackCommand(this, false).node(), "Restore rolled back changes", List.of("rs"));
            commands.register(new ExProtectCommand(this).node(), "exProtect administration", List.of("ep"));
        });

        applyConfig();

        metrics = new Metrics(this, BSTATS_PLUGIN_ID);
        var storageType = database.dialect().displayName();
        metrics.addCustomChart(new SimplePie("storage_type", () -> storageType));
    }

    public void reload() {
        ConfigUpdater.update(this, "config.yml");
        reloadConfig();
        language.reload();
        applyConfig();
    }

    private void applyConfig() {
        loggingSettings = LoggingSettings.from(getConfig());
        alertSettings = AlertSettings.from(getConfig());
        logWriter.setBatchSize(getConfig().getInt("logging.batch-size", 1000));
        logWriter.setMaxQueue(getConfig().getInt("logging.max-queue", 500000));
        logWriter.setJournalSyncMillis(getConfig().getLong("logging.journal-sync-millis", 20));
        cancelTasks();
        var interval = Math.max(50, getConfig().getLong("logging.flush-interval-millis", 500));
        var scheduler = getServer().getAsyncScheduler();
        flushTask = scheduler.runAtFixedRate(this, task -> {
            hopperListener.drain();
            logWriter.flush();
        }, interval, interval, TimeUnit.MILLISECONDS);
        purgeTask = scheduler.runAtFixedRate(this, task -> purge(), 1, PURGE_INTERVAL_MINUTES, TimeUnit.MINUTES);
        var retryMinutes = Math.max(1, getConfig().getLong("logging.rejected-retry-minutes", 30));
        rejectedTask = scheduler.runAtFixedRate(this, task -> logWriter.requeueRejected(),
            REJECTED_INITIAL_DELAY_SECONDS, retryMinutes * 60, TimeUnit.SECONDS);
        cleanupTask = scheduler.runAtFixedRate(this, task -> causeTracker.cleanup(),
            CLEANUP_INTERVAL_SECONDS, CLEANUP_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void purge() {
        var days = getConfig().getInt("retention-days", 30);
        if (days <= 0) {
            return;
        }
        try {
            var removed = repository.purge(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days));
            if (removed > 0) {
                getLogger().info("Purged " + removed + " log entries older than " + days + " days.");
            }
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to purge old log entries", e);
        }
    }

    private void cancelTasks() {
        for (var task : new ScheduledTask[] {flushTask, purgeTask, cleanupTask, rejectedTask}) {
            if (task != null) {
                task.cancel();
            }
        }
    }

    @Override
    public void onDisable() {
        if (metrics != null) {
            metrics.shutdown();
            metrics = null;
        }
        getServer().getServicesManager().unregisterAll(this);
        if (worldEditLogger != null) {
            worldEditLogger.unregister();
            worldEditLogger = null;
        }
        cancelTasks();
        if (importer != null) {
            importer.cancel();
        }
        if (logWriter != null) {
            if (hopperListener != null) {
                hopperListener.drain();
            }
            logWriter.shutdown();
            if (logWriter.pending() > 0) {
                getLogger().warning(logWriter.pending() + " log entries were spooled to disk and will be written on the next start.");
            }
        }
        if (causeTracker != null) {
            causeTracker.clear();
        }
        if (database != null) {
            try {
                database.close();
            } catch (SQLException e) {
                getLogger().log(Level.SEVERE, "Failed to close the database", e);
            }
        }
    }

    public Language getLanguage() {
        return language;
    }

    public LoggingSettings getLoggingSettings() {
        return loggingSettings;
    }

    public Database getDatabase() {
        return database;
    }

    public AlertSettings getAlertSettings() {
        return alertSettings;
    }

    public LogWriter getLogWriter() {
        return logWriter;
    }

    public LogRepository getRepository() {
        return repository;
    }

    public InspectorService getInspector() {
        return inspector;
    }

    public RollbackService getRollbackService() {
        return rollbackService;
    }

    public CauseTracker getCauseTracker() {
        return causeTracker;
    }

    public CoreProtectImporter getImporter() {
        return importer;
    }

    public ExProtectApi getApi() {
        return api;
    }
}

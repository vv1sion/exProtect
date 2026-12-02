package github.io.vv1sion.exProtect.model;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public enum Action {

    BREAK(0, "break", Kind.BLOCK),
    PLACE(1, "place", Kind.BLOCK),
    CONTAINER_ADD(2, "container-add", Kind.CONTAINER),
    CONTAINER_REMOVE(3, "container-remove", Kind.CONTAINER),
    KILL(4, "kill", Kind.ENTITY),
    SIGN(5, "sign", Kind.BLOCK),
    ENTITY_PLACE(6, "entity-place", Kind.ENTITY),
    ENTITY_BREAK(7, "entity-break", Kind.ENTITY),
    CHAT(8, "chat", Kind.MESSAGE),
    COMMAND(9, "command", Kind.MESSAGE),
    JOIN(10, "join", Kind.SESSION),
    QUIT(11, "quit", Kind.SESSION),
    DROP(12, "drop", Kind.ITEM),
    PICKUP(13, "pickup", Kind.ITEM),
    INTERACT(14, "click", Kind.INTERACT);

    public enum Kind {
        BLOCK, CONTAINER, ENTITY, MESSAGE, SESSION, ITEM, INTERACT;

        public boolean rollbackable() {
            return this == BLOCK || this == CONTAINER || this == ENTITY;
        }
    }

    private static final Map<String, Set<Action>> ALIASES = Map.ofEntries(
        Map.entry("break", EnumSet.of(BREAK)),
        Map.entry("place", EnumSet.of(PLACE)),
        Map.entry("block", EnumSet.of(BREAK, PLACE)),
        Map.entry("sign", EnumSet.of(SIGN)),
        Map.entry("add", EnumSet.of(CONTAINER_ADD)),
        Map.entry("remove", EnumSet.of(CONTAINER_REMOVE)),
        Map.entry("container", EnumSet.of(CONTAINER_ADD, CONTAINER_REMOVE)),
        Map.entry("kill", EnumSet.of(KILL)),
        Map.entry("entity", EnumSet.of(KILL, ENTITY_PLACE, ENTITY_BREAK)),
        Map.entry("chat", EnumSet.of(CHAT)),
        Map.entry("command", EnumSet.of(COMMAND)),
        Map.entry("session", EnumSet.of(JOIN, QUIT)),
        Map.entry("item", EnumSet.of(DROP, PICKUP)),
        Map.entry("drop", EnumSet.of(DROP)),
        Map.entry("pickup", EnumSet.of(PICKUP)),
        Map.entry("click", EnumSet.of(INTERACT))
    );
    private static final Action[] BY_ID = new Action[values().length];

    static {
        for (var action : values()) {
            BY_ID[action.id] = action;
        }
    }

    private final int id;
    private final String key;
    private final Kind kind;

    Action(int id, String key, Kind kind) {
        this.id = id;
        this.key = key;
        this.kind = kind;
    }

    public int id() {
        return id;
    }

    public String key() {
        return key;
    }

    public Kind kind() {
        return kind;
    }

    public boolean rollbackable() {
        return kind.rollbackable();
    }

    public boolean isContainer() {
        return kind == Kind.CONTAINER;
    }

    public boolean isEntity() {
        return kind == Kind.ENTITY;
    }

    public static Action byId(int id) {
        if (id < 0 || id >= BY_ID.length || BY_ID[id] == null) {
            throw new IllegalArgumentException("Unknown action id " + id);
        }
        return BY_ID[id];
    }

    public static Set<Action> byAlias(String alias) {
        return ALIASES.get(alias.toLowerCase(Locale.ROOT));
    }

    public static List<String> aliases() {
        return ALIASES.keySet().stream().sorted().toList();
    }
}

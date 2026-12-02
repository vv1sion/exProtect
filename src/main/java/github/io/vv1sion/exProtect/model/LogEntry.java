package github.io.vv1sion.exProtect.model;

public record LogEntry(
    long id,
    long time,
    String actor,
    String world,
    int x,
    int y,
    int z,
    Action action,
    String oldData,
    String newData,
    int amount,
    byte[] item,
    byte[] meta,
    boolean rolledBack
) {
}

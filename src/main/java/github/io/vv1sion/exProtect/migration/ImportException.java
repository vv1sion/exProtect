package github.io.vv1sion.exProtect.migration;

public final class ImportException extends Exception {

    private final String key;
    private final String value;

    public ImportException(String key, String value) {
        super(key + ": " + value);
        this.key = key;
        this.value = value;
    }

    public String key() {
        return key;
    }

    public String value() {
        return value;
    }
}

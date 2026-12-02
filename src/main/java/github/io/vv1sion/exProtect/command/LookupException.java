package github.io.vv1sion.exProtect.command;

public final class LookupException extends Exception {

    private final String key;
    private final String value;

    public LookupException(String key, String value) {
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

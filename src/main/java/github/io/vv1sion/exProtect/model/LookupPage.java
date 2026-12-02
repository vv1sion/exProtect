package github.io.vv1sion.exProtect.model;

import java.util.List;

public record LookupPage(int total, int page, int pageSize, List<LogEntry> entries) {

    public int pages() {
        return Math.max(1, (total + pageSize - 1) / pageSize);
    }

    public boolean hasPrevious() {
        return page > 0;
    }

    public boolean hasNext() {
        return (page + 1) * pageSize < total;
    }
}

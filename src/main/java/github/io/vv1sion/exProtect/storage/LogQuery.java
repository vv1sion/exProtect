package github.io.vv1sion.exProtect.storage;

import github.io.vv1sion.exProtect.model.Action;
import github.io.vv1sion.exProtect.model.LookupFilter;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

final class LogQuery {

    static final String FROM = " FROM ep_log l"
        + " JOIN ep_actor a ON a.id = l.actor"
        + " JOIN ep_world w ON w.id = l.world"
        + " LEFT JOIN ep_data od ON od.id = l.old_data"
        + " LEFT JOIN ep_data nd ON nd.id = l.new_data";

    private final StringBuilder where = new StringBuilder(" WHERE 1 = 1");
    private final List<Object> params = new ArrayList<>();

    static LogQuery of(LookupFilter filter, Dialect dialect) {
        var query = new LogQuery();
        if (filter.since() > 0) {
            query.and("l.time >= ?", filter.since());
        }
        var area = filter.area();
        if (area != null) {
            query.and("w.ref = ?", area.world());
            if (!area.wholeWorld()) {
                query.and("l.x BETWEEN ? AND ?", area.x() - area.radius(), area.x() + area.radius());
                query.and("l.z BETWEEN ? AND ?", area.z() - area.radius(), area.z() + area.radius());
                query.and("l.y BETWEEN ? AND ?", area.y() - area.radius(), area.y() + area.radius());
            }
        }
        if (!filter.actors().isEmpty()) {
            query.and("l.actor IN (SELECT id FROM ep_actor WHERE " + dialect.caseInsensitive("name") + " IN (" + placeholders(filter.actors().size()) + "))",
                filter.actors().toArray());
        }
        if (!filter.excludedActors().isEmpty()) {
            query.and("l.actor NOT IN (SELECT id FROM ep_actor WHERE " + dialect.caseInsensitive("name") + " IN (" + placeholders(filter.excludedActors().size()) + "))",
                filter.excludedActors().toArray());
        }
        if (!filter.actions().isEmpty()) {
            query.actions(filter.actions());
        }
        if (!filter.targets().isEmpty()) {
            query.targets(filter.targets(), false);
        }
        if (!filter.excludedTargets().isEmpty()) {
            query.targets(filter.excludedTargets(), true);
        }
        return query;
    }

    LogQuery actions(Collection<Action> actions) {
        var ids = actions.stream().map(Action::id).toArray();
        return and("l.action IN (" + placeholders(ids.length) + ")", ids);
    }

    private void targets(List<String> refs, boolean exclude) {
        var clauses = new ArrayList<String>();
        var values = new ArrayList<Object>();
        for (var ref : refs) {
            clauses.add("ref = ? OR ref LIKE ? ESCAPE '!'");
            Collections.addAll(values, ref, escapeLike(ref) + "[%");
        }
        var ids = "(SELECT id FROM ep_data WHERE " + String.join(" OR ", clauses) + ")";
        var bothColumns = new ArrayList<>(values);
        bothColumns.addAll(values);
        if (exclude) {
            and("(l.old_data IS NULL OR l.old_data NOT IN " + ids + ") AND (l.new_data IS NULL OR l.new_data NOT IN " + ids + ")",
                bothColumns.toArray());
        } else {
            and("(l.old_data IN " + ids + " OR l.new_data IN " + ids + ")", bothColumns.toArray());
        }
    }

    LogQuery and(String clause, Object... values) {
        where.append(" AND ").append(clause);
        Collections.addAll(params, values);
        return this;
    }

    String where() {
        return where.toString();
    }

    int bind(PreparedStatement statement) throws SQLException {
        for (var i = 0; i < params.size(); i++) {
            statement.setObject(i + 1, params.get(i));
        }
        return params.size();
    }

    static String placeholders(int count) {
        return String.join(", ", Collections.nCopies(count, "?"));
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}

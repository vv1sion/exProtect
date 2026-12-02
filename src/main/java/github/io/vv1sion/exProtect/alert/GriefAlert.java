package github.io.vv1sion.exProtect.alert;

import github.io.vv1sion.exProtect.model.Actor;
import java.util.Set;

public record GriefAlert(Rule rule, Actor actor, int count, Set<String> owners, String world, int x, int y, int z) {

    public enum Rule {
        FOREIGN_BLOCKS("alerts.foreign-blocks"),
        FOREIGN_CONTAINERS("alerts.foreign-containers");

        private final String languageKey;

        Rule(String languageKey) {
            this.languageKey = languageKey;
        }

        public String languageKey() {
            return languageKey;
        }
    }
}

package github.io.vv1sion.exProtect.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import github.io.vv1sion.exProtect.model.Action;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class LookupParserTest {

    @Test
    void parsesUsersTimeAndActions() throws LookupException {
        var before = System.currentTimeMillis();
        var filter = LookupParser.parse("u:Steve,#tnt t:2h a:block,kill", null, 10, 100);

        assertEquals(List.of("Steve", "#tnt"), filter.actors());
        assertEquals(Set.of(Action.BREAK, Action.PLACE, Action.KILL), filter.actions());
        assertTrue(filter.since() <= before - TimeUnit.HOURS.toMillis(2) + 1000);
        assertNull(filter.area());
    }

    @Test
    void emptyInputMatchesEverything() throws LookupException {
        var filter = LookupParser.parse("   ", null, 10, 100);

        assertEquals(0, filter.since());
        assertTrue(filter.actors().isEmpty());
        assertTrue(filter.actions().isEmpty());
    }

    @Test
    void reportsTheFailingToken() {
        assertKey("error.unknown-param", "x:1");
        assertKey("error.unknown-param", "u:");
        assertKey("error.invalid-time", "t:soon");
        assertKey("error.invalid-action", "a:fly");
        assertKey("error.console-radius", "r:10");
        assertKey("error.invalid-block", "b:not_a_block");
    }

    @Test
    void parsesBlocksEntitiesAndExclusions() throws LookupException {
        var filter = LookupParser.parse("b:stone,villager e:dirt,Griefer,#tnt", null, 10, 100);

        assertEquals(List.of("minecraft:stone", "minecraft:villager"), filter.targets());
        assertEquals(List.of("minecraft:dirt"), filter.excludedTargets());
        assertEquals(List.of("Griefer", "#tnt"), filter.excludedActors());
    }

    @Test
    void namedWorldRadiusWorksWithoutOrigin() throws LookupException {
        var filter = LookupParser.parse("r:#world_nether", null, 10, 100);

        assertEquals("world_nether", filter.area().world());
        assertTrue(filter.area().wholeWorld());
    }

    @Test
    void entityAliasCoversAllEntityActions() throws LookupException {
        var filter = LookupParser.parse("a:entity,session", null, 10, 100);

        assertEquals(Set.of(Action.KILL, Action.ENTITY_PLACE, Action.ENTITY_BREAK, Action.JOIN, Action.QUIT), filter.actions());
    }

    private static void assertKey(String key, String input) {
        var error = assertThrows(LookupException.class, () -> LookupParser.parse(input, null, 10, 100));
        assertEquals(key, error.key());
    }
}

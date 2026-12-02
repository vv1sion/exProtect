package github.io.vv1sion.exProtect.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RadiusSuggestionTest {

    private static final Area ORIGIN = new Area("world", 0, 64, 0, 10);

    @Test
    void roundsUpToTheNextStepAndUsesTheLargestAxis() {
        var suggestion = RadiusSuggestion.of(ORIGIN, 12, 64, -37, 100);

        assertEquals(37, suggestion.distance());
        assertEquals("r:40", suggestion.token());
        assertEquals(40, suggestion.area().radius());
    }

    @Test
    void fallsBackToTheWholeWorldBeyondTheMaximum() {
        var suggestion = RadiusSuggestion.of(ORIGIN, 250, 64, 0, 100);

        assertEquals("r:#world", suggestion.token());
        assertTrue(suggestion.area().wholeWorld());
    }

    @Test
    void replacesAnExistingRadiusAndKeepsOtherParameters() {
        var suggestion = RadiusSuggestion.of(ORIGIN, 20, 64, 0, 100);
        var filter = new LookupFilter("t:1m r:10 u:Steve", List.of("Steve"), List.of(), 1, ORIGIN, Set.of(), List.of(), List.of());

        var widened = suggestion.apply(filter);

        assertEquals("t:1m u:Steve r:20", widened.input());
        assertEquals(20, widened.area().radius());
        assertEquals(List.of("Steve"), widened.actors());
    }
}

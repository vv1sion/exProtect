package github.io.vv1sion.exProtect.text;

import github.io.vv1sion.exProtect.model.RadiusSuggestion;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

public final class RadiusHints {

    private RadiusHints() {
    }

    public static TagResolver placeholders(RadiusSuggestion suggestion) {
        return TagResolver.resolver(
            Placeholder.unparsed("radius", String.valueOf(suggestion.radius())),
            Placeholder.unparsed("distance", String.valueOf(suggestion.distance())),
            Placeholder.unparsed("suggestion", suggestion.token()));
    }
}

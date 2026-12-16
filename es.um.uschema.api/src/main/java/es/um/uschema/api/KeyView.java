package es.um.uschema.api;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable read-only view of a U-Schema {@code Key}.
 */
public record KeyView(
        Optional<String> name,
        List<String> attributeNames,
        List<Integer> variationIds) {

    /** Normalizes and defensively copies key view components. */
    public KeyView {
        name = Objects.requireNonNullElse(name, Optional.empty());
        attributeNames = List.copyOf(Objects.requireNonNullElse(attributeNames, List.of()));
        variationIds = List.copyOf(Objects.requireNonNullElse(variationIds, List.of()));
    }

    /** Returns {@code true} if the key spans more than one attribute. */
    public boolean isComposite() {
        return attributeNames.size() > 1;
    }
}

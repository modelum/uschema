package es.um.uschema.api;

import java.util.List;
import java.util.Objects;

/**
 * Immutable read-only view of a U-Schema {@code Attribute}, either within a single
 * {@link VariationView} or consolidated across all variations of a {@link SchemaTypeView}.
 */
public record AttributeView(
        String name,
        DataTypeView type,
        boolean optional,
        boolean key,
        List<String> referencedEntities,
        List<Integer> variationIds) {

    /** Validates and defensively copies attribute view components. */
    public AttributeView {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(type, "type must not be null");
        referencedEntities = List.copyOf(Objects.requireNonNullElse(referencedEntities, List.of()));
        variationIds = List.copyOf(Objects.requireNonNullElse(variationIds, List.of()));
    }

    /** Returns {@code true} if this attribute backs at least one reference. */
    public boolean isForeignKey() {
        return !referencedEntities.isEmpty();
    }
}

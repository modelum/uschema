package es.um.uschema.api;

import java.util.List;
import java.util.Objects;

/**
 * Immutable read-only view of a U-Schema {@code Aggregate} (embedded/nested structural variations).
 */
public record AggregateView(
        String name,
        String sourceEntity,
        List<String> targetEntities,
        List<VariationRef> targetVariations,
        Cardinality cardinality,
        boolean optional,
        List<Integer> variationIds) {

    /** Normalizes and defensively copies aggregate view components. */
    public AggregateView {
        name = Objects.requireNonNullElse(name, "");
        Objects.requireNonNull(sourceEntity, "sourceEntity must not be null");
        targetEntities = List.copyOf(Objects.requireNonNullElse(targetEntities, List.of()));
        targetVariations = List.copyOf(Objects.requireNonNullElse(targetVariations, List.of()));
        cardinality = Objects.requireNonNullElse(cardinality, Cardinality.unspecified());
        variationIds = List.copyOf(Objects.requireNonNullElse(variationIds, List.of()));
    }
}

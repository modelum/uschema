package es.um.uschema.api;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable read-only view of a U-Schema {@code Reference}.
 */
public record ReferenceView(
        String name,
        String sourceEntity,
        String targetEntity,
        Cardinality cardinality,
        Optional<String> oppositeName,
        List<String> backingAttributes,
        List<String> featuredByRelationshipTypes,
        List<Integer> variationIds) {

    /** Validates and defensively copies reference view components. */
    public ReferenceView {
        name = Objects.requireNonNullElse(name, "");
        Objects.requireNonNull(sourceEntity, "sourceEntity must not be null");
        Objects.requireNonNull(targetEntity, "targetEntity must not be null");
        cardinality = Objects.requireNonNullElse(cardinality, Cardinality.unspecified());
        oppositeName = Objects.requireNonNullElse(oppositeName, Optional.empty());
        backingAttributes = List.copyOf(Objects.requireNonNullElse(backingAttributes, List.of()));
        featuredByRelationshipTypes = List.copyOf(Objects.requireNonNullElse(featuredByRelationshipTypes, List.of()));
        variationIds = List.copyOf(Objects.requireNonNullElse(variationIds, List.of()));
    }
}

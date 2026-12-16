package es.um.uschema.api;

import java.util.List;
import java.util.Objects;

/**
 * High-level structural summary of a {@link SchemaView}.
 */
public record SchemaSummary(
        String schemaName,
        int entityCount,
        int rootEntityCount,
        int relationshipTypeCount,
        int totalVariations,
        int totalAttributes,
        int totalReferences,
        int totalAggregates,
        List<String> entityNames,
        List<String> rootEntityNames,
        List<String> relationshipTypeNames) {

    /** Validates and defensively copies schema summary components. */
    public SchemaSummary {
        Objects.requireNonNull(schemaName, "schemaName must not be null");
        entityNames = List.copyOf(Objects.requireNonNullElse(entityNames, List.of()));
        rootEntityNames = List.copyOf(Objects.requireNonNullElse(rootEntityNames, List.of()));
        relationshipTypeNames = List.copyOf(Objects.requireNonNullElse(relationshipTypeNames, List.of()));
    }
}

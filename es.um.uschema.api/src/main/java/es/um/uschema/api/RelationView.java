package es.um.uschema.api;

import java.util.List;
import java.util.Objects;

/**
 * Unified read-only view of a relationship involving an {@link EntityView}, covering
 * {@link RelationKind#REFERENCE}, {@link RelationKind#AGGREGATE}, and {@link RelationKind#INHERITANCE}
 * in both {@link RelationDirection#OUTGOING} and {@link RelationDirection#INCOMING} directions.
 */
public record RelationView(
        RelationKind kind,
        RelationDirection direction,
        String name,
        String sourceEntity,
        String targetEntity,
        Cardinality cardinality,
        boolean optional,
        List<String> backingAttributes,
        List<String> featuredByRelationshipTypes) {

    /** Validates and defensively copies relation view components. */
    public RelationView {
        Objects.requireNonNull(kind, "kind must not be null");
        Objects.requireNonNull(direction, "direction must not be null");
        name = Objects.requireNonNullElse(name, "");
        Objects.requireNonNull(sourceEntity, "sourceEntity must not be null");
        Objects.requireNonNull(targetEntity, "targetEntity must not be null");
        cardinality = Objects.requireNonNullElse(cardinality, Cardinality.unspecified());
        backingAttributes = List.copyOf(Objects.requireNonNullElse(backingAttributes, List.of()));
        featuredByRelationshipTypes = List.copyOf(Objects.requireNonNullElse(featuredByRelationshipTypes, List.of()));
    }

    /**
     * Returns the name of the other entity participating in this relation relative to {@link #direction()}.
     */
    public String otherEntity() {
        return direction == RelationDirection.OUTGOING ? targetEntity : sourceEntity;
    }
}

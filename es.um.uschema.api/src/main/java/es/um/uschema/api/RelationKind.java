package es.um.uschema.api;

/**
 * Classification of relationships between entities in a U-Schema model.
 */
public enum RelationKind {
    /** Logical reference ({@code Reference}) from one entity to another. */
    REFERENCE,
    /** Structural embedding/containment ({@code Aggregate}) of another entity's variations. */
    AGGREGATE,
    /** Generalization/specialization ({@code SchemaType.parents}) between entities. */
    INHERITANCE
}

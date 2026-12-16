package es.um.uschema.api;

/**
 * Direction of a {@link RelationView} relative to the queried {@link EntityView}.
 */
public enum RelationDirection {
    /** The queried entity is the source of the relation. */
    OUTGOING,
    /** The queried entity is the target of the relation. */
    INCOMING
}

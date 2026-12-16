package es.um.uschema.api;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Reference;

/**
 * Immutable read-only view of a U-Schema {@link EntityType}, offering both per-variation
 * detail and consolidated entity-level features and relationships (outgoing and incoming).
 *
 * <p>This view is an immutable snapshot taken at construction time; subsequent mutations
 * to the underlying EMF model do not affect the view.
 */
public final class EntityView implements SchemaTypeView {

    private final EntityType delegate;
    private final String name;
    private final boolean root;
    private final List<VariationView> variations;
    private final List<AttributeView> attributes;
    private final List<KeyView> keys;
    private final List<ReferenceView> references;
    private final List<AggregateView> aggregates;

    private SchemaView schema;
    private List<SchemaTypeView> parents = List.of();
    private List<SchemaTypeView> subtypes = List.of();
    private List<RelationView> outgoingRelations = List.of();
    private List<RelationView> incomingRelations = List.of();
    private List<EntityView> relatedEntities = List.of();

    EntityView(EntityType delegate) {
        this(delegate, Map.of());
    }

    EntityView(EntityType delegate, Map<Reference, String> inferredOpposites) {
        this.delegate = Objects.requireNonNull(delegate, "entityType must not be null");
        this.name = Objects.requireNonNullElse(delegate.getName(), "");
        this.root = delegate.isRoot();
        this.variations = FeatureConsolidator.buildVariations(delegate, inferredOpposites);
        this.attributes = FeatureConsolidator.consolidateAttributes(variations);
        this.keys = FeatureConsolidator.consolidateKeys(variations);
        this.references = FeatureConsolidator.consolidateReferences(variations);
        this.aggregates = FeatureConsolidator.consolidateAggregates(variations);
    }

    void bind(
            SchemaView schema,
            List<SchemaTypeView> parents,
            List<SchemaTypeView> subtypes,
            List<RelationView> outgoingRelations,
            List<RelationView> incomingRelations,
            List<EntityView> relatedEntities) {
        this.schema = Objects.requireNonNull(schema, "schema must not be null");
        this.parents = List.copyOf(parents);
        this.subtypes = List.copyOf(subtypes);
        this.outgoingRelations = List.copyOf(outgoingRelations);
        this.incomingRelations = List.copyOf(incomingRelations);
        this.relatedEntities = List.copyOf(relatedEntities);
    }

    /** Returns the entity name. */
    @Override
    public String getName() {
        return name;
    }

    /** Returns {@code true} if this entity is marked as root in the schema. */
    public boolean isRoot() {
        return root;
    }

    /** Returns the immutable list of direct parent types. */
    @Override
    public List<SchemaTypeView> getParents() {
        return parents;
    }

    /** Returns the immutable list of direct subtypes. */
    @Override
    public List<SchemaTypeView> getSubtypes() {
        return subtypes;
    }

    /** Returns all structural variations declared on this entity. */
    @Override
    public List<VariationView> getVariations() {
        return variations;
    }

    /**
     * Returns the first variation with the given {@code variationId} in declaration order,
     * or {@link Optional#empty()} if none exists.
     *
     * <p>When variation IDs are repeated or omitted (defaulting to {@code 0}), only the
     * first match is returned; use {@link #findVariations(int)} to retrieve all matches
     * or detect ambiguity.
     */
    @Override
    public Optional<VariationView> findVariation(int variationId) {
        return variations.stream()
                .filter(v -> v.getVariationId() == variationId)
                .findFirst();
    }

    /** Returns the consolidated local attributes declared on this entity. */
    @Override
    public List<AttributeView> getAttributes() {
        return attributes;
    }

    /** Finds a consolidated local attribute by exact name or unique case-insensitive fallback. */
    @Override
    public Optional<AttributeView> findAttribute(String attrName) {
        return FeatureConsolidator.findAttribute(attributes, attrName);
    }

    /** Returns the consolidated local keys declared on this entity. */
    @Override
    public List<KeyView> getKeys() {
        return keys;
    }

    /** Returns the consolidated local references declared on this entity. */
    @Override
    public List<ReferenceView> getReferences() {
        return references;
    }

    /** Returns the consolidated local aggregates declared on this entity. */
    @Override
    public List<AggregateView> getAggregates() {
        return aggregates;
    }

    /** Returns all outgoing relations originating from this entity. */
    public List<RelationView> getOutgoingRelations() {
        return outgoingRelations;
    }

    /** Returns all incoming relations targeting this entity. */
    public List<RelationView> getIncomingRelations() {
        return incomingRelations;
    }

    /**
     * Returns all relationships (outgoing and incoming) involving this entity.
     */
    public List<RelationView> getRelations() {
        return Stream.concat(outgoingRelations.stream(), incomingRelations.stream()).toList();
    }

    /**
     * Returns all relationships involving this entity filtered by {@link RelationKind}.
     */
    public List<RelationView> getRelations(RelationKind kind) {
        Objects.requireNonNull(kind, "kind must not be null");
        return Stream.concat(outgoingRelations.stream(), incomingRelations.stream())
                .filter(r -> r.kind() == kind)
                .toList();
    }

    /**
     * Returns all distinct entities connected to this entity via outgoing or incoming relations.
     */
    public List<EntityView> getRelatedEntities() {
        return relatedEntities;
    }

    /**
     * Returns {@code true} if {@code targetEntity} is reachable from this entity via zero or more
     * outgoing relations of any {@link RelationKind}.
     */
    public boolean canReach(String targetEntity) {
        return schema.canReach(name, targetEntity);
    }

    /**
     * Returns {@code true} if {@code targetEntity} is reachable from this entity via zero or more
     * outgoing relations whose kind is in {@code allowedKinds}.
     */
    public boolean canReach(String targetEntity, Set<RelationKind> allowedKinds) {
        return schema.canReach(name, targetEntity, allowedKinds);
    }

    /**
     * Finds a shortest path of outgoing {@link RelationView}s from this entity to
     * {@code targetEntity}, following relations of any {@link RelationKind}.
     */
    public Optional<List<RelationView>> findShortestPath(String targetEntity) {
        return schema.findShortestPath(name, targetEntity);
    }

    /**
     * Finds a shortest path of outgoing {@link RelationView}s from this entity to
     * {@code targetEntity}, following only relations whose kind is in {@code allowedKinds}.
     */
    public Optional<List<RelationView>> findShortestPath(String targetEntity, Set<RelationKind> allowedKinds) {
        return schema.findShortestPath(name, targetEntity, allowedKinds);
    }

    /**
     * Returns all distinct entities reachable from this entity via one or more outgoing relations
     * of any {@link RelationKind} in BFS order. This entity itself is included only if reachable
     * via a non-empty cycle.
     */
    public List<EntityView> reachableEntities() {
        return schema.reachableEntities(name);
    }

    /**
     * Returns all distinct entities reachable from this entity via one or more outgoing relations
     * whose kind is in {@code allowedKinds} in BFS order. This entity itself is included only if
     * reachable via a non-empty cycle.
     */
    public List<EntityView> reachableEntities(Set<RelationKind> allowedKinds) {
        return schema.reachableEntities(name, allowedKinds);
    }

    /**
     * Returns the underlying mutable EMF {@link EntityType} delegate.
     * Mutating the returned object does not affect this view's snapshotted state.
     */
    @Override
    public EntityType unwrap() {
        return delegate;
    }

    /** Returns a concise string representation of this entity view. */
    @Override
    public String toString() {
        return "EntityView[" + name + (isRoot() ? " (root)" : "") + ", variations=" + variations.size() + "]";
    }
}

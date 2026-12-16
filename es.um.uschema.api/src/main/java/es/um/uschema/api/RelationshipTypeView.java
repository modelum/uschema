package es.um.uschema.api;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.RelationshipType;

/**
 * Immutable read-only view of a U-Schema {@link RelationshipType} (commonly used for
 * attributed relationships in graph or ER-derived schemas).
 *
 * <p>This view is an immutable snapshot taken at construction time; subsequent mutations
 * to the underlying EMF model do not affect the view.
 */
public final class RelationshipTypeView implements SchemaTypeView {

    private final RelationshipType delegate;
    private final String name;
    private final List<VariationView> variations;
    private final List<AttributeView> attributes;
    private final List<KeyView> keys;
    private final List<ReferenceView> references;
    private final List<AggregateView> aggregates;

    private List<SchemaTypeView> parents = List.of();
    private List<SchemaTypeView> subtypes = List.of();
    private List<ReferenceView> referencingFeatures = List.of();

    RelationshipTypeView(RelationshipType delegate) {
        this(delegate, Map.of());
    }

    RelationshipTypeView(RelationshipType delegate, Map<Reference, String> inferredOpposites) {
        this.delegate = Objects.requireNonNull(delegate, "relationshipType must not be null");
        this.name = Objects.requireNonNullElse(delegate.getName(), "");
        this.variations = FeatureConsolidator.buildVariations(delegate, inferredOpposites);
        this.attributes = FeatureConsolidator.consolidateAttributes(variations);
        this.keys = FeatureConsolidator.consolidateKeys(variations);
        this.references = FeatureConsolidator.consolidateReferences(variations);
        this.aggregates = FeatureConsolidator.consolidateAggregates(variations);
    }

    void bind(
            List<SchemaTypeView> parents,
            List<SchemaTypeView> subtypes,
            List<ReferenceView> referencingFeatures) {
        this.parents = List.copyOf(parents);
        this.subtypes = List.copyOf(subtypes);
        this.referencingFeatures = List.copyOf(referencingFeatures);
    }

    /** Returns the relationship type name. */
    @Override
    public String getName() {
        return name;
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

    /** Returns all structural variations declared on this relationship type. */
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

    /** Returns the consolidated local attributes declared on this relationship type. */
    @Override
    public List<AttributeView> getAttributes() {
        return attributes;
    }

    /** Finds a consolidated local attribute by exact name or unique case-insensitive fallback. */
    @Override
    public Optional<AttributeView> findAttribute(String attrName) {
        return FeatureConsolidator.findAttribute(attributes, attrName);
    }

    /** Returns the consolidated local keys declared on this relationship type. */
    @Override
    public List<KeyView> getKeys() {
        return keys;
    }

    /** Returns the consolidated local references declared on this relationship type. */
    @Override
    public List<ReferenceView> getReferences() {
        return references;
    }

    /** Returns the consolidated local aggregates declared on this relationship type. */
    @Override
    public List<AggregateView> getAggregates() {
        return aggregates;
    }

    /**
     * Returns all {@link ReferenceView}s across the schema that are featured by this relationship type.
     */
    public List<ReferenceView> getReferencingFeatures() {
        return referencingFeatures;
    }

    /**
     * Returns the underlying mutable EMF {@link RelationshipType} delegate.
     * Mutating the returned object does not affect this view's snapshotted state.
     */
    @Override
    public RelationshipType unwrap() {
        return delegate;
    }

    /** Returns a concise string representation of this relationship type view. */
    @Override
    public String toString() {
        return "RelationshipTypeView[" + name + ", variations=" + variations.size() + "]";
    }
}

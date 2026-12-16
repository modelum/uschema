package es.um.uschema.api;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import es.um.uschema.USchema.SchemaType;

/**
 * Common read-only view for U-Schema {@link SchemaType} elements ({@link EntityView}
 * and {@link RelationshipTypeView}).
 *
 * <p>Implementations are immutable snapshots taken at construction time; subsequent
 * mutations to the underlying EMF model do not affect the view.
 */
public sealed interface SchemaTypeView permits EntityView, RelationshipTypeView {

    String getName();

    List<SchemaTypeView> getParents();

    List<SchemaTypeView> getSubtypes();

    List<VariationView> getVariations();

    /**
     * Returns the first variation with the given {@code variationId} in declaration order,
     * or {@link Optional#empty()} if none exists.
     *
     * <p>When variation IDs are repeated or omitted (defaulting to {@code 0}), this method
     * returns only the first match. Callers that need all matching variations or want to
     * detect ambiguity ({@code findVariations(variationId).size() > 1}) should use
     * {@link #findVariations(int)}.
     */
    Optional<VariationView> findVariation(int variationId);

    /**
     * Returns an immutable list of all variations with the given {@code variationId}
     * in declaration order, or an empty list if none match.
     *
     * <p>Use this method instead of {@link #findVariation(int)} when variation IDs may be
     * repeated or omitted (defaulting to {@code 0}), or to detect ambiguity
     * ({@code findVariations(variationId).size() > 1}).
     */
    default List<VariationView> findVariations(int variationId) {
        return getVariations().stream()
                .filter(v -> v.getVariationId() == variationId)
                .toList();
    }

    default int getVariationCount() {
        return getVariations().size();
    }

    /**
     * Consolidated attributes across all variations of this schema type.
     * An attribute is marked optional if it is optional in any variation or absent in some variations.
     */
    List<AttributeView> getAttributes();

    /**
     * Local consolidated attributes that are required (where {@code !attribute.optional()}).
     */
    default List<AttributeView> getRequiredAttributes() {
        return getAttributes().stream().filter(a -> !a.optional()).toList();
    }

    /**
     * Local consolidated attributes that are optional (where {@code attribute.optional()}).
     */
    default List<AttributeView> getOptionalAttributes() {
        return getAttributes().stream().filter(AttributeView::optional).toList();
    }

    /**
     * Returns the variation with the highest {@link VariationView#getCount()}, breaking ties by
     * declaration order, or {@link Optional#empty()} if this schema type has no variations.
     */
    default Optional<VariationView> findDominantVariation() {
        return getVariations().stream()
                .max(Comparator.comparingLong(VariationView::getCount));
    }

    /**
     * Returns all distinct direct and transitive parent types of this type in BFS discovery order,
     * excluding {@code this} even in the presence of inheritance cycles.
     */
    default List<SchemaTypeView> getAncestors() {
        return FeatureConsolidator.transitiveClosure(this, SchemaTypeView::getParents);
    }

    /**
     * Returns all distinct direct and transitive subtypes of this type in BFS discovery order,
     * excluding {@code this} even in the presence of inheritance cycles.
     */
    default List<SchemaTypeView> getDescendants() {
        return FeatureConsolidator.transitiveClosure(this, SchemaTypeView::getSubtypes);
    }

    /**
     * Returns {@code true} if {@code candidate} is a strict ancestor (direct or transitive parent)
     * of this type. Returns {@code false} if {@code candidate} is {@code null} or is {@code this}
     * (even in the presence of inheritance cycles).
     */
    default boolean isSubtypeOf(SchemaTypeView candidate) {
        return candidate != null && getAncestors().contains(candidate);
    }

    /**
     * Looks up a local attribute by exact name, falling back to a unique case-insensitive match.
     * Returns {@link Optional#empty()} when the fallback is ambiguous.
     */
    Optional<AttributeView> findAttribute(String name);

    /**
     * Consolidated keys across all variations of this schema type.
     */
    List<KeyView> getKeys();

    /**
     * Local and inherited attributes by exact name. Nearest declarations win,
     * with parent declaration order breaking ties.
     */
    default List<AttributeView> getEffectiveAttributes() {
        return FeatureConsolidator.effectiveFeatures(this, SchemaTypeView::getAttributes, AttributeView::name);
    }

    /**
     * Looks up an effective attribute by exact name, falling back to a unique case-insensitive match.
     * Returns {@link Optional#empty()} when the fallback is ambiguous.
     */
    default Optional<AttributeView> findEffectiveAttribute(String name) {
        return FeatureConsolidator.findAttribute(getEffectiveAttributes(), name);
    }

    /**
     * Local and inherited keys, nearest first. As in per-type consolidation,
     * a key is identified by its name and ordered attribute names.
     */
    default List<KeyView> getEffectiveKeys() {
        return FeatureConsolidator.effectiveFeatures(this, SchemaTypeView::getKeys, FeatureConsolidator.KeySignature::new);
    }

    /**
     * Consolidated outgoing references across all variations of this schema type.
     */
    List<ReferenceView> getReferences();

    /**
     * Consolidated aggregates across all variations of this schema type.
     */
    List<AggregateView> getAggregates();

    /**
     * Returns the underlying mutable EMF {@link SchemaType} delegate.
     * Mutating the returned object does not affect this view's snapshotted state.
     */
    SchemaType unwrap();
}

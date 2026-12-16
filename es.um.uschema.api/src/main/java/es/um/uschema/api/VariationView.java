package es.um.uschema.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.Attribute;
import es.um.uschema.USchema.Feature;
import es.um.uschema.USchema.Key;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.StructuralVariation;

/**
 * Immutable read-only view of a U-Schema {@link StructuralVariation}.
 *
 * <p>This view is an immutable snapshot taken at construction time; subsequent mutations
 * to the underlying EMF model do not affect the view.
 */
public final class VariationView {

    private final StructuralVariation delegate;
    private final int variationId;
    private final long count;
    private final long firstTimestamp;
    private final long lastTimestamp;
    private final String containerName;
    private final List<AttributeView> attributes;
    private final List<KeyView> keys;
    private final List<ReferenceView> references;
    private final List<AggregateView> aggregates;

    VariationView(StructuralVariation delegate) {
        this(delegate, Map.of());
    }

    VariationView(StructuralVariation delegate, Map<Reference, String> inferredOpposites) {
        this.delegate = Objects.requireNonNull(delegate, "variation must not be null");
        this.variationId = delegate.getVariationId();
        this.count = delegate.getCount();
        this.firstTimestamp = delegate.getFirstTimestamp();
        this.lastTimestamp = delegate.getLastTimestamp();
        this.containerName = delegate.getContainer() != null && delegate.getContainer().getName() != null
                ? delegate.getContainer().getName()
                : "";

        List<Integer> singleVarId = List.of(this.variationId);

        List<AttributeView> attrs = new ArrayList<>();
        List<KeyView> keyList = new ArrayList<>();
        List<ReferenceView> refs = new ArrayList<>();
        List<AggregateView> aggrs = new ArrayList<>();

        for (Feature feature : delegate.getFeatures()) {
            switch (feature) {
                case Attribute attr -> attrs.add(toAttributeView(attr, singleVarId));
                case Key key -> keyList.add(toKeyView(key, singleVarId));
                case Reference ref -> refs.add(toReferenceView(ref, containerName, singleVarId, inferredOpposites));
                case Aggregate aggr -> aggrs.add(toAggregateView(aggr, containerName, singleVarId));
                case null, default -> {
                    // Ignore unknown or null feature entries
                }
            }
        }

        this.attributes = List.copyOf(attrs);
        this.keys = List.copyOf(keyList);
        this.references = List.copyOf(refs);
        this.aggregates = List.copyOf(aggrs);
    }

    private static AttributeView toAttributeView(Attribute attr, List<Integer> varIds) {
        List<String> refEntities = attr.getReferences().stream()
                .map(Reference::getRefsTo)
                .filter(Objects::nonNull)
                .map(e -> Objects.requireNonNullElse(e.getName(), ""))
                .filter(n -> !n.isEmpty())
                .distinct()
                .toList();

        return new AttributeView(
                Objects.requireNonNullElse(attr.getName(), ""),
                DataTypeView.fromEcore(attr.getType()),
                attr.isOptional(),
                attr.getKey() != null,
                refEntities,
                varIds);
    }

    private static KeyView toKeyView(Key key, List<Integer> varIds) {
        Optional<String> keyName = Optional.ofNullable(key.getName())
                .filter(n -> !n.isBlank());
        List<String> attrNames = key.getAttributes().stream()
                .map(Attribute::getName)
                .filter(Objects::nonNull)
                .toList();
        return new KeyView(keyName, attrNames, varIds);
    }

    private static ReferenceView toReferenceView(
            Reference ref,
            String sourceEntity,
            List<Integer> varIds,
            Map<Reference, String> inferredOpposites) {
        String targetEntity = ref.getRefsTo() != null && ref.getRefsTo().getName() != null
                ? ref.getRefsTo().getName()
                : "";
        Optional<String> oppositeName = Optional.ofNullable(ref.getOpposite())
                .map(Reference::getName)
                .filter(n -> !n.isBlank())
                .or(() -> Optional.ofNullable(inferredOpposites.get(ref))
                        .filter(n -> !n.isBlank()));
        List<String> backingAttrs = ref.getAttributes().stream()
                .map(Attribute::getName)
                .filter(Objects::nonNull)
                .toList();
        List<String> featuredBy = ref.getIsFeaturedBy().stream()
                .map(StructuralVariation::getContainer)
                .filter(Objects::nonNull)
                .map(c -> Objects.requireNonNullElse(c.getName(), ""))
                .filter(n -> !n.isEmpty())
                .distinct()
                .toList();

        return new ReferenceView(
                Objects.requireNonNullElse(ref.getName(), ""),
                sourceEntity,
                targetEntity,
                new Cardinality(ref.getLowerBound(), ref.getUpperBound()),
                oppositeName,
                backingAttrs,
                featuredBy,
                varIds);
    }

    private static AggregateView toAggregateView(Aggregate aggr, String sourceEntity, List<Integer> varIds) {
        List<VariationRef> targetVars = aggr.getAggregates().stream()
                .filter(Objects::nonNull)
                .map(v -> new VariationRef(
                        v.getContainer() != null && v.getContainer().getName() != null
                                ? v.getContainer().getName()
                                : "",
                        v.getVariationId(),
                        v))
                .toList();
        List<String> targetEntities = targetVars.stream()
                .map(VariationRef::schemaTypeName)
                .filter(n -> !n.isEmpty())
                .distinct()
                .toList();

        return new AggregateView(
                Objects.requireNonNullElse(aggr.getName(), ""),
                sourceEntity,
                targetEntities,
                targetVars,
                new Cardinality(aggr.getLowerBound(), aggr.getUpperBound()),
                aggr.isOptional(),
                varIds);
    }

    /** Returns the structural variation identifier. */
    public int getVariationId() {
        return variationId;
    }

    /** Returns the instance count recorded for this variation. */
    public long getCount() {
        return count;
    }

    /** Returns the first timestamp recorded for this variation. */
    public long getFirstTimestamp() {
        return firstTimestamp;
    }

    /** Returns the last timestamp recorded for this variation. */
    public long getLastTimestamp() {
        return lastTimestamp;
    }

    /** Returns the name of the owning entity or relationship type. */
    public String getContainerName() {
        return containerName;
    }

    /** Returns the immutable list of attributes declared in this variation. */
    public List<AttributeView> getAttributes() {
        return attributes;
    }

    /**
     * Finds an attribute by exact name, falling back to a unique case-insensitive match.
     * Returns {@link Optional#empty()} when the fallback is ambiguous.
     */
    public Optional<AttributeView> findAttribute(String name) {
        return NameLookup.find(attributes, AttributeView::name, name);
    }

    /** Returns the immutable list of keys declared in this variation. */
    public List<KeyView> getKeys() {
        return keys;
    }

    /** Returns the immutable list of references declared in this variation. */
    public List<ReferenceView> getReferences() {
        return references;
    }

    /** Returns the immutable list of aggregates declared in this variation. */
    public List<AggregateView> getAggregates() {
        return aggregates;
    }

    /**
     * Returns the underlying mutable EMF {@link StructuralVariation} delegate.
     * Mutating the returned object does not affect this view's snapshotted state.
     */
    public StructuralVariation unwrap() {
        return delegate;
    }

    /** Returns a concise string representation of this variation view. */
    @Override
    public String toString() {
        return "VariationView[" + containerName + "_" + getVariationId() + ", count=" + getCount() + "]";
    }
}

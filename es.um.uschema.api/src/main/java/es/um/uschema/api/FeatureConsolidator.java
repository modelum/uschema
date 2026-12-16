package es.um.uschema.api;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.StructuralVariation;

/**
 * Package-private helper to consolidate features across all variations of a {@link SchemaType}.
 */
final class FeatureConsolidator {

    private FeatureConsolidator() {
    }

    static List<VariationView> buildVariations(SchemaType schemaType) {
        return buildVariations(schemaType, Map.of());
    }

    static List<VariationView> buildVariations(
            SchemaType schemaType,
            Map<Reference, String> inferredOpposites) {
        return schemaType.getVariations().stream()
                .map(v -> new VariationView(v, inferredOpposites))
                .toList();
    }

    static List<AttributeView> consolidateAttributes(List<VariationView> variations) {
        int totalVariations = variations.size();
        Map<String, AttributeAccumulator> byName = new LinkedHashMap<>();

        for (VariationView variation : variations) {
            for (AttributeView attr : variation.getAttributes()) {
                byName.computeIfAbsent(attr.name(), _ -> new AttributeAccumulator(attr))
                        .merge(attr, variation);
            }
        }

        return byName.values().stream()
                .map(acc -> acc.build(totalVariations))
                .toList();
    }

    record KeySignature(Optional<String> name, List<String> attributeNames) {
        KeySignature(KeyView key) {
            this(key.name(), key.attributeNames());
        }
    }

    static List<KeyView> consolidateKeys(List<VariationView> variations) {
        Map<KeySignature, KeyAccumulator> bySignature = new LinkedHashMap<>();

        for (VariationView variation : variations) {
            for (KeyView key : variation.getKeys()) {
                KeySignature sig = new KeySignature(key);
                bySignature.computeIfAbsent(sig, _ -> new KeyAccumulator(key))
                        .merge(key);
            }
        }

        return bySignature.values().stream()
                .map(KeyAccumulator::build)
                .toList();
    }

    record ReferenceKey(String name, String target) {
        ReferenceKey(ReferenceView ref) {
            this(ref.name(), ref.targetEntity());
        }
    }

    // Variation IDs may be omitted or repeated. Compare the actual variations instead.
    static Set<ReferenceKey> commonReferences(List<VariationView> variations) {
        Set<ReferenceKey> common = null;
        for (VariationView variation : variations) {
            Set<ReferenceKey> present = new HashSet<>();
            for (ReferenceView ref : variation.getReferences()) {
                present.add(new ReferenceKey(ref));
            }
            if (common == null) {
                common = present;
            } else {
                common.retainAll(present);
            }
            if (common.isEmpty()) {
                return Set.of();
            }
        }
        return common == null ? Set.of() : common;
    }

    static List<ReferenceView> consolidateReferences(List<VariationView> variations) {
        Map<ReferenceKey, ReferenceAccumulator> bySignature = new LinkedHashMap<>();

        for (VariationView variation : variations) {
            for (ReferenceView ref : variation.getReferences()) {
                ReferenceKey sig = new ReferenceKey(ref);
                bySignature.computeIfAbsent(sig, _ -> new ReferenceAccumulator(ref))
                        .merge(ref);
            }
        }

        return bySignature.values().stream()
                .map(ReferenceAccumulator::build)
                .toList();
    }

    static List<AggregateView> consolidateAggregates(List<VariationView> variations) {
        record AggregateKey(String name, String target) {}
        Map<AggregateKey, AggregateAccumulator> byTarget = new LinkedHashMap<>();

        for (VariationView variation : variations) {
            for (AggregateView aggr : variation.getAggregates()) {
                if (aggr.targetVariations().isEmpty()) {
                    byTarget.computeIfAbsent(new AggregateKey(aggr.name(), ""), _ -> new AggregateAccumulator(aggr))
                            .merge(aggr, variation);
                }
                for (VariationRef target : aggr.targetVariations()) {
                    var key = new AggregateKey(aggr.name(), target.schemaTypeName());
                    var acc = byTarget.computeIfAbsent(key, _ -> new AggregateAccumulator(aggr));
                    acc.merge(aggr, variation);
                    acc.addTarget(target);
                }
            }
        }

        int totalVariations = variations.size();
        return byTarget.entrySet().stream()
                .map(entry -> entry.getValue().build(totalVariations, entry.getKey().target()))
                .toList();
    }

    static Optional<AttributeView> findAttribute(List<AttributeView> attributes, String name) {
        return NameLookup.find(attributes, AttributeView::name, name);
    }

    static <T, K> List<T> effectiveFeatures(
            SchemaTypeView root,
            Function<SchemaTypeView, List<T>> features,
            Function<T, K> signature) {
        var result = new LinkedHashMap<K, T>();
        var pending = new ArrayDeque<SchemaTypeView>();
        var visited = new HashSet<SchemaTypeView>();
        pending.add(root);
        visited.add(root);
        while (!pending.isEmpty()) {
            var current = pending.removeFirst();
            for (T feature : features.apply(current)) {
                result.putIfAbsent(signature.apply(feature), feature);
            }
            for (var parent : current.getParents()) {
                if (visited.add(parent)) {
                    pending.addLast(parent);
                }
            }
        }
        return List.copyOf(result.values());
    }

    static List<SchemaTypeView> transitiveClosure(
            SchemaTypeView root,
            Function<SchemaTypeView, List<SchemaTypeView>> neighbors) {
        var result = new ArrayList<SchemaTypeView>();
        var pending = new ArrayDeque<SchemaTypeView>();
        var visited = new HashSet<SchemaTypeView>();
        visited.add(root);
        pending.add(root);
        while (!pending.isEmpty()) {
            var current = pending.removeFirst();
            for (var next : neighbors.apply(current)) {
                if (visited.add(next)) {
                    result.add(next);
                    pending.addLast(next);
                }
            }
        }
        return List.copyOf(result);
    }

    // Features are processed one variation at a time. IDs may repeat, and a name
    // declared twice in the same variation still counts only once.
    private static final class VariationCoverage {
        private VariationView last;
        private int count;

        void recordPresence(VariationView variation) {
            if (variation != last) {
                last = variation;
                count++;
            }
        }
    }

    private static final class AttributeAccumulator {
        private final String name;
        private final LinkedHashSet<DataTypeView> types = new LinkedHashSet<>();
        private final VariationCoverage coverage = new VariationCoverage();
        private boolean optional;
        private boolean key;
        private final Set<String> referencedEntities = new LinkedHashSet<>();
        private final Set<Integer> variationIds = new LinkedHashSet<>();

        AttributeAccumulator(AttributeView first) {
            this.name = first.name();
            this.optional = first.optional();
            this.key = first.key();
        }

        void merge(AttributeView attr, VariationView variation) {
            coverage.recordPresence(variation);
            types.add(attr.type());
            this.optional = this.optional || attr.optional();
            this.key = this.key || attr.key();
            this.referencedEntities.addAll(attr.referencedEntities());
            this.variationIds.addAll(attr.variationIds());
        }

        AttributeView build(int totalVariations) {
            boolean effectiveOptional = optional || coverage.count < totalVariations;
            return new AttributeView(
                    name,
                    types.size() == 1 ? types.getFirst() : new DataTypeView.UnionDataType(types),
                    effectiveOptional,
                    key,
                    new ArrayList<>(referencedEntities),
                    new ArrayList<>(variationIds));
        }
    }

    private static final class KeyAccumulator {
        private final Optional<String> name;
        private final List<String> attributeNames;
        private final Set<Integer> variationIds = new LinkedHashSet<>();

        KeyAccumulator(KeyView first) {
            this.name = first.name();
            this.attributeNames = first.attributeNames();
        }

        void merge(KeyView key) {
            this.variationIds.addAll(key.variationIds());
        }

        KeyView build() {
            return new KeyView(name, attributeNames, new ArrayList<>(variationIds));
        }
    }

    private static Cardinality combine(Cardinality left, Cardinality right) {
        if (!left.isSpecified()) {
            return right;
        }
        if (!right.isSpecified() || left.equals(right)) {
            return left;
        }
        int lower = Math.min(left.lowerBound(), right.lowerBound());
        int upper = left.isUnbounded() || right.isUnbounded()
                ? -1 : Math.max(left.upperBound(), right.upperBound());
        return new Cardinality(lower, upper);
    }

    /** Collects known opposite names without choosing arbitrarily on conflict. */
    static final class OppositeNames {
        private String candidate;
        private boolean ambiguous;

        void add(String name) {
            if (candidate == null) {
                candidate = name;
            } else if (!candidate.equals(name)) {
                ambiguous = true;
            }
        }

        Optional<String> uniqueName() {
            return ambiguous ? Optional.empty() : Optional.ofNullable(candidate);
        }
    }

    private static final class ReferenceAccumulator {
        private final String name;
        private final String sourceEntity;
        private final String targetEntity;
        private Cardinality cardinality;
        private final OppositeNames oppositeNames = new OppositeNames();
        private final Set<String> backingAttributes = new LinkedHashSet<>();
        private final Set<String> featuredBy = new LinkedHashSet<>();
        private final Set<Integer> variationIds = new LinkedHashSet<>();

        ReferenceAccumulator(ReferenceView first) {
            this.name = first.name();
            this.sourceEntity = first.sourceEntity();
            this.targetEntity = first.targetEntity();
            this.cardinality = first.cardinality();
        }

        void merge(ReferenceView ref) {
            this.cardinality = combine(this.cardinality, ref.cardinality());
            ref.oppositeName().ifPresent(oppositeNames::add);
            this.backingAttributes.addAll(ref.backingAttributes());
            this.featuredBy.addAll(ref.featuredByRelationshipTypes());
            this.variationIds.addAll(ref.variationIds());
        }

        ReferenceView build() {
            return new ReferenceView(
                    name,
                    sourceEntity,
                    targetEntity,
                    cardinality,
                    oppositeNames.uniqueName(),
                    new ArrayList<>(backingAttributes),
                    new ArrayList<>(featuredBy),
                    new ArrayList<>(variationIds));
        }
    }

    private static final class AggregateAccumulator {
        private final String name;
        private final String sourceEntity;
        private final List<VariationRef> targetVariations = new ArrayList<>();
        private final Set<StructuralVariation> seenTargets = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<VariationRef> seenFallbackRefs = new HashSet<>();
        private Cardinality cardinality;
        private final VariationCoverage coverage = new VariationCoverage();
        private boolean optional;
        private final Set<Integer> variationIds = new LinkedHashSet<>();

        AggregateAccumulator(AggregateView first) {
            this.name = first.name();
            this.sourceEntity = first.sourceEntity();
            this.cardinality = first.cardinality();
            this.optional = first.optional();
        }

        void merge(AggregateView aggr, VariationView variation) {
            coverage.recordPresence(variation);
            this.cardinality = combine(this.cardinality, aggr.cardinality());
            this.optional = this.optional || aggr.optional();
            this.variationIds.addAll(aggr.variationIds());
        }

        void addTarget(VariationRef target) {
            StructuralVariation raw = target.target();
            if (raw != null) {
                if (seenTargets.add(raw)) {
                    targetVariations.add(target);
                }
            } else if (seenFallbackRefs.add(target)) {
                targetVariations.add(target);
            }
        }

        AggregateView build(int totalVariations, String target) {
            boolean effectiveOptional = optional || coverage.count < totalVariations;
            return new AggregateView(
                    name,
                    sourceEntity,
                    target.isEmpty() ? List.of() : List.of(target),
                    List.copyOf(targetVariations),
                    cardinality,
                    effectiveOptional,
                    new ArrayList<>(variationIds));
        }
    }
}

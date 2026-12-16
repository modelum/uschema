package es.um.uschema.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Immutable structural diff between two {@link SchemaView} snapshots.
 * Detects added, removed, and modified entities, relationship types, attributes,
 * keys, references, aggregates, and parent types while preserving declaration order.
 */
public record SchemaDiff(
        String beforeName,
        String afterName,
        List<String> addedEntities,
        List<String> removedEntities,
        List<String> addedRelationshipTypes,
        List<String> removedRelationshipTypes,
        List<TypeDiff> modifiedEntities,
        List<TypeDiff> modifiedRelationshipTypes) {

    /** Validates and defensively copies schema diff components. */
    public SchemaDiff {
        Objects.requireNonNull(beforeName, "beforeName must not be null");
        Objects.requireNonNull(afterName, "afterName must not be null");
        addedEntities = List.copyOf(Objects.requireNonNullElse(addedEntities, List.of()));
        removedEntities = List.copyOf(Objects.requireNonNullElse(removedEntities, List.of()));
        addedRelationshipTypes = List.copyOf(Objects.requireNonNullElse(addedRelationshipTypes, List.of()));
        removedRelationshipTypes = List.copyOf(Objects.requireNonNullElse(removedRelationshipTypes, List.of()));
        modifiedEntities = List.copyOf(Objects.requireNonNullElse(modifiedEntities, List.of()));
        modifiedRelationshipTypes = List.copyOf(Objects.requireNonNullElse(modifiedRelationshipTypes, List.of()));
    }

    /**
     * Compares two {@link SchemaView} snapshots and returns a structural {@link SchemaDiff}.
     */
    public static SchemaDiff compare(SchemaView before, SchemaView after) {
        Objects.requireNonNull(before, "before schema must not be null");
        Objects.requireNonNull(after, "after schema must not be null");

        TypePartition entityDiff = diffTypeList(before.getEntities(), after.getEntities());
        TypePartition relTypeDiff = diffTypeList(before.getRelationshipTypes(), after.getRelationshipTypes());

        return new SchemaDiff(
                before.getName(),
                after.getName(),
                entityDiff.added(),
                entityDiff.removed(),
                relTypeDiff.added(),
                relTypeDiff.removed(),
                entityDiff.modified(),
                relTypeDiff.modified());
    }

    /**
     * Returns {@code true} when no structural differences were detected.
     */
    public boolean isEmpty() {
        return addedEntities.isEmpty()
                && removedEntities.isEmpty()
                && addedRelationshipTypes.isEmpty()
                && removedRelationshipTypes.isEmpty()
                && modifiedEntities.isEmpty()
                && modifiedRelationshipTypes.isEmpty();
    }

    /**
     * Returns {@code true} when at least one structural difference was detected.
     */
    public boolean hasChanges() {
        return !isEmpty();
    }

    /**
     * Formats this diff as a human-readable multi-line report.
     */
    public String format() {
        if (isEmpty()) {
            return "No changes between '" + beforeName + "' and '" + afterName + "'";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("SchemaDiff: '").append(beforeName).append("' -> '").append(afterName).append("'");
        appendNameList(sb, "Added entities", addedEntities);
        appendNameList(sb, "Removed entities", removedEntities);
        appendNameList(sb, "Added relationship types", addedRelationshipTypes);
        appendNameList(sb, "Removed relationship types", removedRelationshipTypes);
        appendTypeDiffs(sb, "Modified entities", modifiedEntities);
        appendTypeDiffs(sb, "Modified relationship types", modifiedRelationshipTypes);
        return sb.toString();
    }

    /** Returns the formatted diff report produced by {@link #format()}. */
    @Override
    public String toString() {
        return format();
    }

    /**
     * Per-type structural changes for an entity or relationship type present in both schemas.
     */
    public record TypeDiff(
            String typeName,
            List<AttributeView> addedAttributes,
            List<AttributeView> removedAttributes,
            List<AttributeDiff> modifiedAttributes,
            List<KeyView> addedKeys,
            List<KeyView> removedKeys,
            List<ReferenceView> addedReferences,
            List<ReferenceView> removedReferences,
            List<AggregateView> addedAggregates,
            List<AggregateView> removedAggregates,
            List<String> addedParents,
            List<String> removedParents,
            Optional<Boolean> newRoot,
            List<String> previousParents,
            List<String> currentParents,
            List<VariationChange> variationChanges) {

        /** Creates a type diff without root, parent-order, or variation-level details. */
        public TypeDiff(
            String typeName,
            List<AttributeView> addedAttributes,
            List<AttributeView> removedAttributes,
            List<AttributeDiff> modifiedAttributes,
            List<KeyView> addedKeys,
            List<KeyView> removedKeys,
            List<ReferenceView> addedReferences,
            List<ReferenceView> removedReferences,
            List<AggregateView> addedAggregates,
            List<AggregateView> removedAggregates,
            List<String> addedParents,
            List<String> removedParents) {
            this(typeName, addedAttributes, removedAttributes, modifiedAttributes, addedKeys, removedKeys,
                    addedReferences, removedReferences, addedAggregates, removedAggregates, addedParents,
                    removedParents, Optional.empty(), List.of(), List.of(), List.of());
        }

        /** Validates and defensively copies type diff components. */
        public TypeDiff {
            newRoot = Objects.requireNonNull(newRoot);
            previousParents = List.copyOf(previousParents);
            currentParents = List.copyOf(currentParents);
            variationChanges = List.copyOf(variationChanges);
            Objects.requireNonNull(typeName, "typeName must not be null");
            addedAttributes = List.copyOf(Objects.requireNonNullElse(addedAttributes, List.of()));
            removedAttributes = List.copyOf(Objects.requireNonNullElse(removedAttributes, List.of()));
            modifiedAttributes = List.copyOf(Objects.requireNonNullElse(modifiedAttributes, List.of()));
            addedKeys = List.copyOf(Objects.requireNonNullElse(addedKeys, List.of()));
            removedKeys = List.copyOf(Objects.requireNonNullElse(removedKeys, List.of()));
            addedReferences = List.copyOf(Objects.requireNonNullElse(addedReferences, List.of()));
            removedReferences = List.copyOf(Objects.requireNonNullElse(removedReferences, List.of()));
            addedAggregates = List.copyOf(Objects.requireNonNullElse(addedAggregates, List.of()));
            removedAggregates = List.copyOf(Objects.requireNonNullElse(removedAggregates, List.of()));
            addedParents = List.copyOf(Objects.requireNonNullElse(addedParents, List.of()));
            removedParents = List.copyOf(Objects.requireNonNullElse(removedParents, List.of()));
        }

        /** Returns {@code true} if no changes were detected on this type. */
        public boolean isEmpty() {
            return addedAttributes.isEmpty()
                    && removedAttributes.isEmpty()
                    && modifiedAttributes.isEmpty()
                    && addedKeys.isEmpty()
                    && removedKeys.isEmpty()
                    && addedReferences.isEmpty()
                    && removedReferences.isEmpty()
                    && addedAggregates.isEmpty()
                    && removedAggregates.isEmpty()
                    && addedParents.isEmpty()
                    && removedParents.isEmpty()
                    && newRoot.isEmpty()
                    && previousParents.equals(currentParents)
                    && variationChanges.isEmpty();
        }

        /** Returns {@code true} if at least one change was detected on this type. */
        public boolean hasChanges() {
            return !isEmpty();
        }
    }

    /**
     * Change record for an attribute present in both versions of a schema type.
     */
    public record AttributeDiff(
            String name,
            AttributeView before,
            AttributeView after) {

        /** Validates attribute diff components. */
        public AttributeDiff {
            Objects.requireNonNull(name, "name must not be null");
            Objects.requireNonNull(before, "before must not be null");
            Objects.requireNonNull(after, "after must not be null");
        }

        /** Returns {@code true} if the attribute data type changed. */
        public boolean typeChanged() {
            return !before.type().equals(after.type());
        }

        /** Returns {@code true} if the attribute optionality changed. */
        public boolean optionalityChanged() {
            return before.optional() != after.optional();
        }

        /** Returns {@code true} if key membership changed. */
        public boolean keyChanged() {
            return before.key() != after.key();
        }

        /** Returns {@code true} if the referenced entities list changed. */
        public boolean foreignKeyChanged() {
            return !before.referencedEntities().equals(after.referencedEntities());
        }
    }

    /** Position distinguishes repeated IDs. Empty sides denote addition or removal. */
    public record VariationChange(int index, Optional<Integer> beforeId, Optional<Integer> afterId,
                                  List<String> changedFeatures) {
        /** Defensively copies the changed feature names. */
        public VariationChange {
            changedFeatures = List.copyOf(changedFeatures);
        }
    }

    private static List<VariationChange> variations(List<VariationView> before, List<VariationView> after) {
        List<VariationChange> changes = new ArrayList<>();
        for (int i = 0; i < Math.max(before.size(), after.size()); i++) {
            var left = i < before.size() ? Optional.of(before.get(i)) : Optional.<VariationView>empty();
            var right = i < after.size() ? Optional.of(after.get(i)) : Optional.<VariationView>empty();
            var oldId = left.map(VariationView::getVariationId);
            var newId = right.map(VariationView::getVariationId);
            List<String> features = new ArrayList<>();
            if (left.isPresent() && right.isPresent()) {
                var a = left.get();
                var b = right.get();
                if (!a.getAttributes().equals(b.getAttributes())) features.add("attributes");
                if (!a.getKeys().equals(b.getKeys())) features.add("keys");
                if (!a.getReferences().equals(b.getReferences())) features.add("references");
                if (!a.getAggregates().equals(b.getAggregates())) features.add("aggregates");
            }
            if (!oldId.equals(newId) || !features.isEmpty()) {
                changes.add(new VariationChange(i, oldId, newId, features));
            }
        }
        return changes;
    }

    private record TypePartition(
            List<String> added,
            List<String> removed,
            List<TypeDiff> modified) {
    }

    private record ListDiff<T>(List<T> added, List<T> removed) {
    }

    private record KeySignature(Optional<String> name, List<String> attributeNames) {
        KeySignature(KeyView key) {
            this(key.name(), key.attributeNames());
        }
    }

    private record ReferenceSignature(
            String name,
            String targetEntity,
            Cardinality cardinality,
            Optional<String> oppositeName,
            List<String> backingAttributes,
            List<String> featuredByRelationshipTypes) {
        ReferenceSignature(ReferenceView ref) {
            this(ref.name(), ref.targetEntity(), ref.cardinality(), ref.oppositeName(),
                    ref.backingAttributes(), ref.featuredByRelationshipTypes());
        }
    }

    private record AggregateSignature(
            String name,
            List<String> targetEntities,
            Cardinality cardinality,
            boolean optional) {
        AggregateSignature(AggregateView aggr) {
            this(aggr.name(), aggr.targetEntities(), aggr.cardinality(), aggr.optional());
        }
    }

    private static <T extends SchemaTypeView> TypePartition diffTypeList(
            List<T> beforeTypes,
            List<T> afterTypes) {
        Map<String, T> beforeByName = indexByName(beforeTypes, SchemaTypeView::getName);
        Map<String, T> afterByName = indexByName(afterTypes, SchemaTypeView::getName);

        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<TypeDiff> modified = new ArrayList<>();

        for (String name : afterByName.keySet()) {
            if (!beforeByName.containsKey(name)) {
                added.add(name);
            }
        }
        for (Map.Entry<String, T> entry : beforeByName.entrySet()) {
            String name = entry.getKey();
            T afterType = afterByName.get(name);
            if (afterType == null) {
                removed.add(name);
            } else {
                TypeDiff diff = diffType(entry.getValue(), afterType);
                if (diff.hasChanges()) {
                    modified.add(diff);
                }
            }
        }
        return new TypePartition(added, removed, modified);
    }

    private static TypeDiff diffType(SchemaTypeView before, SchemaTypeView after) {
        Map<String, AttributeView> beforeAttrs = indexByName(before.getAttributes(), AttributeView::name);
        Map<String, AttributeView> afterAttrs = indexByName(after.getAttributes(), AttributeView::name);

        List<AttributeView> addedAttrs = new ArrayList<>();
        List<AttributeView> removedAttrs = new ArrayList<>();
        List<AttributeDiff> modifiedAttrs = new ArrayList<>();

        for (Map.Entry<String, AttributeView> entry : afterAttrs.entrySet()) {
            if (!beforeAttrs.containsKey(entry.getKey())) {
                addedAttrs.add(entry.getValue());
            }
        }
        for (Map.Entry<String, AttributeView> entry : beforeAttrs.entrySet()) {
            AttributeView beforeAttr = entry.getValue();
            AttributeView afterAttr = afterAttrs.get(entry.getKey());
            if (afterAttr == null) {
                removedAttrs.add(beforeAttr);
            } else if (isAttributeModified(beforeAttr, afterAttr)) {
                modifiedAttrs.add(new AttributeDiff(entry.getKey(), beforeAttr, afterAttr));
            }
        }

        ListDiff<KeyView> keyDiff = diffBySignature(before.getKeys(), after.getKeys(), KeySignature::new);
        ListDiff<ReferenceView> refDiff = diffBySignature(
                before.getReferences(), after.getReferences(), ReferenceSignature::new);
        ListDiff<AggregateView> aggrDiff = diffBySignature(
                before.getAggregates(), after.getAggregates(), AggregateSignature::new);
        List<String> beforeParents = before.getParents().stream().map(SchemaTypeView::getName).toList();
        List<String> afterParents = after.getParents().stream().map(SchemaTypeView::getName).toList();
        ListDiff<String> parentDiff = diffBySignature(beforeParents, afterParents, Function.identity());

        return new TypeDiff(
                before.getName(),
                addedAttrs,
                removedAttrs,
                modifiedAttrs,
                keyDiff.added(),
                keyDiff.removed(),
                refDiff.added(),
                refDiff.removed(),
                aggrDiff.added(),
                aggrDiff.removed(),
                parentDiff.added(),
                parentDiff.removed(),
                before instanceof EntityView a && after instanceof EntityView b && a.isRoot() != b.isRoot()
                        ? Optional.of(b.isRoot()) : Optional.empty(),
                beforeParents, afterParents, variations(before.getVariations(), after.getVariations()));
    }

    private static boolean isAttributeModified(AttributeView before, AttributeView after) {
        return !before.type().equals(after.type())
                || before.optional() != after.optional()
                || before.key() != after.key()
                || !before.referencedEntities().equals(after.referencedEntities());
    }

    private static <T> Map<String, T> indexByName(List<T> items, Function<T, String> nameExtractor) {
        Map<String, T> byName = new LinkedHashMap<>();
        for (T item : items) {
            byName.put(nameExtractor.apply(item), item);
        }
        return byName;
    }

    private static <T, K> ListDiff<T> diffBySignature(
            List<T> beforeItems,
            List<T> afterItems,
            Function<T, K> signatureFn) {
        Set<K> beforeKeys = new LinkedHashSet<>();
        for (T item : beforeItems) {
            beforeKeys.add(signatureFn.apply(item));
        }
        Set<K> afterKeys = new LinkedHashSet<>();
        for (T item : afterItems) {
            afterKeys.add(signatureFn.apply(item));
        }
        List<T> added = afterItems.stream()
                .filter(item -> !beforeKeys.contains(signatureFn.apply(item)))
                .toList();
        List<T> removed = beforeItems.stream()
                .filter(item -> !afterKeys.contains(signatureFn.apply(item)))
                .toList();
        return new ListDiff<>(added, removed);
    }

    private static void appendNameList(StringBuilder sb, String label, List<String> names) {
        if (!names.isEmpty()) {
            sb.append("\n  ").append(label).append(": ").append(String.join(", ", names));
        }
    }

    private static void appendTypeDiffs(StringBuilder sb, String label, List<TypeDiff> diffs) {
        if (diffs.isEmpty()) {
            return;
        }
        sb.append("\n  ").append(label).append(":");
        for (TypeDiff diff : diffs) {
            sb.append("\n    ").append(diff.typeName()).append(":");
            diff.newRoot().ifPresent(root -> sb.append("\n      ~ root ").append(!root).append(" -> ").append(root));
            if (!diff.previousParents().equals(diff.currentParents())) {
                sb.append("\n      ~ parents ").append(diff.previousParents()).append(" -> ").append(diff.currentParents());
            }
            for (var change : diff.variationChanges()) {
                sb.append("\n      ~ variation[").append(change.index()).append("] ID ")
                        .append(change.beforeId().map(Object::toString).orElse("-")).append(" -> ")
                        .append(change.afterId().map(Object::toString).orElse("-"));
                if (!change.changedFeatures().isEmpty()) sb.append(" ").append(change.changedFeatures());
            }
            for (AttributeView attr : diff.addedAttributes()) {
                sb.append("\n      + attribute ").append(attr.name())
                        .append(" : ").append(attr.type().getDisplayName());
            }
            for (AttributeView attr : diff.removedAttributes()) {
                sb.append("\n      - attribute ").append(attr.name())
                        .append(" : ").append(attr.type().getDisplayName());
            }
            for (AttributeDiff attr : diff.modifiedAttributes()) {
                sb.append("\n      ~ attribute ").append(attr.name())
                        .append(" (").append(describeAttributeChange(attr)).append(")");
            }
            for (KeyView key : diff.addedKeys()) {
                sb.append("\n      + key ").append(formatKey(key));
            }
            for (KeyView key : diff.removedKeys()) {
                sb.append("\n      - key ").append(formatKey(key));
            }
            for (ReferenceView ref : diff.addedReferences()) {
                sb.append("\n      + reference ").append(ref.name()).append(" -> ").append(ref.targetEntity());
            }
            for (ReferenceView ref : diff.removedReferences()) {
                sb.append("\n      - reference ").append(ref.name()).append(" -> ").append(ref.targetEntity());
            }
            for (AggregateView aggr : diff.addedAggregates()) {
                sb.append("\n      + aggregate ").append(aggr.name())
                        .append(" -> ").append(String.join(" | ", aggr.targetEntities()));
            }
            for (AggregateView aggr : diff.removedAggregates()) {
                sb.append("\n      - aggregate ").append(aggr.name())
                        .append(" -> ").append(String.join(" | ", aggr.targetEntities()));
            }
            for (String parent : diff.addedParents()) {
                sb.append("\n      + parent ").append(parent);
            }
            for (String parent : diff.removedParents()) {
                sb.append("\n      - parent ").append(parent);
            }
        }
    }

    private static String describeAttributeChange(AttributeDiff diff) {
        List<String> parts = new ArrayList<>();
        if (diff.typeChanged()) {
            parts.add("type: " + diff.before().type().getDisplayName()
                    + " -> " + diff.after().type().getDisplayName());
        }
        if (diff.optionalityChanged()) {
            parts.add("optional: " + diff.before().optional() + " -> " + diff.after().optional());
        }
        if (diff.keyChanged()) {
            parts.add("key: " + diff.before().key() + " -> " + diff.after().key());
        }
        if (diff.foreignKeyChanged()) {
            parts.add("referencedEntities: " + diff.before().referencedEntities()
                    + " -> " + diff.after().referencedEntities());
        }
        return parts.stream().collect(Collectors.joining(", "));
    }

    private static String formatKey(KeyView key) {
        String attrs = "[" + String.join(", ", key.attributeNames()) + "]";
        return key.name().map(n -> n + " " + attrs).orElse(attrs);
    }
}

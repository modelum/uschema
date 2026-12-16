package es.um.uschema.api;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Queue;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Feature;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;

/**
 * Immutable read-only entry point for traversing and querying a U-Schema model.
 * Pre-indexes entities, relationship types, inheritance hierarchies, and bidirectional
 * entity relationships so queries run without touching EMF directly.
 *
 * <p>Within their respective namespaces, {@link EntityType} names and {@link RelationshipType}
 * names must be non-blank and unique case-insensitively (using {@link java.util.Locale#ROOT}).
 * Constructing a {@code SchemaView} from a schema containing blank names or duplicate names
 * (exact or case-insensitive collisions) throws an {@link IllegalArgumentException}.
 */
public final class SchemaView {

    private static final Set<RelationKind> ALL_RELATION_KINDS =
            Collections.unmodifiableSet(EnumSet.allOf(RelationKind.class));

    private final USchema delegate;
    private final String name;
    private final TypeIndex<EntityView> entityIndex;
    private final TypeIndex<RelationshipTypeView> relationshipIndex;
    private final SchemaSummary summary;

    SchemaView(USchema delegate) {
        this.delegate = Objects.requireNonNull(delegate, "schema must not be null");
        this.name = Objects.requireNonNullElse(delegate.getName(), "");

        Map<Reference, String> inferredOpposites = collectInferredOpposites(delegate);
        Map<SchemaType, SchemaTypeView> byEcoreType = new LinkedHashMap<>();

        this.entityIndex = indexTypes(
                delegate.getEntities(),
                "entity type",
                entityType -> new EntityView(entityType, inferredOpposites),
                byEcoreType);
        this.relationshipIndex = indexTypes(
                delegate.getRelationships(),
                "relationship type",
                relType -> new RelationshipTypeView(relType, inferredOpposites),
                byEcoreType);

        wireRelationships(byEcoreType);
        this.summary = buildSummary();
    }

    private void wireRelationships(Map<SchemaType, SchemaTypeView> byEcoreType) {
        Map<SchemaTypeView, List<SchemaTypeView>> parentsMap = new HashMap<>();
        Map<SchemaTypeView, List<SchemaTypeView>> subtypesMap = new HashMap<>();

        for (Map.Entry<SchemaType, SchemaTypeView> entry : byEcoreType.entrySet()) {
            SchemaType ecoreType = entry.getKey();
            SchemaTypeView view = entry.getValue();
            List<SchemaTypeView> parents = new ArrayList<>();
            for (SchemaType parentEcore : ecoreType.getParents()) {
                SchemaTypeView parentView = byEcoreType.get(parentEcore);
                if (parentView != null) {
                    parents.add(parentView);
                    subtypesMap.computeIfAbsent(parentView, _ -> new ArrayList<>()).add(view);
                }
            }
            parentsMap.put(view, parents);
        }

        Map<String, List<RelationView>> outgoingByEntity = new HashMap<>();
        Map<String, List<RelationView>> incomingByEntity = new HashMap<>();
        Map<EntityView, Set<EntityView>> relatedByEntity = new IdentityHashMap<>();
        Map<String, List<ReferenceView>> refsByRelType = new HashMap<>();

        for (EntityView entity : entityIndex.items()) {
            List<RelationView> outgoing = outgoingByEntity.computeIfAbsent(entity.getName(), _ -> new ArrayList<>());
            Set<EntityView> related = relatedByEntity.computeIfAbsent(entity, _ -> new LinkedHashSet<>());
            Map<LocalTargetKey, EntityView> localTargets = collectLocalTargets(entity, byEcoreType);

            var commonReferences = FeatureConsolidator.commonReferences(entity.getVariations());
            for (ReferenceView ref : entity.getReferences()) {
                if (!ref.targetEntity().isEmpty()) {
                    boolean optional = ref.cardinality().isOptional()
                            || !commonReferences.contains(new FeatureConsolidator.ReferenceKey(ref));
                    outgoing.add(new RelationView(
                            RelationKind.REFERENCE,
                            RelationDirection.OUTGOING,
                            ref.name(),
                            entity.getName(),
                            ref.targetEntity(),
                            ref.cardinality(),
                            optional,
                            ref.backingAttributes(),
                            ref.featuredByRelationshipTypes()));
                    EntityView localTarget = localTargets.get(
                            new LocalTargetKey(RelationKind.REFERENCE, ref.name(), ref.targetEntity()));
                    if (localTarget != null) {
                        incomingByEntity.computeIfAbsent(localTarget.getName(), _ -> new ArrayList<>())
                                .add(new RelationView(
                                        RelationKind.REFERENCE,
                                        RelationDirection.INCOMING,
                                        ref.name(),
                                        entity.getName(),
                                        localTarget.getName(),
                                        ref.cardinality(),
                                        optional,
                                        ref.backingAttributes(),
                                        ref.featuredByRelationshipTypes()));
                        related.add(localTarget);
                    }
                }
                indexReferencingFeatures(refsByRelType, ref);
            }

            for (AggregateView aggr : entity.getAggregates()) {
                for (String targetEntity : aggr.targetEntities()) {
                    outgoing.add(new RelationView(
                            RelationKind.AGGREGATE,
                            RelationDirection.OUTGOING,
                            aggr.name(),
                            entity.getName(),
                            targetEntity,
                            aggr.cardinality(),
                            aggr.optional(),
                            List.of(),
                            List.of()));
                    EntityView localTarget = localTargets.get(
                            new LocalTargetKey(RelationKind.AGGREGATE, aggr.name(), targetEntity));
                    if (localTarget != null) {
                        incomingByEntity.computeIfAbsent(localTarget.getName(), _ -> new ArrayList<>())
                                .add(new RelationView(
                                        RelationKind.AGGREGATE,
                                        RelationDirection.INCOMING,
                                        aggr.name(),
                                        entity.getName(),
                                        localTarget.getName(),
                                        aggr.cardinality(),
                                        aggr.optional(),
                                        List.of(),
                                        List.of()));
                        related.add(localTarget);
                    }
                }
            }

            for (SchemaTypeView parent : parentsMap.getOrDefault(entity, List.of())) {
                if (parent instanceof EntityView parentEntity) {
                    outgoing.add(new RelationView(
                            RelationKind.INHERITANCE,
                            RelationDirection.OUTGOING,
                            "extends",
                            entity.getName(),
                            parentEntity.getName(),
                            Cardinality.unspecified(),
                            false,
                            List.of(),
                            List.of()));
                    incomingByEntity.computeIfAbsent(parentEntity.getName(), _ -> new ArrayList<>())
                            .add(new RelationView(
                                    RelationKind.INHERITANCE,
                                    RelationDirection.INCOMING,
                                    "extends",
                                    entity.getName(),
                                    parentEntity.getName(),
                                    Cardinality.unspecified(),
                                    false,
                                    List.of(),
                                    List.of()));
                    related.add(parentEntity);
                }
            }
        }

        for (EntityView entity : entityIndex.items()) {
            List<RelationView> incoming = incomingByEntity.getOrDefault(entity.getName(), List.of());
            Set<EntityView> related = relatedByEntity.get(entity);
            for (RelationView rel : incoming) {
                EntityView source = entityIndex.byExactName().get(rel.sourceEntity());
                if (source != null) {
                    related.add(source);
                }
            }
            entity.bind(
                    this,
                    parentsMap.getOrDefault(entity, List.of()),
                    subtypesMap.getOrDefault(entity, List.of()),
                    outgoingByEntity.getOrDefault(entity.getName(), List.of()),
                    incoming,
                    List.copyOf(related));
        }

        for (RelationshipTypeView relType : relationshipIndex.items()) {
            for (ReferenceView ref : relType.getReferences()) {
                indexReferencingFeatures(refsByRelType, ref);
            }
        }

        for (RelationshipTypeView relType : relationshipIndex.items()) {
            relType.bind(
                    parentsMap.getOrDefault(relType, List.of()),
                    subtypesMap.getOrDefault(relType, List.of()),
                    refsByRelType.getOrDefault(relType.getName(), List.of()));
        }
    }

    private static void indexReferencingFeatures(
            Map<String, List<ReferenceView>> refsByRelType,
            ReferenceView ref) {
        if (ref.featuredByRelationshipTypes().isEmpty()) {
            return;
        }
        for (String relTypeName : new LinkedHashSet<>(ref.featuredByRelationshipTypes())) {
            refsByRelType.computeIfAbsent(relTypeName, _ -> new ArrayList<>()).add(ref);
        }
    }

    private SchemaSummary buildSummary() {
        List<EntityView> entities = entityIndex.items();
        List<RelationshipTypeView> relationshipTypes = relationshipIndex.items();
        List<String> entityNames = entities.stream().map(EntityView::getName).toList();
        List<String> rootEntityNames = entities.stream()
                .filter(EntityView::isRoot)
                .map(EntityView::getName)
                .toList();
        List<String> relTypeNames = relationshipTypes.stream().map(RelationshipTypeView::getName).toList();

        int totalVariations = entities.stream().mapToInt(EntityView::getVariationCount).sum()
                + relationshipTypes.stream().mapToInt(RelationshipTypeView::getVariationCount).sum();
        int totalAttributes = entities.stream().mapToInt(e -> e.getAttributes().size()).sum()
                + relationshipTypes.stream().mapToInt(r -> r.getAttributes().size()).sum();
        int totalReferences = entities.stream().mapToInt(e -> e.getReferences().size()).sum()
                + relationshipTypes.stream().mapToInt(r -> r.getReferences().size()).sum();
        int totalAggregates = entities.stream().mapToInt(e -> e.getAggregates().size()).sum()
                + relationshipTypes.stream().mapToInt(r -> r.getAggregates().size()).sum();

        return new SchemaSummary(
                name,
                entities.size(),
                rootEntityNames.size(),
                relationshipTypes.size(),
                totalVariations,
                totalAttributes,
                totalReferences,
                totalAggregates,
                entityNames,
                rootEntityNames,
                relTypeNames);
    }

    /** Returns the schema name. */
    public String getName() {
        return name;
    }

    /** Returns all entities in schema declaration order. */
    public List<EntityView> getEntities() {
        return entityIndex.items();
    }

    /** Returns all root entities in schema declaration order. */
    public List<EntityView> getRootEntities() {
        return entityIndex.items().stream().filter(EntityView::isRoot).toList();
    }

    /**
     * Returns all non-root (embedded) entities in schema declaration order.
     */
    public List<EntityView> getEmbeddedEntities() {
        return entityIndex.items().stream().filter(e -> !e.isRoot()).toList();
    }

    private Stream<VariationView> allVariations() {
        return Stream.concat(entityIndex.items().stream(), relationshipIndex.items().stream())
                .flatMap(t -> t.getVariations().stream());
    }

    /**
     * Returns the earliest positive {@code firstTimestamp} across all variations of all entities
     * and relationship types in this schema, or {@link OptionalLong#empty()} if no variation has a
     * positive {@code firstTimestamp} (non-positive values such as the default {@code 0} are ignored).
     */
    public OptionalLong getFirstTimestamp() {
        return allVariations()
                .mapToLong(VariationView::getFirstTimestamp)
                .filter(ts -> ts > 0)
                .min();
    }

    /**
     * Returns the latest positive {@code lastTimestamp} across all variations of all entities
     * and relationship types in this schema, or {@link OptionalLong#empty()} if no variation has a
     * positive {@code lastTimestamp} (non-positive values such as the default {@code 0} are ignored).
     */
    public OptionalLong getLastTimestamp() {
        return allVariations()
                .mapToLong(VariationView::getLastTimestamp)
                .filter(ts -> ts > 0)
                .max();
    }

    /**
     * Finds an entity by name (exact match preferred, case-insensitive fallback).
     */
    public Optional<EntityView> findEntity(String entityName) {
        return entityIndex.find(entityName);
    }

    /**
     * Returns {@code true} if {@code targetEntity} is reachable from {@code sourceEntity} via zero
     * or more outgoing relations of any {@link RelationKind}.
     *
     * <p>Returns {@code false} if either entity name is {@code null}, blank, or not present in this
     * schema. When both names resolve to the same entity, returns {@code true} (0-hop self-reachability).
     * External targets not present in this schema are ignored.
     */
    public boolean canReach(String sourceEntity, String targetEntity) {
        return canReach(sourceEntity, targetEntity, ALL_RELATION_KINDS);
    }

    /**
     * Returns {@code true} if {@code targetEntity} is reachable from {@code sourceEntity} via zero
     * or more outgoing relations whose {@link RelationKind} is in {@code allowedKinds}.
     *
     * <p>Returns {@code false} if either entity name is {@code null}, blank, or not present in this
     * schema. When both names resolve to the same entity, returns {@code true} (0-hop self-reachability).
     * External targets not present in this schema are ignored.
     */
    public boolean canReach(String sourceEntity, String targetEntity, Set<RelationKind> allowedKinds) {
        return findShortestPath(sourceEntity, targetEntity, allowedKinds).isPresent();
    }

    /**
     * Finds a shortest path (minimum number of hops) of outgoing {@link RelationView}s from
     * {@code sourceEntity} to {@code targetEntity}, following relations of any {@link RelationKind}.
     *
     * <p>Returns {@link Optional#empty()} if either entity is missing/blank/unknown or unreachable.
     * When both names resolve to the same entity, returns {@code Optional.of(List.of())}.
     * External targets not present in this schema are ignored.
     */
    public Optional<List<RelationView>> findShortestPath(String sourceEntity, String targetEntity) {
        return findShortestPath(sourceEntity, targetEntity, ALL_RELATION_KINDS);
    }

    /**
     * Finds a shortest path (minimum number of hops) of outgoing {@link RelationView}s from
     * {@code sourceEntity} to {@code targetEntity}, following only relations whose
     * {@link RelationKind} is in {@code allowedKinds}.
     *
     * <p>Returns {@link Optional#empty()} if either entity is missing/blank/unknown or unreachable.
     * When both names resolve to the same entity, returns {@code Optional.of(List.of())}.
     * External targets not present in this schema are ignored.
     */
    public Optional<List<RelationView>> findShortestPath(
            String sourceEntity,
            String targetEntity,
            Set<RelationKind> allowedKinds) {
        Objects.requireNonNull(allowedKinds, "allowedKinds must not be null");
        Optional<EntityView> sourceOpt = findEntity(sourceEntity);
        Optional<EntityView> targetOpt = findEntity(targetEntity);
        if (sourceOpt.isEmpty() || targetOpt.isEmpty()) {
            return Optional.empty();
        }
        EntityView source = sourceOpt.get();
        EntityView target = targetOpt.get();
        if (source.equals(target)) {
            return Optional.of(List.of());
        }
        if (allowedKinds.isEmpty()) {
            return Optional.empty();
        }

        Queue<EntityView> queue = new ArrayDeque<>();
        Set<EntityView> visited = new HashSet<>();
        Map<EntityView, EntityView> prevEntity = new HashMap<>();
        Map<EntityView, RelationView> prevRelation = new HashMap<>();

        visited.add(source);
        queue.add(source);

        while (!queue.isEmpty()) {
            EntityView current = queue.poll();
            for (RelationView rel : current.getOutgoingRelations()) {
                if (!allowedKinds.contains(rel.kind())) {
                    continue;
                }
                Optional<EntityView> nextOpt = findEntity(rel.targetEntity());
                if (nextOpt.isEmpty()) {
                    continue;
                }
                EntityView next = nextOpt.get();
                if (!visited.add(next)) {
                    continue;
                }
                prevEntity.put(next, current);
                prevRelation.put(next, rel);
                if (next.equals(target)) {
                    return Optional.of(reconstructPath(source, target, prevEntity, prevRelation));
                }
                queue.add(next);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns all distinct entities reachable from {@code sourceEntity} via one or more outgoing
     * relations of any {@link RelationKind}, in BFS discovery order.
     *
     * <p>{@code sourceEntity} itself is included only if reachable via a non-empty cycle.
     * Returns an empty list if {@code sourceEntity} is {@code null}, blank, or not present in this
     * schema. External targets not present in this schema are ignored.
     */
    public List<EntityView> reachableEntities(String sourceEntity) {
        return reachableEntities(sourceEntity, ALL_RELATION_KINDS);
    }

    /**
     * Returns all distinct entities reachable from {@code sourceEntity} via one or more outgoing
     * relations whose {@link RelationKind} is in {@code allowedKinds}, in BFS discovery order.
     *
     * <p>{@code sourceEntity} itself is included only if reachable via a non-empty cycle.
     * Returns an empty list if {@code sourceEntity} is {@code null}, blank, or not present in this
     * schema. External targets not present in this schema are ignored.
     */
    public List<EntityView> reachableEntities(String sourceEntity, Set<RelationKind> allowedKinds) {
        Objects.requireNonNull(allowedKinds, "allowedKinds must not be null");
        Optional<EntityView> sourceOpt = findEntity(sourceEntity);
        if (sourceOpt.isEmpty() || allowedKinds.isEmpty()) {
            return List.of();
        }
        EntityView source = sourceOpt.get();
        Queue<EntityView> queue = new ArrayDeque<>();
        Set<EntityView> visited = new LinkedHashSet<>();
        queue.add(source);

        while (!queue.isEmpty()) {
            EntityView current = queue.poll();
            for (RelationView rel : current.getOutgoingRelations()) {
                if (!allowedKinds.contains(rel.kind())) {
                    continue;
                }
                Optional<EntityView> nextOpt = findEntity(rel.targetEntity());
                if (nextOpt.isEmpty()) {
                    continue;
                }
                EntityView next = nextOpt.get();
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return List.copyOf(visited);
    }

    private static List<RelationView> reconstructPath(
            EntityView source,
            EntityView target,
            Map<EntityView, EntityView> prevEntity,
            Map<EntityView, RelationView> prevRelation) {
        List<RelationView> reversed = new ArrayList<>();
        EntityView cursor = target;
        while (!cursor.equals(source)) {
            reversed.add(prevRelation.get(cursor));
            cursor = prevEntity.get(cursor);
        }
        Collections.reverse(reversed);
        return List.copyOf(reversed);
    }

    // Repeated declarations with the same spelling represent a single candidate name.
    private static boolean matches(String name, Stream<String> names) {
        return NameLookup.find(names.distinct().toList(), n -> n, name).isPresent();
    }

    private static boolean hasFeature(SchemaTypeView type, String name) {
        return matches(name, Stream.of(
                type.getAttributes().stream().map(AttributeView::name),
                type.getReferences().stream().map(ReferenceView::name),
                type.getAggregates().stream().map(AggregateView::name),
                type.getKeys().stream().flatMap(k -> k.name().stream())).flatMap(s -> s));
    }

    private static <T extends SchemaTypeView> List<T> typesWithFeature(List<T> types, String name) {
        return types.stream().filter(t -> hasFeature(t, name)).toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithAll(
            List<T> types,
            Collection<String> names,
            BiPredicate<T, String> matcher) {
        if (names == null || names.isEmpty() || names.stream().anyMatch(n -> n == null || n.isBlank())) {
            return List.of();
        }
        List<String> requested = List.copyOf(names);
        return types.stream()
                .filter(type -> requested.stream().allMatch(name -> matcher.test(type, name)))
                .toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithAll(
            List<T> types,
            String[] names,
            BiPredicate<T, String> matcher) {
        return names == null ? List.of() : typesWithAll(types, Arrays.asList(names), matcher);
    }

    private static <T extends SchemaTypeView> List<T> typesWithAttribute(List<T> types, String name) {
        return types.stream().filter(t -> t.findAttribute(name).isPresent()).toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithEffectiveAttribute(List<T> types, String name) {
        return types.stream().filter(t -> t.findEffectiveAttribute(name).isPresent()).toList();
    }

    private static boolean hasReference(SchemaTypeView type, String name) {
        return matches(name, type.getReferences().stream().map(ReferenceView::name));
    }

    private static boolean hasAggregate(SchemaTypeView type, String name) {
        return matches(name, type.getAggregates().stream().map(AggregateView::name));
    }

    private static boolean hasKey(SchemaTypeView type, String name) {
        return matches(name, type.getKeys().stream().flatMap(k -> k.name().stream()));
    }

    private static <T extends SchemaTypeView> List<T> typesWithReference(List<T> types, String name) {
        return types.stream().filter(t -> hasReference(t, name)).toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithAggregate(List<T> types, String name) {
        return types.stream().filter(t -> hasAggregate(t, name)).toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithKey(List<T> types, String name) {
        return types.stream().filter(t -> hasKey(t, name)).toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithAttribute(
            List<T> types,
            Predicate<? super AttributeView> predicate) {
        Objects.requireNonNull(predicate, "predicate");
        return types.stream().filter(t -> t.getAttributes().stream().anyMatch(predicate)).toList();
    }

    private static <T extends SchemaTypeView> List<T> typesWithReference(
            List<T> types,
            Predicate<? super ReferenceView> predicate) {
        Objects.requireNonNull(predicate, "predicate");
        return types.stream().filter(t -> t.getReferences().stream().anyMatch(predicate)).toList();
    }

    private static <T extends SchemaTypeView> List<T> searchByName(List<T> types, String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String needle = NameLookup.normalize(text.trim());
        return types.stream()
                .filter(t -> NameLookup.normalize(t.getName()).contains(needle))
                .toList();
    }

    private static <T extends SchemaTypeView> List<T> searchByNameOrFeature(List<T> types, String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String needle = NameLookup.normalize(text.trim());
        return types.stream()
                .filter(t -> NameLookup.normalize(t.getName()).contains(needle)
                        || t.getAttributes().stream().anyMatch(a -> NameLookup.normalize(a.name()).contains(needle))
                        || t.getReferences().stream().anyMatch(r -> NameLookup.normalize(r.name()).contains(needle))
                        || t.getAggregates().stream().anyMatch(a -> NameLookup.normalize(a.name()).contains(needle)))
                .toList();
    }

    /** Returns entities with a matching local attribute, reference, aggregate or key by full name, once in schema order. */
    public List<EntityView> entitiesWithFeature(String name) {
        return typesWithFeature(entityIndex.items(), name);
    }

    /** Returns entities that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<EntityView> entitiesWithFeatures(String... names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasFeature);
    }

    /** Returns entities that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<EntityView> entitiesWithFeatures(Collection<String> names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasFeature);
    }

    /** Returns entities with a matching local attribute by full name, once in schema order. */
    public List<EntityView> entitiesWithAttribute(String name) {
        return typesWithAttribute(entityIndex.items(), name);
    }

    /** Returns entities that declare every requested local attribute by full name, once in schema order. */
    public List<EntityView> entitiesWithAttributes(String... names) {
        return typesWithAll(entityIndex.items(), names, (t, n) -> t.findAttribute(n).isPresent());
    }

    /** Returns entities that declare every requested local attribute by full name, once in schema order. */
    public List<EntityView> entitiesWithAttributes(Collection<String> names) {
        return typesWithAll(entityIndex.items(), names, (t, n) -> t.findAttribute(n).isPresent());
    }

    /** Returns entities with a matching local or inherited attribute by full name, once in schema order. */
    public List<EntityView> entitiesWithEffectiveAttribute(String name) {
        return typesWithEffectiveAttribute(entityIndex.items(), name);
    }

    /** Returns entities that have every requested local or inherited attribute by full name, once in schema order. */
    public List<EntityView> entitiesWithEffectiveAttributes(String... names) {
        return typesWithAll(entityIndex.items(), names, (t, n) -> t.findEffectiveAttribute(n).isPresent());
    }

    /** Returns entities that have every requested local or inherited attribute by full name, once in schema order. */
    public List<EntityView> entitiesWithEffectiveAttributes(Collection<String> names) {
        return typesWithAll(entityIndex.items(), names, (t, n) -> t.findEffectiveAttribute(n).isPresent());
    }

    /** Returns entities with a matching local reference by full name, once in schema order. */
    public List<EntityView> entitiesWithReference(String name) {
        return typesWithReference(entityIndex.items(), name);
    }

    /** Returns entities that declare every requested local reference by full name, once in schema order. */
    public List<EntityView> entitiesWithReferences(String... names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasReference);
    }

    /** Returns entities that declare every requested local reference by full name, once in schema order. */
    public List<EntityView> entitiesWithReferences(Collection<String> names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasReference);
    }

    /** Returns entities with a matching local aggregate by full name, once in schema order. */
    public List<EntityView> entitiesWithAggregate(String name) {
        return typesWithAggregate(entityIndex.items(), name);
    }

    /** Returns entities that declare every requested local aggregate by full name, once in schema order. */
    public List<EntityView> entitiesWithAggregates(String... names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasAggregate);
    }

    /** Returns entities that declare every requested local aggregate by full name, once in schema order. */
    public List<EntityView> entitiesWithAggregates(Collection<String> names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasAggregate);
    }

    /** Returns entities with a matching named local key by full name, once in schema order. */
    public List<EntityView> entitiesWithKey(String name) {
        return typesWithKey(entityIndex.items(), name);
    }

    /** Returns entities that declare every requested named local key by full name, once in schema order. */
    public List<EntityView> entitiesWithKeys(String... names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasKey);
    }

    /** Returns entities that declare every requested named local key by full name, once in schema order. */
    public List<EntityView> entitiesWithKeys(Collection<String> names) {
        return typesWithAll(entityIndex.items(), names, SchemaView::hasKey);
    }

    /** Returns entities with a matching local attribute, once in schema order. */
    public List<EntityView> entitiesWithAttribute(Predicate<? super AttributeView> predicate) {
        return typesWithAttribute(entityIndex.items(), predicate);
    }

    /** Returns entities with a matching local reference, once in schema order. */
    public List<EntityView> entitiesWithReference(Predicate<? super ReferenceView> predicate) {
        return typesWithReference(entityIndex.items(), predicate);
    }

    /**
     * Searches entities whose name contains {@code text} (case-insensitive).
     */
    public List<EntityView> searchEntities(String text) {
        return searchByName(entityIndex.items(), text);
    }

    /**
     * Searches entities whose name OR any attribute, reference, or aggregate name contains
     * {@code text} (case-insensitive).
     */
    public List<EntityView> searchEntitiesByNameOrFeature(String text) {
        return searchByNameOrFeature(entityIndex.items(), text);
    }

    /** Returns all relationship types in schema declaration order. */
    public List<RelationshipTypeView> getRelationshipTypes() {
        return relationshipIndex.items();
    }

    /**
     * Finds a relationship type by name (exact match preferred, case-insensitive fallback).
     */
    public Optional<RelationshipTypeView> findRelationshipType(String relTypeName) {
        return relationshipIndex.find(relTypeName);
    }

    /** Returns relationship types with a matching local attribute, reference, aggregate or key by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithFeature(String name) {
        return typesWithFeature(relationshipIndex.items(), name);
    }

    /** Returns relationship types that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithFeatures(String... names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasFeature);
    }

    /** Returns relationship types that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithFeatures(Collection<String> names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasFeature);
    }

    /** Returns relationship types with a matching local attribute by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAttribute(String name) {
        return typesWithAttribute(relationshipIndex.items(), name);
    }

    /** Returns relationship types that declare every requested local attribute by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAttributes(String... names) {
        return typesWithAll(relationshipIndex.items(), names, (t, n) -> t.findAttribute(n).isPresent());
    }

    /** Returns relationship types that declare every requested local attribute by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAttributes(Collection<String> names) {
        return typesWithAll(relationshipIndex.items(), names, (t, n) -> t.findAttribute(n).isPresent());
    }

    /** Returns relationship types with a matching local or inherited attribute by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithEffectiveAttribute(String name) {
        return typesWithEffectiveAttribute(relationshipIndex.items(), name);
    }

    /** Returns relationship types that have every requested local or inherited attribute by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithEffectiveAttributes(String... names) {
        return typesWithAll(relationshipIndex.items(), names, (t, n) -> t.findEffectiveAttribute(n).isPresent());
    }

    /** Returns relationship types that have every requested local or inherited attribute by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithEffectiveAttributes(Collection<String> names) {
        return typesWithAll(relationshipIndex.items(), names, (t, n) -> t.findEffectiveAttribute(n).isPresent());
    }

    /** Returns relationship types with a matching local reference by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithReference(String name) {
        return typesWithReference(relationshipIndex.items(), name);
    }

    /** Returns relationship types that declare every requested local reference by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithReferences(String... names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasReference);
    }

    /** Returns relationship types that declare every requested local reference by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithReferences(Collection<String> names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasReference);
    }

    /** Returns relationship types with a matching local aggregate by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAggregate(String name) {
        return typesWithAggregate(relationshipIndex.items(), name);
    }

    /** Returns relationship types that declare every requested local aggregate by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAggregates(String... names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasAggregate);
    }

    /** Returns relationship types that declare every requested local aggregate by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAggregates(Collection<String> names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasAggregate);
    }

    /** Returns relationship types with a matching named local key by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithKey(String name) {
        return typesWithKey(relationshipIndex.items(), name);
    }

    /** Returns relationship types that declare every requested named local key by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithKeys(String... names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasKey);
    }

    /** Returns relationship types that declare every requested named local key by full name, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithKeys(Collection<String> names) {
        return typesWithAll(relationshipIndex.items(), names, SchemaView::hasKey);
    }

    /** Returns relationship types with a matching local attribute, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithAttribute(Predicate<? super AttributeView> predicate) {
        return typesWithAttribute(relationshipIndex.items(), predicate);
    }

    /** Returns relationship types with a matching local reference, once in schema order. */
    public List<RelationshipTypeView> relationshipTypesWithReference(Predicate<? super ReferenceView> predicate) {
        return typesWithReference(relationshipIndex.items(), predicate);
    }

    /**
     * Searches relationship types whose name contains {@code text} (case-insensitive).
     */
    public List<RelationshipTypeView> searchRelationshipTypes(String text) {
        return searchByName(relationshipIndex.items(), text);
    }

    /**
     * Searches relationship types whose name OR any attribute, reference, or aggregate name contains
     * {@code text} (case-insensitive).
     */
    public List<RelationshipTypeView> searchRelationshipTypesByNameOrFeature(String text) {
        return searchByNameOrFeature(relationshipIndex.items(), text);
    }

    /** Returns the precomputed structural summary of this schema. */
    public SchemaSummary getSummary() {
        return summary;
    }

    /** Returns the underlying EMF {@link USchema} model wrapped by this view. */
    public USchema unwrap() {
        return delegate;
    }

    /**
     * Propagates {@link Reference#getOpposite()} symmetry for the view layer without mutating EMF:
     * when {@code r1.getOpposite() == r2} and {@code r2} belongs to the schema without an explicit
     * opposite of its own, {@code r2} records {@code r1.getName()} only if all candidates agree.
     */
    static Map<Reference, String> collectInferredOpposites(USchema schema) {
        Set<Reference> schemaRefs = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Reference> orderedRefs = new ArrayList<>();
        collectReferences(schema.getEntities(), schemaRefs, orderedRefs);
        collectReferences(schema.getRelationships(), schemaRefs, orderedRefs);

        Map<Reference, FeatureConsolidator.OppositeNames> candidates = new IdentityHashMap<>();
        for (Reference r1 : orderedRefs) {
            Reference r2 = r1.getOpposite();
            if (r2 == null || !schemaRefs.contains(r2)) {
                continue;
            }
            String r1Name = r1.getName();
            if (r1Name == null || r1Name.isBlank()) {
                continue;
            }
            String explicitR2Opposite = r2.getOpposite() != null ? r2.getOpposite().getName() : null;
            if (explicitR2Opposite == null || explicitR2Opposite.isBlank()) {
                candidates.computeIfAbsent(r2, _ -> new FeatureConsolidator.OppositeNames()).add(r1Name);
            }
        }
        Map<Reference, String> inferredOpposites = new IdentityHashMap<>();
        candidates.forEach((ref, names) ->
                names.uniqueName().ifPresent(name -> inferredOpposites.put(ref, name)));
        return inferredOpposites;
    }

    private static void collectReferences(
            List<? extends SchemaType> schemaTypes,
            Set<Reference> schemaRefs,
            List<Reference> orderedRefs) {
        for (SchemaType schemaType : schemaTypes) {
            for (StructuralVariation variation : schemaType.getVariations()) {
                for (Feature feature : variation.getFeatures()) {
                    if (feature instanceof Reference ref && schemaRefs.add(ref)) {
                        orderedRefs.add(ref);
                    }
                }
            }
        }
    }

    private record LocalTargetKey(RelationKind kind, String name, String targetEntity) {
    }

    private static Map<LocalTargetKey, EntityView> collectLocalTargets(
            EntityView entity,
            Map<SchemaType, SchemaTypeView> byEcoreType) {
        Map<LocalTargetKey, EntityView> localTargets = new HashMap<>();
        for (StructuralVariation variation : entity.unwrap().getVariations()) {
            for (Feature feature : variation.getFeatures()) {
                switch (feature) {
                    case Reference ref -> {
                        if (byEcoreType.get(ref.getRefsTo()) instanceof EntityView targetView) {
                            localTargets.putIfAbsent(
                                    new LocalTargetKey(
                                            RelationKind.REFERENCE,
                                            Objects.requireNonNullElse(ref.getName(), ""),
                                            targetView.getName()),
                                    targetView);
                        }
                    }
                    case Aggregate aggr -> {
                        String aggrName = Objects.requireNonNullElse(aggr.getName(), "");
                        for (StructuralVariation targetVar : aggr.getAggregates()) {
                            if (targetVar != null
                                    && byEcoreType.get(targetVar.getContainer()) instanceof EntityView targetView) {
                                localTargets.putIfAbsent(
                                        new LocalTargetKey(RelationKind.AGGREGATE, aggrName, targetView.getName()),
                                        targetView);
                            }
                        }
                    }
                    case null, default -> {
                    }
                }
            }
        }
        return localTargets;
    }

    private record TypeIndex<T extends SchemaTypeView>(
            List<T> items,
            Map<String, T> byExactName,
            Map<String, T> byLowerName) {

        Optional<T> find(String name) {
            if (name == null || name.isBlank()) {
                return Optional.empty();
            }
            T exact = byExactName.get(name);
            if (exact != null) {
                return Optional.of(exact);
            }
            return Optional.ofNullable(byLowerName.get(NameLookup.normalize(name)));
        }
    }

    private static <E extends SchemaType, V extends SchemaTypeView> TypeIndex<V> indexTypes(
            List<E> ecoreTypes,
            String kind,
            Function<E, V> factory,
            Map<SchemaType, SchemaTypeView> byEcoreType) {
        List<V> list = new ArrayList<>(ecoreTypes.size());
        Map<String, V> exactMap = new LinkedHashMap<>();
        Map<String, V> lowerMap = new HashMap<>();
        for (E ecoreType : ecoreTypes) {
            V view = factory.apply(ecoreType);
            registerUnique(kind, view, exactMap, lowerMap);
            list.add(view);
            byEcoreType.put(ecoreType, view);
        }
        return new TypeIndex<>(List.copyOf(list), Map.copyOf(exactMap), Map.copyOf(lowerMap));
    }

    private static <T extends SchemaTypeView> void registerUnique(
            String kind,
            T view,
            Map<String, T> exactMap,
            Map<String, T> lowerMap) {
        String typeName = view.getName();
        if (typeName.isBlank()) {
            throw new IllegalArgumentException(kind + " name must not be blank");
        }
        if (exactMap.putIfAbsent(typeName, view) != null) {
            throw new IllegalArgumentException("Duplicate " + kind + " name: '" + typeName + "'");
        }
        T existing = lowerMap.putIfAbsent(NameLookup.normalize(typeName), view);
        if (existing != null) {
            throw new IllegalArgumentException(
                    "Duplicate " + kind + " name (case-insensitive collision): '" + typeName
                            + "' conflicts with existing " + kind + " '" + existing.getName() + "'");
        }
    }

    /** Returns a concise string representation of this schema view. */
    @Override
    public String toString() {
        return "SchemaView[" + name + ", entities=" + entityIndex.items().size()
                + ", relationshipTypes=" + relationshipIndex.items().size() + "]";
    }
}

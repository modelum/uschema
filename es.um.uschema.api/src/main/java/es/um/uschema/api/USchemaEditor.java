package es.um.uschema.api;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.emf.ecore.util.EcoreUtil;

import es.um.uschema.USchema.Attribute;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

/**
 * Interactive editing of schemas, entities, relationship types and local features on a private model.
 * Selections remain live; immutable views returned by queries describe the state at the time of the query.
 * Use from a single thread.
 */
public final class USchemaEditor {
    private final USchema model;
    private int batchDepth;
    private final Deque<USchema> checkpoints = new ArrayDeque<>();

    private USchemaEditor(USchema model) {
        this.model = model;
    }

    /** Creates an empty, named schema. */
    public static USchemaEditor create(String name) {
        return new USchemaEditor(USchemaFactory.eINSTANCE.createUSchema()).rename(name);
    }

    /** Returns the current schema name. */
    public String getName() {
        return model.getName();
    }

    /** Renames the schema after validating that {@code name} is non-blank. */
    public USchemaEditor rename(String name) {
        requireName(name);
        model.setName(name);
        return this;
    }

    /** Creates a non-root entity with variation 1 ready to receive attributes. */
    public EntityEditor addEntity(String name) {
        requireTypeNameAvailable(model.getEntities(), name, null, "Entity");
        var entity = USchemaFactory.eINSTANCE.createEntityType();
        entity.setName(name);
        addInitialVariation(entity);
        model.getEntities().add(entity);
        return new EntityEditor(entity, entity.getVariations());
    }

    /** Renames the entity in place, preserving links and live selections. */
    public USchemaEditor renameEntity(String name, String newName) {
        var entity = requireType(model.getEntities(), name, "entity");
        requireTypeNameAvailable(model.getEntities(), newName, entity, "Entity");
        entity.setName(newName);
        return this;
    }

    /** Rejects removal if surviving objects refer to the entity or any of its contents. */
    public USchemaEditor removeEntity(String name) {
        var entity = requireType(model.getEntities(), name, "entity");
        return removeType(entity, model.getEntities(), "Entity");
    }

    /** Creates a relationship type with variation 1 ready to receive features. */
    public RelationshipTypeEditor addRelationshipType(String name) {
        requireTypeNameAvailable(model.getRelationships(), name, null, "Relationship type");
        var relType = USchemaFactory.eINSTANCE.createRelationshipType();
        relType.setName(name);
        addInitialVariation(relType);
        model.getRelationships().add(relType);
        return new RelationshipTypeEditor(relType, relType.getVariations());
    }

    /** Renames the relationship type in place, preserving links and live selections. */
    public USchemaEditor renameRelationshipType(String name, String newName) {
        var relType = requireType(model.getRelationships(), name, "relationship type");
        requireTypeNameAvailable(model.getRelationships(), newName, relType, "Relationship type");
        relType.setName(newName);
        return this;
    }

    /** Rejects removal if surviving objects refer to the relationship type or any of its contents. */
    public USchemaEditor removeRelationshipType(String name) {
        var relType = requireType(model.getRelationships(), name, "relationship type");
        return removeType(relType, model.getRelationships(), "Relationship type");
    }

    private static void addInitialVariation(SchemaType type) {
        var variation = USchemaFactory.eINSTANCE.createStructuralVariation();
        variation.setVariationId(1);
        type.getVariations().add(variation);
    }

    private USchemaEditor removeType(SchemaType type, List<? extends SchemaType> container, String label) {
        var contents = model.eAllContents();
        while (contents.hasNext()) {
            var source = contents.next();
            if (source == type) {
                contents.prune();
                continue;
            }
            for (var target : source.eCrossReferences()) {
                if (EcoreUtil.isAncestor(type, target)) {
                    throw new IllegalStateException(label + " is still used by " + source.eClass().getName()
                            + ": " + type.getName());
                }
            }
        }
        container.remove(type);
        return this;
    }

    private static <T extends SchemaType> T requireType(List<T> types, String name, String kind) {
        return NameLookup.require(types, SchemaType::getName, name, kind);
    }

    private static <T extends SchemaType> void requireTypeNameAvailable(
            List<T> types, String name, T current, String label) {
        requireName(name);
        String normalized = NameLookup.normalize(name);
        if (types.stream().anyMatch(other -> other != current
                && other.getName() != null
                && NameLookup.normalize(other.getName()).equals(normalized))) {
            throw new IllegalArgumentException(label + " already exists: " + name);
        }
    }

    private static void requireName(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Name must not be blank");
        }
    }

    /** Loads the model at {@code path} into an independent editing session. */
    public static USchemaEditor open(String path) {
        return open(Path.of(path));
    }

    /** Loads the model at {@code path} into an independent editing session. */
    public static USchemaEditor open(Path path) {
        return new USchemaEditor(USchemaLoader.load(path).unwrap());
    }

    /** Starts an independent editing session without modifying the source model. */
    public static USchemaEditor from(SchemaView schema) {
        return new USchemaEditor(EcoreUtil.copy(schema.unwrap()));
    }

    /** Returns a detached view for all standard schema queries. */
    public SchemaView snapshot() {
        return USchemaLoader.from(EcoreUtil.copy(model));
    }

    /** Starts a new change group by saving a checkpoint of the current model state. Groups may be nested. */
    public USchemaEditor begin() {
        checkpoints.push(EcoreUtil.copy(model));
        return this;
    }

    /** Confirms the current change group, keeping all edits made since the matching {@link #begin()}. */
    public USchemaEditor commit() {
        if (batchDepth > 0 && checkpoints.size() == batchDepth) {
            throw new IllegalStateException("Only batch() can close its own change group");
        }
        if (checkpoints.isEmpty()) {
            throw new IllegalStateException("No active change group to commit");
        }
        checkpoints.pop();
        return this;
    }

    /** Reverts all edits made since the matching {@link #begin()}, restoring the previous checkpoint. */
    public USchemaEditor rollback() {
        if (batchDepth > 0 && checkpoints.size() == batchDepth) {
            throw new IllegalStateException("Only batch() can close its own change group");
        }
        if (checkpoints.isEmpty()) {
            throw new IllegalStateException("No active change group to roll back");
        }
        restore(checkpoints.pop());
        return this;
    }

    /**
     * Executes {@code actions} inside a change group, committing on normal completion
     * or rolling back and rethrowing if an exception occurs. Manual groups opened
     * by the callback must be balanced. Only batch itself may close its checkpoint.
     */
    public USchemaEditor batch(Consumer<USchemaEditor> actions) {
        Objects.requireNonNull(actions, "actions");
        int outerDepth = batchDepth;
        begin();
        batchDepth = checkpoints.size();
        try {
            actions.accept(this);
            if (checkpoints.size() != batchDepth) {
                throw new IllegalStateException("Unclosed change group inside batch()");
            }
            checkpoints.pop();
        } catch (Throwable t) {
            while (checkpoints.size() > batchDepth) {
                checkpoints.pop();
            }
            restore(checkpoints.pop());
            throw t;
        } finally {
            batchDepth = outerDepth;
        }
        return this;
    }

    /** Returns whether at least one change group is currently active. */
    public boolean inBatch() {
        return !checkpoints.isEmpty();
    }

    private void restore(USchema checkpoint) {
        model.setName(checkpoint.getName());
        model.getEntities().clear();
        model.getEntities().addAll(List.copyOf(checkpoint.getEntities()));
        model.getRelationships().clear();
        model.getRelationships().addAll(List.copyOf(checkpoint.getRelationships()));
    }

    /**
     * Returns an immutable list of integrity errors, empty when all checks pass.
     * Checks names, cardinalities, required links and dangling references. Type names
     * are compared ignoring case within each kind. Feature names are exact within
     * each variation. Repeated variation IDs and unnamed keys are permitted.
     * <pre>{@code
     * var editor = USchemaEditor.open("tienda.xmi");
     * var errors = editor.validate();
     * if (errors.isEmpty()) {
     *     editor.save("tienda-editada.xmi");
     * } else {
     *     errors.forEach(System.err::println);
     * }
     * }</pre>
     */
    public List<String> validate() {
        return ModelValidator.validate(model);
    }

    /** @see #save(Path) */
    public void save(String path) {
        save(Path.of(path));
    }

    /**
     * Validates the current model before writing it.
     * @throws IllegalStateException if validation fails, leaving the destination untouched
     */
    public void save(Path path) {
        var errors = validate();
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Invalid U-Schema model: " + String.join("; ", errors));
        }
        USchemaWriter.save(model, path);
    }

    /** Returns live editors for all entities in declaration order. */
    public List<EntityEditor> entities() {
        return model.getEntities().stream()
                .map(USchemaEditor::entityEditor)
                .toList();
    }

    /** Returns live editors for all root entities in declaration order. */
    public List<EntityEditor> rootEntities() {
        return model.getEntities().stream()
                .filter(EntityType::isRoot)
                .map(USchemaEditor::entityEditor)
                .toList();
    }

    /** Selects an entity or throws IllegalArgumentException for missing or ambiguous names. */
    public EntityEditor entity(String name) {
        return selectType(model.getEntities(), name, "entity", USchemaEditor::entityEditor);
    }

    /** Selects a relationship type or throws IllegalArgumentException for missing or ambiguous names. */
    public RelationshipTypeEditor relationshipType(String name) {
        return selectType(
                model.getRelationships(),
                name,
                "relationship type",
                USchemaEditor::relationshipTypeEditor);
    }

    private static EntityEditor entityEditor(EntityType entity) {
        return new EntityEditor(entity, entity.getVariations());
    }

    private static RelationshipTypeEditor relationshipTypeEditor(RelationshipType relType) {
        return new RelationshipTypeEditor(relType, relType.getVariations());
    }

    private static <T extends SchemaType, E extends SchemaTypeEditor<T, E>> E selectType(
            List<T> types,
            String name,
            String kind,
            Function<T, E> editorFactory) {
        return editorFactory.apply(requireType(types, name, kind));
    }

    private <V extends SchemaTypeView, E extends SchemaTypeEditor<?, E>> List<E> schemaTypes(
            Function<SchemaView, List<V>> query,
            Function<V, E> wrap) {
        return query.apply(new SchemaView(model)).stream()
                .map(wrap)
                .toList();
    }

    private List<EntityEditor> selectEntities(Function<SchemaView, List<EntityView>> query) {
        return schemaTypes(query, view -> entityEditor(view.unwrap()));
    }

    private List<RelationshipTypeEditor> selectRelationshipTypes(
            Function<SchemaView, List<RelationshipTypeView>> query) {
        return schemaTypes(query, view -> relationshipTypeEditor(view.unwrap()));
    }

    /** Selects entities with a matching local attribute, reference, aggregate or key by full name, once in schema order. */
    public List<EntityEditor> entitiesWithFeature(String name) {
        return selectEntities(view -> view.entitiesWithFeature(name));
    }

    /** Selects entities that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<EntityEditor> entitiesWithFeatures(String... names) {
        return selectEntities(view -> view.entitiesWithFeatures(names));
    }

    /** Selects entities that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<EntityEditor> entitiesWithFeatures(Collection<String> names) {
        return selectEntities(view -> view.entitiesWithFeatures(names));
    }

    /** Selects entities with a matching local attribute by full name, once in schema order. */
    public List<EntityEditor> entitiesWithAttribute(String name) {
        return selectEntities(view -> view.entitiesWithAttribute(name));
    }

    /** Selects entities that declare every requested local attribute by full name, once in schema order. */
    public List<EntityEditor> entitiesWithAttributes(String... names) {
        return selectEntities(view -> view.entitiesWithAttributes(names));
    }

    /** Selects entities that declare every requested local attribute by full name, once in schema order. */
    public List<EntityEditor> entitiesWithAttributes(Collection<String> names) {
        return selectEntities(view -> view.entitiesWithAttributes(names));
    }

    /** Selects entities with a matching local or inherited attribute by full name, once in schema order. */
    public List<EntityEditor> entitiesWithEffectiveAttribute(String name) {
        return selectEntities(view -> view.entitiesWithEffectiveAttribute(name));
    }

    /** Selects entities that have every requested local or inherited attribute by full name, once in schema order. */
    public List<EntityEditor> entitiesWithEffectiveAttributes(String... names) {
        return selectEntities(view -> view.entitiesWithEffectiveAttributes(names));
    }

    /** Selects entities that have every requested local or inherited attribute by full name, once in schema order. */
    public List<EntityEditor> entitiesWithEffectiveAttributes(Collection<String> names) {
        return selectEntities(view -> view.entitiesWithEffectiveAttributes(names));
    }

    /** Selects entities with a matching local reference by full name, once in schema order. */
    public List<EntityEditor> entitiesWithReference(String name) {
        return selectEntities(view -> view.entitiesWithReference(name));
    }

    /** Selects entities that declare every requested local reference by full name, once in schema order. */
    public List<EntityEditor> entitiesWithReferences(String... names) {
        return selectEntities(view -> view.entitiesWithReferences(names));
    }

    /** Selects entities that declare every requested local reference by full name, once in schema order. */
    public List<EntityEditor> entitiesWithReferences(Collection<String> names) {
        return selectEntities(view -> view.entitiesWithReferences(names));
    }

    /** Selects entities with a matching local aggregate by full name, once in schema order. */
    public List<EntityEditor> entitiesWithAggregate(String name) {
        return selectEntities(view -> view.entitiesWithAggregate(name));
    }

    /** Selects entities that declare every requested local aggregate by full name, once in schema order. */
    public List<EntityEditor> entitiesWithAggregates(String... names) {
        return selectEntities(view -> view.entitiesWithAggregates(names));
    }

    /** Selects entities that declare every requested local aggregate by full name, once in schema order. */
    public List<EntityEditor> entitiesWithAggregates(Collection<String> names) {
        return selectEntities(view -> view.entitiesWithAggregates(names));
    }

    /** Selects entities with a matching named local key by full name, once in schema order. */
    public List<EntityEditor> entitiesWithKey(String name) {
        return selectEntities(view -> view.entitiesWithKey(name));
    }

    /** Selects entities that declare every requested named local key by full name, once in schema order. */
    public List<EntityEditor> entitiesWithKeys(String... names) {
        return selectEntities(view -> view.entitiesWithKeys(names));
    }

    /** Selects entities that declare every requested named local key by full name, once in schema order. */
    public List<EntityEditor> entitiesWithKeys(Collection<String> names) {
        return selectEntities(view -> view.entitiesWithKeys(names));
    }

    /** Selects entities with a matching local attribute, once in schema order. */
    public List<EntityEditor> entitiesWithAttribute(Predicate<? super AttributeView> predicate) {
        return selectEntities(view -> view.entitiesWithAttribute(predicate));
    }

    /** Selects entities with a matching local reference, once in schema order. */
    public List<EntityEditor> entitiesWithReference(Predicate<? super ReferenceView> predicate) {
        return selectEntities(view -> view.entitiesWithReference(predicate));
    }

    /** Searches entities whose name contains {@code text} (case-insensitive). */
    public List<EntityEditor> searchEntities(String text) {
        return selectEntities(view -> view.searchEntities(text));
    }

    /** Searches entities whose name or any local feature name contains {@code text} (case-insensitive). */
    public List<EntityEditor> searchEntitiesByNameOrFeature(String text) {
        return selectEntities(view -> view.searchEntitiesByNameOrFeature(text));
    }

    /** Selects relationship types with a matching local attribute, reference, aggregate or key by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithFeature(String name) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithFeature(name));
    }

    /** Selects relationship types that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithFeatures(String... names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithFeatures(names));
    }

    /** Selects relationship types that declare every requested local feature (attribute, reference, aggregate or named key), once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithFeatures(Collection<String> names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithFeatures(names));
    }

    /** Selects relationship types with a matching local attribute by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAttribute(String name) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAttribute(name));
    }

    /** Selects relationship types that declare every requested local attribute by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAttributes(String... names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAttributes(names));
    }

    /** Selects relationship types that declare every requested local attribute by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAttributes(Collection<String> names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAttributes(names));
    }

    /** Selects relationship types with a matching local or inherited attribute by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithEffectiveAttribute(String name) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithEffectiveAttribute(name));
    }

    /** Selects relationship types that have every requested local or inherited attribute by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithEffectiveAttributes(String... names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithEffectiveAttributes(names));
    }

    /** Selects relationship types that have every requested local or inherited attribute by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithEffectiveAttributes(Collection<String> names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithEffectiveAttributes(names));
    }

    /** Selects relationship types with a matching local reference by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithReference(String name) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithReference(name));
    }

    /** Selects relationship types that declare every requested local reference by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithReferences(String... names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithReferences(names));
    }

    /** Selects relationship types that declare every requested local reference by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithReferences(Collection<String> names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithReferences(names));
    }

    /** Selects relationship types with a matching local aggregate by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAggregate(String name) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAggregate(name));
    }

    /** Selects relationship types that declare every requested local aggregate by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAggregates(String... names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAggregates(names));
    }

    /** Selects relationship types that declare every requested local aggregate by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAggregates(Collection<String> names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAggregates(names));
    }

    /** Selects relationship types with a matching named local key by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithKey(String name) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithKey(name));
    }

    /** Selects relationship types that declare every requested named local key by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithKeys(String... names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithKeys(names));
    }

    /** Selects relationship types that declare every requested named local key by full name, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithKeys(Collection<String> names) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithKeys(names));
    }

    /** Selects relationship types with a matching local attribute, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithAttribute(Predicate<? super AttributeView> predicate) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithAttribute(predicate));
    }

    /** Selects relationship types with a matching local reference, once in schema order. */
    public List<RelationshipTypeEditor> relationshipTypesWithReference(Predicate<? super ReferenceView> predicate) {
        return selectRelationshipTypes(view -> view.relationshipTypesWithReference(predicate));
    }

    /** Searches relationship types whose name contains {@code text} (case-insensitive). */
    public List<RelationshipTypeEditor> searchRelationshipTypes(String text) {
        return selectRelationshipTypes(view -> view.searchRelationshipTypes(text));
    }

    /** Searches relationship types whose name or any local feature name contains {@code text} (case-insensitive). */
    public List<RelationshipTypeEditor> searchRelationshipTypesByNameOrFeature(String text) {
        return selectRelationshipTypes(view -> view.searchRelationshipTypesByNameOrFeature(text));
    }

    /** Returns a live summary of the current schema state. */
    public SchemaSummary summary() {
        return new SchemaView(model).getSummary();
    }

    /** Selects all variations, using the same entity lookup rules as SchemaView. */
    public Optional<EntityEditor> findEntity(String name) {
        return lookupType(model.getEntities(), name)
                .map(USchemaEditor::entityEditor);
    }

    /** Selects all variations of a relationship type, ignoring case. */
    public Optional<RelationshipTypeEditor> findRelationshipType(String name) {
        return lookupType(model.getRelationships(), name)
                .map(USchemaEditor::relationshipTypeEditor);
    }

    /** Returns live editors for all relationship types in declaration order. */
    public List<RelationshipTypeEditor> relationshipTypes() {
        return model.getRelationships().stream()
                .map(USchemaEditor::relationshipTypeEditor)
                .toList();
    }

    private static <T extends SchemaType> Optional<T> lookupType(List<T> types, String name) {
        return NameLookup.find(types, SchemaType::getName, name);
    }

    /** Common live selection for entities and relationship types. */
    public static abstract sealed class SchemaTypeEditor<T extends SchemaType, S extends SchemaTypeEditor<T, S>>
            permits EntityEditor, RelationshipTypeEditor {
        protected final T type;
        private final List<StructuralVariation> variations;

        private SchemaTypeEditor(T type, List<StructuralVariation> variations) {
            this.type = type;
            this.variations = variations; // Live EMF list for a type, immutable singleton for a selection.
        }

        protected abstract S wrap(List<StructuralVariation> selection);

        protected abstract List<? extends SchemaType> parentCandidates(USchema schema);

        protected abstract String typeLabel();

        protected abstract String removedLabel();

        protected abstract SchemaTypeView liveView(SchemaView schemaView);

        protected final USchema schema() {
            requireAttached();
            return (USchema) type.eContainer();
        }

        private SchemaTypeView liveView() {
            return liveView(new SchemaView(schema()));
        }

        private List<VariationView> liveVariations() {
            var inferredOpposites = SchemaView.collectInferredOpposites(schema());
            return variations.stream()
                    .map(v -> new VariationView(v, inferredOpposites))
                    .toList();
        }

        private StructuralVariation singleSelectedVariation() {
            requireAttached();
            if (variations.size() != 1) {
                throw new IllegalStateException(
                        "Expected a single selected variation, found " + variations.size());
            }
            return variations.getFirst();
        }

        @SuppressWarnings("unchecked")
        private S self() {
            return (S) this;
        }

        protected final void requireAttached() {
            if (type.eContainer() == null) {
                throw new IllegalStateException(removedLabel() + " has been removed: " + type.getName());
            }
            if (variations != type.getVariations() && variations.getFirst().getContainer() != type) {
                throw new IllegalStateException("Selected variation has been removed");
            }
        }

        /** Returns the name of the selected entity or relationship type. */
        public String getName() {
            requireAttached();
            return type.getName();
        }

        /** Adds an existing type of the same kind as a parent, rejecting direct and indirect cycles. */
        public S addParent(String name) {
            requireAttached();
            EntityInheritance.add(type, parentCandidates((USchema) type.eContainer()), name, typeLabel());
            return self();
        }

        /** Replaces all parents in declaration order. An empty list clears inheritance. */
        public S setParents(String... names) {
            requireAttached();
            EntityInheritance.replace(type, parentCandidates((USchema) type.eContainer()), names, typeLabel());
            return self();
        }

        /** Removes a direct parent link from the whole type. */
        public S removeParent(String name) {
            requireAttached();
            EntityInheritance.remove(type, parentCandidates((USchema) type.eContainer()), name, typeLabel());
            return self();
        }

        /** Adds an empty variation and returns a selection of just that variation. IDs may repeat. */
        public S addVariation(int id) {
            requireAttached();
            var variation = USchemaFactory.eINSTANCE.createStructuralVariation();
            variation.setVariationId(id);
            type.getVariations().add(variation);
            return wrap(List.of(variation));
        }

        /** Selects by zero-based position within this selection, even when IDs repeat. */
        public S variationAt(int index) {
            requireAttached();
            return wrap(List.of(variations.get(index)));
        }

        /** Removes a uniquely identified variation and returns the whole type. */
        public S removeVariation(int id) {
            return removeSelected(singleVariation(id));
        }

        /** Removes by zero-based position within this selection and returns the whole type. */
        public S removeVariationAt(int index) {
            requireAttached();
            return removeSelected(variations.get(index));
        }

        private StructuralVariation singleVariation(int id) {
            requireAttached();
            var matches = variations.stream().filter(v -> v.getVariationId() == id).toList();
            if (matches.size() != 1) {
                throw new IllegalArgumentException("Expected one variation with ID " + id + ", found " + matches.size());
            }
            return matches.getFirst();
        }

        private S removeSelected(StructuralVariation selected) {
            var contents = type.eContainer().eAllContents();
            while (contents.hasNext()) {
                var source = contents.next();
                if (source == selected) {
                    contents.prune();
                    continue;
                }
                for (var target : source.eCrossReferences()) {
                    if (EcoreUtil.isAncestor(selected, target)) {
                        throw new IllegalStateException("Variation " + selected.getVariationId()
                                + " is still used by " + source.eClass().getName());
                    }
                }
            }
            type.getVariations().remove(selected);
            return wrap(type.getVariations());
        }

        /** Sets the occurrence count on each selected variation. */
        public S setCount(long count) {
            requireVariations();
            if (count < 0) {
                throw new IllegalArgumentException("Count must be non-negative");
            }
            variations.forEach(v -> v.setCount(count));
            return self();
        }

        /** Sets the inclusive time range on each selected variation. */
        public S setTimestamps(long first, long last) {
            requireVariations();
            if (last < first) {
                throw new IllegalArgumentException("Last timestamp precedes first timestamp");
            }
            for (var variation : variations) {
                variation.setFirstTimestamp(first);
                variation.setLastTimestamp(last);
            }
            return self();
        }

        private void requireVariations() {
            requireAttached();
            if (variations.isEmpty()) {
                throw new IllegalStateException("The selected " + typeLabel() + " has no variations");
            }
        }

        /** Narrows the selection without changing the existing handle. */
        public S variation(int id) {
            requireAttached();
            var matches = variations.stream().filter(v -> v.getVariationId() == id).toList();
            if (matches.size() != 1) {
                throw new IllegalArgumentException("Expected one variation with ID " + id + ", found " + matches.size());
            }
            return wrap(matches);
        }

        /** Returns consolidated local attributes across the selected variations. */
        public List<AttributeView> getAttributes() {
            var variationViews = liveVariations();
            if (variationViews.isEmpty()) {
                return List.of();
            }
            if (variationViews.size() == 1) {
                return variationViews.getFirst().getAttributes();
            }
            return FeatureConsolidator.consolidateAttributes(variationViews);
        }

        /** Alias for {@link #getAttributes()}. */
        public List<AttributeView> attributes() {
            return getAttributes();
        }

        /**
         * Finds a local attribute by exact name, falling back to a unique case-insensitive match.
         * Returns {@link Optional#empty()} when the fallback is ambiguous.
         */
        public Optional<AttributeView> findAttribute(String name) {
            return NameLookup.find(getAttributes(), AttributeView::name, name);
        }

        /** Returns consolidated local keys across the selected variations. */
        public List<KeyView> keys() {
            var variationViews = liveVariations();
            if (variationViews.isEmpty()) {
                return List.of();
            }
            if (variationViews.size() == 1) {
                return variationViews.getFirst().getKeys();
            }
            return FeatureConsolidator.consolidateKeys(variationViews);
        }

        /** Returns consolidated local references across the selected variations. */
        public List<ReferenceView> references() {
            var variationViews = liveVariations();
            if (variationViews.isEmpty()) {
                return List.of();
            }
            if (variationViews.size() == 1) {
                return variationViews.getFirst().getReferences();
            }
            return FeatureConsolidator.consolidateReferences(variationViews);
        }

        /** Returns consolidated local aggregates across the selected variations. */
        public List<AggregateView> aggregates() {
            var variationViews = liveVariations();
            if (variationViews.isEmpty()) {
                return List.of();
            }
            if (variationViews.size() == 1) {
                return variationViews.getFirst().getAggregates();
            }
            return FeatureConsolidator.consolidateAggregates(variationViews);
        }

        /** Returns the names of direct parent types in declaration order. */
        public List<String> parents() {
            return liveView().getParents().stream()
                    .map(SchemaTypeView::getName)
                    .toList();
        }

        /** Returns the names of direct subtypes in schema order. */
        public List<String> subtypes() {
            return liveView().getSubtypes().stream()
                    .map(SchemaTypeView::getName)
                    .toList();
        }

        /** Returns effective attributes across the selected variations and inherited ancestors. */
        public List<AttributeView> effectiveAttributes() {
            var root = liveView();
            if (variations == type.getVariations()) {
                return root.getEffectiveAttributes();
            }
            return FeatureConsolidator.effectiveFeatures(root,
                    current -> current == root ? attributes() : current.getAttributes(), AttributeView::name);
        }

        /** Finds an effective attribute by exact name or unique case-insensitive fallback. */
        public Optional<AttributeView> findEffectiveAttribute(String name) {
            return FeatureConsolidator.findAttribute(effectiveAttributes(), name);
        }

        /** Returns effective keys across the selected variations and inherited ancestors. */
        public List<KeyView> effectiveKeys() {
            var root = liveView();
            if (variations == type.getVariations()) {
                return root.getEffectiveKeys();
            }
            return FeatureConsolidator.effectiveFeatures(root,
                    current -> current == root ? keys() : current.getKeys(), FeatureConsolidator.KeySignature::new);
        }

        /** Returns the variation ID of a single-variation selection. */
        public int variationId() {
            return singleSelectedVariation().getVariationId();
        }

        /** Returns the instance count of a single-variation selection. */
        public long count() {
            return singleSelectedVariation().getCount();
        }

        /** Returns the first timestamp of a single-variation selection. */
        public long firstTimestamp() {
            return singleSelectedVariation().getFirstTimestamp();
        }

        /** Returns the last timestamp of a single-variation selection. */
        public long lastTimestamp() {
            return singleSelectedVariation().getLastTimestamp();
        }

        /** Adds a required attribute of the given primitive type. */
        public S addAttribute(String name, String primitiveType) {
            return addAttribute(name, primitiveType, false);
        }

        /** Adds a required attribute of the given data type. */
        public S addAttribute(String name, DataTypeView type) {
            return addAttribute(name, type, false);
        }

        /** Adds an attribute of the given primitive type and optionality to every selected variation. */
        public S addAttribute(String name, String primitiveType, boolean optional) {
            requireName(primitiveType);
            return addAttribute(name, new DataTypeView.PrimitiveDataType(primitiveType), optional);
        }

        /** Adds a new attribute to every selected variation. Existing attributes are never overwritten. */
        public S addAttribute(String name, DataTypeView type, boolean optional) {
            Objects.requireNonNull(type, "type");
            requireAvailable(name);
            var additions = new ArrayList<Attribute>(variations.size());
            for (int i = 0; i < variations.size(); i++) {
                var attr = USchemaFactory.eINSTANCE.createAttribute();
                attr.setName(name);
                attr.setType(DataTypeConverter.toEcore(type));
                attr.setOptional(optional);
                additions.add(attr);
            }
            for (int i = 0; i < variations.size(); i++) {
                variations.get(i).getFeatures().add(additions.get(i));
            }
            return self();
        }

        /** Changes the primitive type without changing optionality, keys or references. */
        public S setAttributeType(String name, String primitiveType) {
            requireName(primitiveType);
            return setAttributeType(name, new DataTypeView.PrimitiveDataType(primitiveType));
        }

        /** Each existing declaration needs its own contained EMF type. Convert all before editing. */
        public S setAttributeType(String name, DataTypeView type) {
            Objects.requireNonNull(type, "type");
            var attributes = existing(name);
            var types = attributes.stream().map(_ -> DataTypeConverter.toEcore(type)).toList();
            for (int i = 0; i < attributes.size(); i++) {
                attributes.get(i).setType(types.get(i));
            }
            return self();
        }

        /** Changes optionality only where the attribute already exists in the selection. */
        public S setAttributeOptional(String name, boolean optional) {
            existing(name).forEach(attribute -> attribute.setOptional(optional));
            return self();
        }

        /** Renames existing declarations in place, preserving key and reference bindings. */
        public S renameAttribute(String name, String newName) {
            var attributes = existing(name);
            requireName(newName);
            if (!attributes.getFirst().getName().equals(newName)) {
                requireAvailable(newName);
                attributes.forEach(a -> a.setName(newName));
            }
            return self();
        }

        /** Rejects the entire operation if any matching attribute backs a key or reference. */
        public S removeAttribute(String name) {
            var attributes = existing(name);
            if (attributes.stream().anyMatch(a -> a.getKey() != null || !a.getReferences().isEmpty())) {
                throw new IllegalStateException("Attribute is used by a key or reference: " + name);
            }
            attributes.forEach(EcoreUtil::remove);
            return self();
        }

        private FeatureEdits featureEdits() {
            requireAttached();
            return new FeatureEdits(type, variations);
        }

        /** Adds a key to every selected variation. {@code name} may be {@code null} or blank for an unnamed key. */
        public S addKey(String name, String... attributes) {
            featureEdits().key(name, true, attributes);
            return self();
        }

        /** Updates an existing key's attributes where the key is declared in the selection. */
        public S setKey(String name, String... attributes) {
            featureEdits().key(name, false, attributes);
            return self();
        }

        /** Removes a key from every selected variation that declares it. */
        public S removeKey(String name) {
            featureEdits().removeKey(name);
            return self();
        }

        /** Adds a reference to every selected variation. */
        public S addReference(String name, String target, int lower, int upper) {
            featureEdits().reference(name, true, target, lower, upper);
            return self();
        }

        /** Updates the target and bounds of an existing reference in the selection. */
        public S setReference(String name, String target, int lower, int upper) {
            featureEdits().reference(name, false, target, lower, upper);
            return self();
        }

        /** Replaces the backing attributes of an existing reference (or clears them if none are given). */
        public S setReferenceAttributes(String name, String... attributes) {
            featureEdits().backingAttributes(name, attributes);
            return self();
        }

        /** Replaces the relationship types featuring an existing reference (or clears them if none are given). */
        public S setReferenceFeaturedBy(String name, String... relationshipTypes) {
            featureEdits().featuredBy(name, relationshipTypes);
            return self();
        }

        /** Sets the opposite reference name on the target entity for an existing reference. */
        public S setReferenceOpposite(String name, String oppositeName) {
            featureEdits().opposite(name, Objects.requireNonNull(oppositeName));
            return self();
        }

        /** Clears the opposite link on an existing reference. */
        public S clearReferenceOpposite(String name) {
            featureEdits().opposite(name, null);
            return self();
        }

        /** Removes an existing reference from the selected variations. */
        public S removeReference(String name) {
            featureEdits().removeReference(name);
            return self();
        }

        /** Adds an aggregate targeting all variations of {@code target} to every selected variation. */
        public S addAggregate(String name, String target, int lower, int upper) {
            featureEdits().aggregate(name, true, target, lower, upper);
            return self();
        }

        /** Adds an aggregate targeting explicit variation references to every selected variation. */
        public S addAggregate(String name, Cardinality bounds, boolean optional,
                VariationRef... targets) {
            featureEdits().aggregate(name, true, bounds, optional, targets);
            return self();
        }

        /** Updates an existing aggregate to target all variations of {@code target}. */
        public S setAggregate(String name, String target, int lower, int upper) {
            featureEdits().aggregate(name, false, target, lower, upper);
            return self();
        }

        /** Updates an existing aggregate to target explicit variation references. */
        public S setAggregate(String name, Cardinality bounds, boolean optional,
                VariationRef... targets) {
            featureEdits().aggregate(name, false, bounds, optional, targets);
            return self();
        }

        /** Removes an existing aggregate from the selected variations. */
        public S removeAggregate(String name) {
            featureEdits().removeAggregate(name);
            return self();
        }

        private void requireAvailable(String name) {
            requireAttached();
            requireName(name);
            if (variations.isEmpty()) {
                throw new IllegalStateException("The selected " + typeLabel() + " has no variations");
            }
            for (var variation : variations) {
                if (variation.getFeatures().stream().anyMatch(f -> name.equals(f.getName()))) {
                    throw new IllegalArgumentException("Feature already exists: " + name);
                }
            }
        }

        private List<Attribute> existing(String name) {
            requireAttached();
            return NameLookup.selectInVariations(
                    variations,
                    v -> v.getFeatures().stream()
                            .filter(Attribute.class::isInstance)
                            .map(Attribute.class::cast)
                            .toList(),
                    Attribute::getName,
                    name,
                    "attribute").stream()
                    .map(NameLookup.VariationMatch::match)
                    .toList();
        }
    }

    /** A live entity selection. Each edit validates the whole selection before applying changes. */
    public static final class EntityEditor extends SchemaTypeEditor<EntityType, EntityEditor> {
        private EntityEditor(EntityType entity, List<StructuralVariation> variations) {
            super(entity, variations);
        }

        @Override
        protected EntityEditor wrap(List<StructuralVariation> selection) {
            return new EntityEditor(type, selection);
        }

        @Override
        protected List<EntityType> parentCandidates(USchema schema) {
            return schema.getEntities();
        }

        @Override
        protected String typeLabel() {
            return "entity";
        }

        @Override
        protected String removedLabel() {
            return "Entity";
        }

        @Override
        protected EntityView liveView(SchemaView schemaView) {
            return schemaView.findEntity(type.getName()).orElseThrow();
        }

        private EntityView liveEntityView() {
            return liveView(new SchemaView(schema()));
        }

        /** Returns {@code true} if this entity is marked as root in the schema. */
        public boolean isRoot() {
            requireAttached();
            return type.isRoot();
        }

        /** Root status always belongs to the whole entity, even on a variation selection. */
        public EntityEditor setRoot(boolean root) {
            requireAttached();
            type.setRoot(root);
            return this;
        }

        /** Graph queries cover the whole entity. Use references() and aggregates() for selected declarations. */
        public List<RelationView> outgoingRelations() {
            return liveEntityView().getOutgoingRelations();
        }

        /** Returns all incoming relations targeting this entity. */
        public List<RelationView> incomingRelations() {
            return liveEntityView().getIncomingRelations();
        }

        /** Returns all outgoing and incoming relations involving this entity. */
        public List<RelationView> relations() {
            return liveEntityView().getRelations();
        }

        /** Returns all relations of the given kind involving this entity. */
        public List<RelationView> relations(RelationKind kind) {
            return liveEntityView().getRelations(kind);
        }

        /** Returns live selections for all entities directly related to this entity. */
        public List<EntityEditor> relatedEntities() {
            return liveEntityView().getRelatedEntities().stream()
                    .map(entity -> new EntityEditor(entity.unwrap(), entity.unwrap().getVariations()))
                    .toList();
        }
    }

    /** A live relationship type selection. Each edit validates the whole selection before applying changes. */
    public static final class RelationshipTypeEditor
            extends SchemaTypeEditor<RelationshipType, RelationshipTypeEditor> {
        private RelationshipTypeEditor(RelationshipType relType, List<StructuralVariation> variations) {
            super(relType, variations);
        }

        @Override
        protected RelationshipTypeEditor wrap(List<StructuralVariation> selection) {
            return new RelationshipTypeEditor(type, selection);
        }

        @Override
        protected List<RelationshipType> parentCandidates(USchema schema) {
            return schema.getRelationships();
        }

        @Override
        protected String typeLabel() {
            return "relationship type";
        }

        @Override
        protected String removedLabel() {
            return "Relationship type";
        }

        @Override
        protected RelationshipTypeView liveView(SchemaView schemaView) {
            return schemaView.findRelationshipType(type.getName()).orElseThrow();
        }

        /** Returns all references across the schema featured by this relationship type. */
        public List<ReferenceView> referencingFeatures() {
            return liveView(new SchemaView(schema())).getReferencingFeatures();
        }
    }
}

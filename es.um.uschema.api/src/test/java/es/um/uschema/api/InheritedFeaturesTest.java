package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class InheritedFeaturesTest {
    private final USchemaFactory factory = USchemaFactory.eINSTANCE;
    private final USchema model = factory.createUSchema();

    @Test
    void vipInheritsAttributesAndKeyWithoutChangingLocalQueries() {
        var schema = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
        var vip = schema.findEntity("ClienteVIP").orElseThrow();
        assertEquals(1, vip.getAttributes().size());
        assertTrue(vip.findAttribute("email").isEmpty());
        assertTrue(vip.getKeys().isEmpty());

        assertEquals(List.of("nivelFidelidad", "id", "nombre", "email"),
                vip.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertTrue(vip.findEffectiveAttribute("EMAIL").orElseThrow().optional());
        assertEquals(schema.findEntity("Cliente").orElseThrow().getKeys(), vip.getEffectiveKeys());
        assertThrows(UnsupportedOperationException.class, () -> vip.getEffectiveAttributes().clear());
        assertThrows(UnsupportedOperationException.class, () -> vip.getEffectiveKeys().clear());
    }

    @Test
    void diamondPrefersCloserDeclarationsThenParentOrder() {
        var base = entity("Base", "base", "near");
        var left = entity("Left", "shared");
        var right = entity("Right", "shared", "near");
        var child = entity("Child", "local");
        child.getParents().addAll(List.of(left, right));
        left.getParents().add(base);
        right.getParents().add(base);

        var view = USchemaLoader.from(model).findEntity("Child").orElseThrow();
        assertEquals(List.of("local", "shared", "near", "base"),
                view.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals("Left", view.findEffectiveAttribute("shared").orElseThrow().type().getDisplayName());
        assertEquals("Right", view.findEffectiveAttribute("near").orElseThrow().type().getDisplayName());
        assertEquals(List.of("local", "shared", "base"),
                view.getEffectiveKeys().stream().map(k -> k.attributeNames().getFirst()).toList());
        assertSame(view.getParents().getFirst().getKeys().getFirst(), view.getEffectiveKeys().get(1));
    }

    @Test
    void cyclesTerminateAndLocalDefinitionsWin() {
        var child = entity("Child", "id");
        var parent = entity("Parent", "id", "other");
        child.getParents().add(parent);
        parent.getParents().add(child);
        var view = USchemaLoader.from(model).findEntity("Child").orElseThrow();
        assertEquals(2, view.getEffectiveAttributes().size());
        assertSame(view.getAttributes().getFirst(), view.findEffectiveAttribute("id").orElseThrow());
        assertEquals(1, view.getEffectiveKeys().size());
        assertSame(view.getKeys().getFirst(), view.getEffectiveKeys().getFirst());
    }

    @Test
    void relationshipTypeSingleInheritanceOverridesAndInheritsKeys() {
        var parent = relationshipType("BaseRel", "weight", "since");
        var child = relationshipType("WeightedRel", "note", "weight");
        child.getParents().add(parent);

        var schema = USchemaLoader.from(model);
        var view = schema.findRelationshipType("WeightedRel").orElseThrow();
        var parentView = schema.findRelationshipType("BaseRel").orElseThrow();

        assertEquals(List.of("note", "weight"),
                view.getAttributes().stream().map(AttributeView::name).toList());
        assertTrue(view.findAttribute("since").isEmpty());

        assertEquals(List.of("note", "weight", "since"),
                view.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals("WeightedRel", view.findEffectiveAttribute("weight").orElseThrow().type().getDisplayName());
        assertEquals("BaseRel", view.findEffectiveAttribute("SINCE").orElseThrow().type().getDisplayName());
        assertEquals(List.of(view.getKeys().getFirst(), parentView.getKeys().getFirst()),
                view.getEffectiveKeys());
        assertThrows(UnsupportedOperationException.class, () -> view.getEffectiveAttributes().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.getEffectiveKeys().clear());
    }

    @Test
    void relationshipTypeDiamondPrefersCloserDeclarationsThenParentOrder() {
        var base = relationshipType("BaseRel", "base", "near");
        var left = relationshipType("LeftRel", "shared");
        var right = relationshipType("RightRel", "shared", "near");
        var child = relationshipType("ChildRel", "local");
        child.getParents().addAll(List.of(left, right));
        left.getParents().add(base);
        right.getParents().add(base);

        var view = USchemaLoader.from(model).findRelationshipType("ChildRel").orElseThrow();
        assertEquals(List.of("local", "shared", "near", "base"),
                view.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals("LeftRel", view.findEffectiveAttribute("shared").orElseThrow().type().getDisplayName());
        assertEquals("RightRel", view.findEffectiveAttribute("near").orElseThrow().type().getDisplayName());
        assertEquals(List.of("local", "shared", "base"),
                view.getEffectiveKeys().stream().map(k -> k.attributeNames().getFirst()).toList());
        assertSame(view.getParents().getFirst().getKeys().getFirst(), view.getEffectiveKeys().get(1));
    }

    @Test
    void relationshipTypeCyclesTerminateAndLocalDefinitionsWin() {
        var child = relationshipType("ChildRel", "id");
        var parent = relationshipType("ParentRel", "id", "other");
        child.getParents().add(parent);
        parent.getParents().add(child);

        var view = USchemaLoader.from(model).findRelationshipType("ChildRel").orElseThrow();
        assertEquals(2, view.getEffectiveAttributes().size());
        assertSame(view.getAttributes().getFirst(), view.findEffectiveAttribute("id").orElseThrow());
        assertEquals(1, view.getEffectiveKeys().size());
        assertSame(view.getKeys().getFirst(), view.getEffectiveKeys().getFirst());
    }

    @Test
    void schemaTypeViewExposesEffectiveFeaturesPolymorphically() {
        var parentEntity = entity("ParentEntity", "id", "label");
        var childEntity = entity("ChildEntity", "code");
        childEntity.getParents().add(parentEntity);

        var parentRel = relationshipType("ParentRel", "since", "weight");
        var childRel = relationshipType("ChildRel", "role");
        childRel.getParents().add(parentRel);

        var schema = USchemaLoader.from(model);
        List<SchemaTypeView> types = List.of(
                schema.findEntity("ChildEntity").orElseThrow(),
                schema.findRelationshipType("ChildRel").orElseThrow());

        assertEquals(List.of("code", "id", "label"),
                types.get(0).getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals("ParentEntity",
                types.get(0).findEffectiveAttribute("LABEL").orElseThrow().type().getDisplayName());
        assertEquals(List.of("code", "id"),
                types.get(0).getEffectiveKeys().stream().map(k -> k.attributeNames().getFirst()).toList());

        assertEquals(List.of("role", "since", "weight"),
                types.get(1).getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals("ParentRel",
                types.get(1).findEffectiveAttribute("WEIGHT").orElseThrow().type().getDisplayName());
        assertEquals(List.of("role", "since"),
                types.get(1).getEffectiveKeys().stream().map(k -> k.attributeNames().getFirst()).toList());
    }

    private EntityType entity(String name, String... attributes) {
        var entity = factory.createEntityType();
        model.getEntities().add(entity);
        return populateSchemaType(entity, name, attributes);
    }

    private RelationshipType relationshipType(String name, String... attributes) {
        var relType = factory.createRelationshipType();
        model.getRelationships().add(relType);
        return populateSchemaType(relType, name, attributes);
    }

    private <T extends SchemaType> T populateSchemaType(T schemaType, String name, String... attributes) {
        schemaType.setName(name);
        var variation = factory.createStructuralVariation();
        schemaType.getVariations().add(variation);
        var key = factory.createKey();
        for (String attrName : attributes) {
            var attr = factory.createAttribute();
            attr.setName(attrName);
            var type = factory.createPrimitiveType();
            type.setName(name);
            attr.setType(type);
            variation.getFeatures().add(attr);
            if (key.getAttributes().isEmpty()) {
                key.getAttributes().add(attr);
            }
        }
        variation.getFeatures().add(key);
        return schemaType;
    }
}

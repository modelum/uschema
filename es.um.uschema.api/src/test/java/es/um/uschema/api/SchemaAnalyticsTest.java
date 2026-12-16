package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.Attribute;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaAnalyticsTest {

    private final USchemaFactory factory = USchemaFactory.eINSTANCE;

    @Test
    void embeddedEntitiesComplementRootEntitiesInDeclarationOrder() {
        var universidad = USchemaLoader.load(Path.of("examples/schemas/universidad.xmi"));
        assertEquals(
                List.of("Contacto", "Modulo"),
                universidad.getEmbeddedEntities().stream().map(EntityView::getName).toList());

        var tienda = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
        assertEquals(
                List.of("Direccion"),
                tienda.getEmbeddedEntities().stream().map(EntityView::getName).toList());

        USchema allRoot = factory.createUSchema();
        allRoot.setName("AllRoot");
        allRoot.getEntities().add(createEntity("User", true));
        assertTrue(USchemaLoader.from(allRoot).getEmbeddedEntities().isEmpty());
    }

    @Test
    void requiredAndOptionalAttributesForEntityAndRelationshipType() {
        USchema model = factory.createUSchema();
        model.setName("Attrs");

        EntityType order = createEntity("Order", true);
        StructuralVariation v1 = addVariation(order, 1, 10, 0, 0);
        v1.getFeatures().add(createAttr("id", false));
        v1.getFeatures().add(createAttr("note", true));
        v1.getFeatures().add(createAttr("coupon", false));

        StructuralVariation v2 = addVariation(order, 2, 5, 0, 0);
        v2.getFeatures().add(createAttr("id", false));
        // "coupon" absent in v2 -> consolidated attribute becomes optional

        RelationshipType rel = createRelType("PlacedBy");
        StructuralVariation rv1 = addVariation(rel, 1, 20, 0, 0);
        rv1.getFeatures().add(createAttr("since", false));
        rv1.getFeatures().add(createAttr("channel", true));

        model.getEntities().add(order);
        model.getRelationships().add(rel);

        SchemaView schema = USchemaLoader.from(model);
        EntityView orderView = schema.findEntity("Order").orElseThrow();
        assertEquals(List.of("id"), orderView.getRequiredAttributes().stream().map(AttributeView::name).toList());
        assertEquals(
                List.of("note", "coupon"),
                orderView.getOptionalAttributes().stream().map(AttributeView::name).toList());

        RelationshipTypeView relView = schema.findRelationshipType("PlacedBy").orElseThrow();
        assertEquals(List.of("since"), relView.getRequiredAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("channel"), relView.getOptionalAttributes().stream().map(AttributeView::name).toList());

        assertThrows(UnsupportedOperationException.class, () -> orderView.getRequiredAttributes().clear());
        assertThrows(UnsupportedOperationException.class, () -> orderView.getOptionalAttributes().clear());
    }

    @Test
    void findDominantVariationPicksHighestCountAndBreaksTiesByDeclarationOrder() {
        USchema model = factory.createUSchema();
        model.setName("Variations");

        EntityType empty = createEntity("Empty", true);
        EntityType single = createEntity("Single", true);
        addVariation(single, 1, 42, 0, 0);

        EntityType tied = createEntity("Tied", true);
        addVariation(tied, 10, 500, 0, 0);
        addVariation(tied, 20, 500, 0, 0);
        addVariation(tied, 30, 100, 0, 0);

        RelationshipType rel = createRelType("Links");
        addVariation(rel, 1, 5, 0, 0);
        addVariation(rel, 2, 99, 0, 0);

        model.getEntities().addAll(List.of(empty, single, tied));
        model.getRelationships().add(rel);

        SchemaView schema = USchemaLoader.from(model);
        assertTrue(schema.findEntity("Empty").orElseThrow().findDominantVariation().isEmpty());
        assertEquals(1, schema.findEntity("Single").orElseThrow().findDominantVariation().orElseThrow().getVariationId());
        assertEquals(10, schema.findEntity("Tied").orElseThrow().findDominantVariation().orElseThrow().getVariationId());
        assertEquals(2, schema.findRelationshipType("Links").orElseThrow().findDominantVariation().orElseThrow().getVariationId());

        var tienda = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
        assertEquals(1, tienda.findEntity("Pedido").orElseThrow().findDominantVariation().orElseThrow().getVariationId());
    }

    @Test
    void ancestorsDescendantsAndIsSubtypeOfHandleSingleAndDiamondInheritance() {
        USchema model = factory.createUSchema();
        model.setName("Hierarchy");

        EntityType base = createEntity("Base", true);
        EntityType left = createEntity("Left", true);
        EntityType right = createEntity("Right", true);
        EntityType child = createEntity("Child", true);
        EntityType unrelated = createEntity("Unrelated", true);

        left.getParents().add(base);
        right.getParents().add(base);
        child.getParents().addAll(List.of(left, right));

        RelationshipType baseRel = createRelType("BaseRel");
        RelationshipType subRel = createRelType("SubRel");
        subRel.getParents().add(baseRel);

        model.getEntities().addAll(List.of(base, left, right, child, unrelated));
        model.getRelationships().addAll(List.of(baseRel, subRel));

        SchemaView schema = USchemaLoader.from(model);
        EntityView baseV = schema.findEntity("Base").orElseThrow();
        EntityView leftV = schema.findEntity("Left").orElseThrow();
        EntityView rightV = schema.findEntity("Right").orElseThrow();
        EntityView childV = schema.findEntity("Child").orElseThrow();
        EntityView unrelatedV = schema.findEntity("Unrelated").orElseThrow();

        assertEquals(List.of(leftV, rightV, baseV), childV.getAncestors());
        assertEquals(List.of(leftV, rightV, childV), baseV.getDescendants());
        assertTrue(childV.isSubtypeOf(leftV));
        assertTrue(childV.isSubtypeOf(baseV));
        assertFalse(childV.isSubtypeOf(childV));
        assertFalse(childV.isSubtypeOf(unrelatedV));
        assertFalse(childV.isSubtypeOf(null));
        assertFalse(baseV.isSubtypeOf(childV));

        RelationshipTypeView baseRelV = schema.findRelationshipType("BaseRel").orElseThrow();
        RelationshipTypeView subRelV = schema.findRelationshipType("SubRel").orElseThrow();
        assertEquals(List.of(baseRelV), subRelV.getAncestors());
        assertEquals(List.of(subRelV), baseRelV.getDescendants());
        assertTrue(subRelV.isSubtypeOf(baseRelV));
        assertFalse(subRelV.isSubtypeOf(subRelV));
        assertFalse(subRelV.isSubtypeOf(baseV));

        assertThrows(UnsupportedOperationException.class, () -> childV.getAncestors().clear());
        assertThrows(UnsupportedOperationException.class, () -> baseV.getDescendants().clear());
    }

    @Test
    void cyclicInheritanceTerminatesAndExcludesSelf() {
        USchema model = factory.createUSchema();
        model.setName("Cyclic");

        EntityType a = createEntity("A", true);
        EntityType b = createEntity("B", true);
        EntityType c = createEntity("C", true);
        a.getParents().add(b);
        b.getParents().add(c);
        c.getParents().add(a);

        EntityType selfLoop = createEntity("SelfLoop", true);
        selfLoop.getParents().add(selfLoop);

        model.getEntities().addAll(List.of(a, b, c, selfLoop));

        SchemaView schema = USchemaLoader.from(model);
        EntityView av = schema.findEntity("A").orElseThrow();
        EntityView bv = schema.findEntity("B").orElseThrow();
        EntityView cv = schema.findEntity("C").orElseThrow();
        EntityView selfV = schema.findEntity("SelfLoop").orElseThrow();

        assertEquals(List.of(bv, cv), av.getAncestors());
        assertEquals(List.of(cv, bv), av.getDescendants());
        assertTrue(av.isSubtypeOf(bv));
        assertTrue(av.isSubtypeOf(cv));
        assertFalse(av.isSubtypeOf(av));

        assertTrue(selfV.getAncestors().isEmpty());
        assertTrue(selfV.getDescendants().isEmpty());
        assertFalse(selfV.isSubtypeOf(selfV));
        assertSame(selfV, selfV.getParents().getFirst());
    }

    @Test
    void globalTimestampRangeIgnoresNonPositiveAndAggregatesEntitiesAndRelationships() {
        USchema unsetModel = factory.createUSchema();
        unsetModel.setName("Unset");
        EntityType unsetEntity = createEntity("Item", true);
        addVariation(unsetEntity, 1, 10, 0, 0);
        unsetModel.getEntities().add(unsetEntity);

        SchemaView unsetSchema = USchemaLoader.from(unsetModel);
        assertEquals(OptionalLong.empty(), unsetSchema.getFirstTimestamp());
        assertEquals(OptionalLong.empty(), unsetSchema.getLastTimestamp());

        USchema model = factory.createUSchema();
        model.setName("Timed");
        EntityType e1 = createEntity("E1", true);
        addVariation(e1, 1, 10, 0, 5000);
        addVariation(e1, 2, 10, 2000, 4000);

        RelationshipType r1 = createRelType("R1");
        addVariation(r1, 1, 5, 1000, 9000);

        model.getEntities().add(e1);
        model.getRelationships().add(r1);

        SchemaView schema = USchemaLoader.from(model);
        assertEquals(OptionalLong.of(1000L), schema.getFirstTimestamp());
        assertEquals(OptionalLong.of(9000L), schema.getLastTimestamp());

        var tienda = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));
        assertEquals(OptionalLong.of(1700000000L), tienda.getFirstTimestamp());
        assertEquals(OptionalLong.of(1730000000L), tienda.getLastTimestamp());
    }

    private EntityType createEntity(String name, boolean root) {
        EntityType entity = factory.createEntityType();
        entity.setName(name);
        entity.setRoot(root);
        return entity;
    }

    private RelationshipType createRelType(String name) {
        RelationshipType rel = factory.createRelationshipType();
        rel.setName(name);
        return rel;
    }

    private StructuralVariation addVariation(
            es.um.uschema.USchema.SchemaType owner,
            int id,
            long count,
            long firstTs,
            long lastTs) {
        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        variation.setCount(count);
        variation.setFirstTimestamp(firstTs);
        variation.setLastTimestamp(lastTs);
        owner.getVariations().add(variation);
        return variation;
    }

    private Attribute createAttr(String name, boolean optional) {
        Attribute attr = factory.createAttribute();
        attr.setName(name);
        attr.setOptional(optional);
        var type = factory.createPrimitiveType();
        type.setName("String");
        attr.setType(type);
        return attr;
    }
}

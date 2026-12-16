package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class FindVariationTest {

    private final USchemaFactory factory = USchemaFactory.eINSTANCE;

    @Test
    void uniqueVariationIdsOnEntityAndRelationship() {
        USchema model = factory.createUSchema();
        EntityType entity = entity(model, "User");
        StructuralVariation eVar1 = variation(entity, 1);
        StructuralVariation eVar2 = variation(entity, 2);

        RelationshipType rel = relationship(model, "Follows");
        StructuralVariation rVar1 = variation(rel, 10);
        StructuralVariation rVar2 = variation(rel, 20);

        SchemaView schema = USchemaLoader.from(model);
        EntityView entityView = schema.findEntity("User").orElseThrow();
        RelationshipTypeView relView = schema.findRelationshipType("Follows").orElseThrow();

        assertUniqueMatch(entityView, 1, eVar1);
        assertUniqueMatch(entityView, 2, eVar2);
        assertUniqueMatch(relView, 10, rVar1);
        assertUniqueMatch(relView, 20, rVar2);
    }

    @Test
    void repeatedVariationIdsReturnFirstAndAllInDeclarationOrder() {
        USchema model = factory.createUSchema();
        EntityType entity = entity(model, "Order");
        StructuralVariation eFirst = variation(entity, 5);
        variation(entity, 1);
        StructuralVariation eSecond = variation(entity, 5);
        StructuralVariation eThird = variation(entity, 5);

        RelationshipType rel = relationship(model, "Contains");
        StructuralVariation rFirst = variation(rel, 7);
        StructuralVariation rSecond = variation(rel, 7);
        variation(rel, 2);

        SchemaView schema = USchemaLoader.from(model);
        EntityView entityView = schema.findEntity("Order").orElseThrow();
        RelationshipTypeView relView = schema.findRelationshipType("Contains").orElseThrow();

        assertRepeatedMatches(entityView, 5, List.of(eFirst, eSecond, eThird));
        assertRepeatedMatches(relView, 7, List.of(rFirst, rSecond));
    }

    @Test
    void omittedVariationIdsDefaultToZero() {
        USchema model = factory.createUSchema();
        EntityType entity = entity(model, "Event");
        StructuralVariation eOmitted1 = omittedVariation(entity);
        StructuralVariation eOmitted2 = omittedVariation(entity);

        RelationshipType rel = relationship(model, "TriggeredBy");
        StructuralVariation rOmitted1 = omittedVariation(rel);
        StructuralVariation rOmitted2 = omittedVariation(rel);

        SchemaView schema = USchemaLoader.from(model);
        EntityView entityView = schema.findEntity("Event").orElseThrow();
        RelationshipTypeView relView = schema.findRelationshipType("TriggeredBy").orElseThrow();

        assertRepeatedMatches(entityView, 0, List.of(eOmitted1, eOmitted2));
        assertRepeatedMatches(relView, 0, List.of(rOmitted1, rOmitted2));
    }

    @Test
    void missingVariationIdReturnsEmpty() {
        USchema model = factory.createUSchema();
        EntityType entity = entity(model, "Product");
        variation(entity, 1);

        RelationshipType rel = relationship(model, "Tagged");
        variation(rel, 1);

        SchemaView schema = USchemaLoader.from(model);
        EntityView entityView = schema.findEntity("Product").orElseThrow();
        RelationshipTypeView relView = schema.findRelationshipType("Tagged").orElseThrow();

        assertNoMatch(entityView, 99);
        assertNoMatch(relView, 99);
    }

    private void assertUniqueMatch(SchemaTypeView view, int variationId, StructuralVariation expected) {
        Optional<VariationView> single = view.findVariation(variationId);
        assertTrue(single.isPresent());
        assertSame(expected, single.get().unwrap());

        List<VariationView> all = view.findVariations(variationId);
        assertEquals(1, all.size());
        assertSame(expected, all.getFirst().unwrap());
    }

    private void assertRepeatedMatches(
            SchemaTypeView view, int variationId, List<StructuralVariation> expectedInOrder) {
        Optional<VariationView> first = view.findVariation(variationId);
        assertTrue(first.isPresent());
        assertSame(expectedInOrder.getFirst(), first.get().unwrap());

        List<VariationView> all = view.findVariations(variationId);
        assertTrue(all.size() > 1, "Expected ambiguity detection (size > 1)");
        assertEquals(expectedInOrder.size(), all.size());
        for (int i = 0; i < expectedInOrder.size(); i++) {
            assertSame(expectedInOrder.get(i), all.get(i).unwrap());
        }
        assertThrows(UnsupportedOperationException.class, () -> all.add(first.get()));
    }

    private void assertNoMatch(SchemaTypeView view, int variationId) {
        assertEquals(Optional.empty(), view.findVariation(variationId));
        assertEquals(List.of(), view.findVariations(variationId));
    }

    private EntityType entity(USchema model, String name) {
        EntityType entity = factory.createEntityType();
        entity.setName(name);
        model.getEntities().add(entity);
        return entity;
    }

    private RelationshipType relationship(USchema model, String name) {
        RelationshipType rel = factory.createRelationshipType();
        rel.setName(name);
        model.getRelationships().add(rel);
        return rel;
    }

    private StructuralVariation variation(SchemaType owner, int id) {
        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        owner.getVariations().add(variation);
        return variation;
    }

    private StructuralVariation omittedVariation(SchemaType owner) {
        StructuralVariation variation = factory.createStructuralVariation();
        owner.getVariations().add(variation);
        return variation;
    }
}

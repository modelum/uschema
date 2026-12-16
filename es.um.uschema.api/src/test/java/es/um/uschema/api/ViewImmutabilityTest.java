package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.Attribute;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.PrimitiveType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class ViewImmutabilityTest {

    @Test
    void viewsRemainImmutableSnapshotWhenUnderlyingEmfModelIsMutated() {
        USchemaFactory factory = USchemaFactory.eINSTANCE;

        USchema schema = factory.createUSchema();
        schema.setName("OriginalSchema");

        EntityType entity = factory.createEntityType();
        entity.setName("User");
        entity.setRoot(true);

        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(1);
        variation.setCount(42L);
        variation.setFirstTimestamp(1000L);
        variation.setLastTimestamp(2000L);

        Attribute idAttr = factory.createAttribute();
        idAttr.setName("id");
        PrimitiveType stringType = factory.createPrimitiveType();
        stringType.setName("String");
        idAttr.setType(stringType);
        variation.getFeatures().add(idAttr);

        entity.getVariations().add(variation);
        schema.getEntities().add(entity);

        SchemaView schemaView = USchemaLoader.from(schema);
        EntityView entityView = schemaView.findEntity("User").orElseThrow();
        VariationView variationView = entityView.findVariation(1).orElseThrow();

        // Mutate the underlying EMF model after creating the views
        schema.setName("MutatedSchema");
        entity.setName("RenamedUser");
        entity.setRoot(false);

        variation.setVariationId(99);
        variation.setCount(999L);
        variation.setFirstTimestamp(5000L);
        variation.setLastTimestamp(9000L);

        // Remove original attribute and add a new attribute
        variation.getFeatures().clear();
        Attribute extraAttr = factory.createAttribute();
        extraAttr.setName("extra");
        PrimitiveType intType = factory.createPrimitiveType();
        intType.setName("Integer");
        extraAttr.setType(intType);
        variation.getFeatures().add(extraAttr);

        // Add a second variation and a second entity
        StructuralVariation secondVariation = factory.createStructuralVariation();
        secondVariation.setVariationId(2);
        entity.getVariations().add(secondVariation);

        EntityType otherEntity = factory.createEntityType();
        otherEntity.setName("Order");
        schema.getEntities().add(otherEntity);

        // SchemaView snapshot remains unchanged
        assertEquals("OriginalSchema", schemaView.getName());
        assertEquals(1, schemaView.getEntities().size());
        assertTrue(schemaView.findEntity("User").isPresent());
        assertFalse(schemaView.findEntity("RenamedUser").isPresent());
        assertFalse(schemaView.findEntity("Order").isPresent());

        // EntityView snapshot remains unchanged and coherent
        assertEquals("User", entityView.getName());
        assertTrue(entityView.isRoot());
        assertEquals(1, entityView.getVariationCount());
        assertTrue(entityView.findVariation(1).isPresent());
        assertFalse(entityView.findVariation(99).isPresent());
        assertFalse(entityView.findVariation(2).isPresent());
        assertEquals(1, entityView.getAttributes().size());
        assertTrue(entityView.findAttribute("id").isPresent());
        assertFalse(entityView.findAttribute("extra").isPresent());

        // VariationView snapshot remains unchanged and coherent
        assertEquals(1, variationView.getVariationId());
        assertEquals(42L, variationView.getCount());
        assertEquals(1000L, variationView.getFirstTimestamp());
        assertEquals(2000L, variationView.getLastTimestamp());
        assertEquals("User", variationView.getContainerName());
        assertEquals(1, variationView.getAttributes().size());
        assertTrue(variationView.findAttribute("id").isPresent());
        assertFalse(variationView.findAttribute("extra").isPresent());

        // unwrap() still exposes the underlying mutable EMF objects
        assertSame(schema, schemaView.unwrap());
        assertSame(entity, entityView.unwrap());
        assertSame(variation, variationView.unwrap());
        assertEquals("RenamedUser", entityView.unwrap().getName());
        assertFalse(entityView.unwrap().isRoot());
        assertEquals(99, variationView.unwrap().getVariationId());
        assertEquals(999L, variationView.unwrap().getCount());
    }
}

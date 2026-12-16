package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaViewDuplicateNamesTest {

    @Test
    void rejectsExactDuplicateEntityNames() {
        USchema schema = schema("Shop");
        schema.getEntities().add(entity("Cliente"));
        schema.getEntities().add(entity("Cliente"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> USchemaLoader.from(schema));

        assertTrue(ex.getMessage().contains("Cliente"));
    }

    @Test
    void rejectsCaseInsensitiveDuplicateEntityNames() {
        USchema schema = schema("Shop");
        schema.getEntities().add(entity("Cliente"));
        schema.getEntities().add(entity("cliente"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> USchemaLoader.from(schema));

        assertTrue(ex.getMessage().contains("Cliente"));
        assertTrue(ex.getMessage().contains("cliente"));
    }

    @Test
    void rejectsExactDuplicateRelationshipTypeNames() {
        USchema schema = schema("Shop");
        schema.getRelationships().add(relationshipType("Orders"));
        schema.getRelationships().add(relationshipType("Orders"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> USchemaLoader.from(schema));

        assertTrue(ex.getMessage().contains("Orders"));
    }

    @Test
    void rejectsCaseInsensitiveDuplicateRelationshipTypeNames() {
        USchema schema = schema("Shop");
        schema.getRelationships().add(relationshipType("Orders"));
        schema.getRelationships().add(relationshipType("orders"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> USchemaLoader.from(schema));

        assertTrue(ex.getMessage().contains("Orders"));
        assertTrue(ex.getMessage().contains("orders"));
    }

    @Test
    void rejectsBlankEntityAndRelationshipTypeNames() {
        USchema blankEntitySchema = schema("Shop");
        blankEntitySchema.getEntities().add(entity("   "));
        assertThrows(IllegalArgumentException.class, () -> USchemaLoader.from(blankEntitySchema));

        USchema blankRelSchema = schema("Shop");
        blankRelSchema.getRelationships().add(relationshipType(""));
        assertThrows(IllegalArgumentException.class, () -> USchemaLoader.from(blankRelSchema));
    }

    @Test
    void loadsDistinctEntitiesAndRelationshipTypesNormally() {
        USchema schema = schema("Shop");
        schema.getEntities().add(entity("Cliente"));
        schema.getEntities().add(entity("Producto"));
        schema.getRelationships().add(relationshipType("Orders"));
        schema.getRelationships().add(relationshipType("Contains"));

        SchemaView view = USchemaLoader.from(schema);

        assertEquals(2, view.getEntities().size());
        assertEquals(2, view.getRelationshipTypes().size());
        assertTrue(view.findEntity("cliente").isPresent());
        assertTrue(view.findEntity("PRODUCTO").isPresent());
        assertTrue(view.findRelationshipType("orders").isPresent());
        assertTrue(view.findRelationshipType("CONTAINS").isPresent());
    }

    private static USchema schema(String name) {
        USchema schema = USchemaFactory.eINSTANCE.createUSchema();
        schema.setName(name);
        return schema;
    }

    private static EntityType entity(String name) {
        EntityType entity = USchemaFactory.eINSTANCE.createEntityType();
        entity.setName(name);
        return entity;
    }

    private static RelationshipType relationshipType(String name) {
        RelationshipType relType = USchemaFactory.eINSTANCE.createRelationshipType();
        relType.setName(name);
        return relType;
    }
}

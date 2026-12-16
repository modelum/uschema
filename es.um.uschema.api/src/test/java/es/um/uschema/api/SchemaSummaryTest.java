package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.Attribute;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.PrimitiveType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaSummaryTest {

    @Test
    void summaryCountsIncludeEntityAndRelationshipTypeFeatures() {
        USchemaFactory factory = USchemaFactory.eINSTANCE;
        USchema schema = factory.createUSchema();
        schema.setName("Social");

        EntityType person = factory.createEntityType();
        person.setName("Person");
        person.setRoot(true);
        StructuralVariation personVar = factory.createStructuralVariation();
        personVar.setVariationId(1);
        personVar.getFeatures().add(attribute(factory, "name", "String"));
        person.getVariations().add(personVar);

        EntityType tag = factory.createEntityType();
        tag.setName("Tag");
        tag.setRoot(false);
        StructuralVariation tagVar = factory.createStructuralVariation();
        tagVar.setVariationId(1);
        tagVar.getFeatures().add(attribute(factory, "label", "String"));
        tag.getVariations().add(tagVar);

        EntityType note = factory.createEntityType();
        note.setName("Note");
        note.setRoot(true);
        StructuralVariation noteVar = factory.createStructuralVariation();
        noteVar.setVariationId(1);
        note.getVariations().add(noteVar);

        Reference personRef = factory.createReference();
        personRef.setName("tagged");
        personRef.setRefsTo(tag);
        personVar.getFeatures().add(personRef);

        Aggregate personAggr = factory.createAggregate();
        personAggr.setName("notes");
        personAggr.getAggregates().add(noteVar);
        personVar.getFeatures().add(personAggr);

        RelationshipType endorsed = factory.createRelationshipType();
        endorsed.setName("Endorsed");
        StructuralVariation endorsedVar = factory.createStructuralVariation();
        endorsedVar.setVariationId(1);
        endorsedVar.getFeatures().add(attribute(factory, "weight", "Integer"));

        Reference endorsedRef = factory.createReference();
        endorsedRef.setName("target");
        endorsedRef.setRefsTo(person);
        endorsedVar.getFeatures().add(endorsedRef);

        Aggregate endorsedAggr = factory.createAggregate();
        endorsedAggr.setName("evidence");
        endorsedAggr.getAggregates().add(noteVar);
        endorsedVar.getFeatures().add(endorsedAggr);

        endorsed.getVariations().add(endorsedVar);

        schema.getEntities().add(person);
        schema.getEntities().add(tag);
        schema.getEntities().add(note);
        schema.getRelationships().add(endorsed);

        SchemaView view = USchemaLoader.from(schema);
        SchemaSummary summary = view.getSummary();

        assertEquals(3, summary.entityCount());
        assertEquals(2, summary.rootEntityCount());
        assertEquals(1, summary.relationshipTypeCount());
        assertEquals(4, summary.totalVariations());
        assertEquals(3, summary.totalAttributes());
        assertEquals(2, summary.totalReferences());
        assertEquals(2, summary.totalAggregates());
    }

    private static Attribute attribute(USchemaFactory factory, String name, String primitiveTypeName) {
        Attribute attr = factory.createAttribute();
        attr.setName(name);
        PrimitiveType type = factory.createPrimitiveType();
        type.setName(primitiveTypeName);
        attr.setType(type);
        return attr;
    }
}

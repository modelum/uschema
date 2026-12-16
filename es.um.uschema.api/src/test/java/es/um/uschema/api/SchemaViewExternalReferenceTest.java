package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaViewExternalReferenceTest {

    private final USchemaFactory factory = USchemaFactory.eINSTANCE;

    @Test
    void externalReferenceDoesNotLinkToHomonymousLocalEntity() {
        USchema schema1 = schema("Schema1");
        EntityType a = entity(schema1, "A");
        entity(schema1, "B");

        USchema schema2 = schema("Schema2");
        EntityType externalB = entity(schema2, "B");

        addReference(a, 1, "toExternalB", externalB);

        SchemaView view1 = USchemaLoader.from(schema1);
        SchemaView view2 = USchemaLoader.from(schema2);

        EntityView aView = view1.findEntity("A").orElseThrow();
        EntityView localBView = view1.findEntity("B").orElseThrow();
        EntityView externalBView = view2.findEntity("B").orElseThrow();

        assertEquals(1, aView.getOutgoingRelations().size());
        assertEquals("B", aView.getOutgoingRelations().getFirst().targetEntity());
        assertTrue(localBView.getIncomingRelations().isEmpty());
        assertTrue(aView.getRelatedEntities().isEmpty());
        assertTrue(localBView.getRelatedEntities().isEmpty());
        assertTrue(externalBView.getIncomingRelations().isEmpty());
        assertTrue(externalBView.getRelatedEntities().isEmpty());
    }

    @Test
    void externalAggregateDoesNotLinkToHomonymousLocalEntity() {
        USchema schema1 = schema("Schema1");
        EntityType a = entity(schema1, "A");
        entity(schema1, "B");

        USchema schema2 = schema("Schema2");
        EntityType externalB = entity(schema2, "B");
        StructuralVariation externalBVar = variation(externalB, 1);

        addAggregate(a, 1, "aggrExternalB", externalBVar);

        SchemaView view1 = USchemaLoader.from(schema1);
        EntityView aView = view1.findEntity("A").orElseThrow();
        EntityView localBView = view1.findEntity("B").orElseThrow();

        assertEquals(1, aView.getOutgoingRelations().size());
        assertEquals("B", aView.getOutgoingRelations().getFirst().targetEntity());
        assertTrue(localBView.getIncomingRelations().isEmpty());
        assertTrue(aView.getRelatedEntities().isEmpty());
        assertTrue(localBView.getRelatedEntities().isEmpty());
    }

    @Test
    void localReferenceLinksWhileExternalHomonymousReferenceIsIgnored() {
        USchema schema1 = schema("Schema1");
        EntityType a = entity(schema1, "A");
        EntityType localB = entity(schema1, "B");

        USchema schema2 = schema("Schema2");
        EntityType externalB = entity(schema2, "B");

        addReference(a, 1, "extRef", externalB);
        addReference(a, 2, "localRef", localB);

        SchemaView view1 = USchemaLoader.from(schema1);
        EntityView aView = view1.findEntity("A").orElseThrow();
        EntityView localBView = view1.findEntity("B").orElseThrow();

        assertEquals(2, aView.getOutgoingRelations().size());
        assertEquals(1, localBView.getIncomingRelations().size());
        assertEquals("localRef", localBView.getIncomingRelations().getFirst().name());
        assertEquals(List.of(localBView), aView.getRelatedEntities());
        assertEquals(List.of(aView), localBView.getRelatedEntities());
    }

    @Test
    void localReferenceAndAggregateLinkToLocalEntity() {
        USchema schema1 = schema("Schema1");
        EntityType a = entity(schema1, "A");
        EntityType localB = entity(schema1, "B");
        StructuralVariation localBVar = variation(localB, 1);

        USchema schema2 = schema("Schema2");
        entity(schema2, "B");

        addReference(a, 1, "localRef", localB);
        addAggregate(a, 2, "localAggr", localBVar);

        SchemaView view1 = USchemaLoader.from(schema1);
        EntityView aView = view1.findEntity("A").orElseThrow();
        EntityView localBView = view1.findEntity("B").orElseThrow();

        assertEquals(2, aView.getOutgoingRelations().size());
        assertEquals(2, localBView.getIncomingRelations().size());
        assertEquals(List.of(localBView), aView.getRelatedEntities());
        assertEquals(List.of(aView), localBView.getRelatedEntities());
    }

    private USchema schema(String name) {
        USchema schema = factory.createUSchema();
        schema.setName(name);
        return schema;
    }

    private EntityType entity(USchema schema, String name) {
        EntityType entity = factory.createEntityType();
        entity.setName(name);
        schema.getEntities().add(entity);
        return entity;
    }

    private StructuralVariation variation(EntityType owner, int id) {
        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        owner.getVariations().add(variation);
        return variation;
    }

    private void addReference(EntityType owner, int variationId, String name, EntityType target) {
        StructuralVariation var = variation(owner, variationId);
        Reference ref = factory.createReference();
        ref.setName(name);
        ref.setRefsTo(target);
        var.getFeatures().add(ref);
    }

    private void addAggregate(EntityType owner, int variationId, String name, StructuralVariation targetVar) {
        StructuralVariation var = variation(owner, variationId);
        Aggregate aggr = factory.createAggregate();
        aggr.setName(name);
        aggr.getAggregates().add(targetVar);
        var.getFeatures().add(aggr);
    }
}

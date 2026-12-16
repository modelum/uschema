package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class AggregateVariationIdentityTest {

    private final USchemaFactory factory = USchemaFactory.eINSTANCE;

    @Test
    void preservesDistinctTargetVariationsWithSameIdAcrossSourceVariations() {
        USchema model = factory.createUSchema();
        EntityType source = entity(model, "Order");
        EntityType target = entity(model, "Item");

        StructuralVariation targetVarA = variation(target, 0);
        StructuralVariation targetVarB = variation(target, 0);

        StructuralVariation sourceVar1 = variation(source, 1);
        StructuralVariation sourceVar2 = variation(source, 2);
        aggregate(sourceVar1, "items", 1, 1, targetVarA);
        aggregate(sourceVar2, "items", 1, 2, targetVarB);

        SchemaView schema = USchemaLoader.from(model);
        AggregateView consolidated = schema.findEntity("Order").orElseThrow()
                .getAggregates().getFirst();

        assertEquals(List.of("Item"), consolidated.targetEntities());
        assertEquals(2, consolidated.targetVariations().size());
        assertEquals(new VariationRef("Item", 0), consolidated.targetVariations().get(0));
        assertEquals(new VariationRef("Item", 0), consolidated.targetVariations().get(1));
        assertSame(targetVarA, consolidated.targetVariations().get(0).target());
        assertSame(targetVarB, consolidated.targetVariations().get(1).target());
        assertNotSame(
                consolidated.targetVariations().get(0).target(),
                consolidated.targetVariations().get(1).target());
    }

    @Test
    void preservesDistinctTargetVariationsWithSameIdInSingleAggregate() {
        USchema model = factory.createUSchema();
        EntityType source = entity(model, "Order");
        EntityType target = entity(model, "Item");

        StructuralVariation targetVarA = variation(target, 1);
        StructuralVariation targetVarB = variation(target, 1);

        StructuralVariation sourceVar = variation(source, 1);
        aggregate(sourceVar, "items", 1, -1, targetVarA, targetVarB);

        SchemaView schema = USchemaLoader.from(model);
        AggregateView consolidated = schema.findEntity("Order").orElseThrow()
                .getAggregates().getFirst();

        assertEquals(2, consolidated.targetVariations().size());
        assertSame(targetVarA, consolidated.targetVariations().get(0).target());
        assertSame(targetVarB, consolidated.targetVariations().get(1).target());
    }

    @Test
    void deduplicatesMultipleReferencesToSameTargetVariationInstance() {
        USchema model = factory.createUSchema();
        EntityType source = entity(model, "Order");
        EntityType target = entity(model, "Item");

        StructuralVariation singleTarget = variation(target, 0);

        StructuralVariation sourceVar1 = variation(source, 1);
        StructuralVariation sourceVar2 = variation(source, 2);
        aggregate(sourceVar1, "items", 1, 1, singleTarget);
        aggregate(sourceVar2, "items", 1, 3, singleTarget);

        SchemaView schema = USchemaLoader.from(model);
        AggregateView consolidated = schema.findEntity("Order").orElseThrow()
                .getAggregates().getFirst();

        assertEquals(List.of(new VariationRef("Item", 0)), consolidated.targetVariations());
        assertEquals(1, consolidated.targetVariations().size());
        assertSame(singleTarget, consolidated.targetVariations().getFirst().target());
    }

    private EntityType entity(USchema model, String name) {
        EntityType entity = factory.createEntityType();
        entity.setName(name);
        model.getEntities().add(entity);
        return entity;
    }

    private StructuralVariation variation(EntityType entity, int id) {
        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        entity.getVariations().add(variation);
        return variation;
    }

    private void aggregate(
            StructuralVariation origin,
            String name,
            int lower,
            int upper,
            StructuralVariation... targets) {
        var aggregate = factory.createAggregate();
        aggregate.setName(name);
        aggregate.setLowerBound(lower);
        aggregate.setUpperBound(upper);
        aggregate.getAggregates().addAll(List.of(targets));
        origin.getFeatures().add(aggregate);
    }
}

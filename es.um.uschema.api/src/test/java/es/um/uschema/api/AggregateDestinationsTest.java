package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchemaFactory;

class AggregateDestinationsTest {
    private final USchemaFactory factory = USchemaFactory.eINSTANCE;
    private final es.um.uschema.USchema.USchema model = factory.createUSchema();
    private final EntityType source = entity("Source");
    private final StructuralVariation a = variation(entity("A"), 10);
    private final StructuralVariation b = variation(entity("B"), 20);

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void separatesDestinationsInBothDirections(boolean reverse) {
        var first = variation(source, reverse ? 2 : 1);
        var second = variation(source, reverse ? 1 : 2);
        aggregate(reverse ? second : first, 1, 1, a);
        aggregate(reverse ? first : second, 2, -1, b);
        var schema = USchemaLoader.from(model);
        check(schema, "A", new Cardinality(1, 1), List.of(1));
        check(schema, "B", new Cardinality(2, -1), List.of(2));
    }

    @Test
    void combinesOnlyOverlappingTargetsAndKeepsUntargetedDeclarations() {
        var otherA = variation((EntityType) a.getContainer(), 11);
        aggregate(variation(source, 1), 1, 2, a, otherA, b);
        aggregate(variation(source, 2), 3, 5, a);
        aggregate(variation(source, 3), 0, -1);
        var schema = USchemaLoader.from(model);
        var view = schema.findEntity("Source").orElseThrow();
        assertEquals(2, view.getOutgoingRelations().size());
        assertEquals(3, view.getAggregates().size());
        assertEquals(3, view.getVariations().getFirst().getAggregates().getFirst().targetVariations().size());
        var untargeted = view.getAggregates().stream().filter(g -> g.targetEntities().isEmpty()).findFirst().orElseThrow();
        assertEquals(new Cardinality(0, -1), untargeted.cardinality());
        assertEquals(List.of(3), untargeted.variationIds());
        check(schema, "A", new Cardinality(1, 5), List.of(1, 2));
        check(schema, "B", new Cardinality(1, 2), List.of(1));
        assertEquals(List.of(new VariationRef("A", 10), new VariationRef("A", 11)),
                view.getAggregates().getFirst().targetVariations());
    }

    private void check(SchemaView schema, String target, Cardinality expected, List<Integer> ids) {
        var view = schema.findEntity("Source").orElseThrow();
        var outgoing = view.getOutgoingRelations().stream().filter(r -> r.targetEntity().equals(target)).toList();
        var incoming = schema.findEntity(target).orElseThrow().getIncomingRelations();
        assertEquals(List.of(expected), outgoing.stream().map(RelationView::cardinality).toList());
        assertEquals(List.of(expected), incoming.stream().map(RelationView::cardinality).toList());
        var aggregate = view.getAggregates().stream().filter(g -> g.targetEntities().equals(List.of(target)))
                .findFirst().orElseThrow();
        assertEquals(expected, aggregate.cardinality());
        assertEquals(ids, aggregate.variationIds());
        assertTrue(aggregate.optional());
    }

    private EntityType entity(String name) {
        var entity = factory.createEntityType();
        entity.setName(name);
        model.getEntities().add(entity);
        return entity;
    }

    private StructuralVariation variation(EntityType entity, int id) {
        var variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        entity.getVariations().add(variation);
        return variation;
    }

    private void aggregate(StructuralVariation origin, int lower, int upper, StructuralVariation... targets) {
        var aggregate = factory.createAggregate();
        aggregate.setName("part");
        aggregate.setLowerBound(lower);
        aggregate.setUpperBound(upper);
        aggregate.getAggregates().addAll(List.of(targets));
        origin.getFeatures().add(aggregate);
    }
}

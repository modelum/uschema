package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchemaFactory;

class AttributeAggregateOptionalityTest {
    @ParameterizedTest
    @CsvSource({
        ", false, false, false",
        "7, false, false, false",
        "7, true, false, true",
        "7, false, true, true"
    })
    void optionalityDependsOnActualVariations(Integer id, boolean missing, boolean explicit, boolean expected) {
        var factory = USchemaFactory.eINSTANCE;
        var schema = factory.createUSchema();
        schema.setName("Test");
        var entity = factory.createEntityType();
        entity.setName("Item");
        schema.getEntities().add(entity);
        var first = factory.createStructuralVariation();
        var second = factory.createStructuralVariation();
        entity.getVariations().addAll(List.of(first, second));
        if (id != null) {
            first.setVariationId(id);
            second.setVariationId(id);
        }
        addFeatures(first, false);
        // Two declarations in one variation cannot compensate for absence in another.
        addFeatures(missing ? first : second, explicit);

        var view = USchemaLoader.from(schema).getEntities().getFirst();
        var attr = view.getAttributes().getFirst();
        var aggregate = view.getAggregates().getFirst();
        assertEquals(expected, attr.optional());
        assertEquals(expected, aggregate.optional());
        assertEquals(List.of(first.getVariationId()), attr.variationIds());
        assertEquals(attr.variationIds(), aggregate.variationIds());
    }

    private static void addFeatures(StructuralVariation variation, boolean optional) {
        var factory = USchemaFactory.eINSTANCE;
        var attr = factory.createAttribute();
        attr.setName("id");
        attr.setOptional(optional);
        var type = factory.createPrimitiveType();
        type.setName("String");
        attr.setType(type);
        variation.getFeatures().add(attr);
        var aggregate = factory.createAggregate();
        aggregate.setName("part");
        aggregate.setOptional(optional);
        aggregate.getAggregates().add(variation);
        variation.getFeatures().add(aggregate);
    }
}

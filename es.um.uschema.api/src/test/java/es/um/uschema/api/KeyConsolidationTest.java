package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.USchemaFactory;

class KeyConsolidationTest {
    @Test
    void commaInAttributeNameDoesNotMakeACompositeKey() {
        var keys = FeatureConsolidator.consolidateKeys(List.of(
                variation(1, "pk", "a,b"), variation(2, "pk", "a", "b")));
        assertEquals(List.of(
                new KeyView(Optional.of("pk"), List.of("a,b"), List.of(1)),
                new KeyView(Optional.of("pk"), List.of("a", "b"), List.of(2))), keys);
    }

    @Test
    void doubleColonCannotShiftTheBoundaryBetweenKeyAndAttribute() {
        var keys = FeatureConsolidator.consolidateKeys(List.of(
                variation(1, "pk::a", "b"), variation(2, "pk", "a::b")));
        assertEquals(List.of(
                new KeyView(Optional.of("pk::a"), List.of("b"), List.of(1)),
                new KeyView(Optional.of("pk"), List.of("a::b"), List.of(2))), keys);
    }

    @Test
    void onlyIdenticalOrderedKeysShareVariationIds() {
        var keys = FeatureConsolidator.consolidateKeys(List.of(
                variation(1, null, "a", "b"), variation(2, null, "b", "a"),
                variation(3, null, "a", "b"), variation(4, "pk", "a", "b")));
        assertEquals(List.of(
                new KeyView(Optional.empty(), List.of("a", "b"), List.of(1, 3)),
                new KeyView(Optional.empty(), List.of("b", "a"), List.of(2)),
                new KeyView(Optional.of("pk"), List.of("a", "b"), List.of(4))), keys);
    }

    private static VariationView variation(int id, String keyName, String... attributes) {
        var factory = USchemaFactory.eINSTANCE;
        var variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        var key = factory.createKey();
        key.setName(keyName);
        for (String name : attributes) {
            var attr = factory.createAttribute();
            attr.setName(name);
            variation.getFeatures().add(attr);
            key.getAttributes().add(attr);
        }
        variation.getFeatures().add(key);
        return new VariationView(variation);
    }
}

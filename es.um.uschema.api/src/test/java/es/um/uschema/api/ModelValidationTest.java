package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import es.um.uschema.USchema.USchemaFactory;

class ModelValidationTest {
    private static final USchemaFactory FACTORY = USchemaFactory.eINSTANCE;

    @ParameterizedTest
    @ValueSource(strings = {"tienda", "red_social", "universidad"})
    void acceptsExampleModels(String file) {
        var schema = USchemaLoader.load(Path.of("examples/schemas", file + ".xmi"));
        assertEquals(List.of(), USchemaEditor.from(schema).validate());
    }

    @Test
    void reportsConflictsAndDanglingLinksTogether() {
        var editor = USchemaEditor.create("Shop");
        editor.addEntity("Item");
        var schema = editor.snapshot().unwrap();
        var duplicate = FACTORY.createEntityType();
        duplicate.setName("item");
        schema.getEntities().add(duplicate);
        var features = schema.getEntities().getFirst().getVariations().getFirst().getFeatures();
        var ref = FACTORY.createReference();
        ref.setName("product");
        ref.setLowerBound(2);
        ref.setUpperBound(1);
        ref.setRefsTo(FACTORY.createEntityType());
        features.add(ref);
        var aggregate = FACTORY.createAggregate();
        aggregate.setName("product");
        aggregate.setUpperBound(-2);
        features.add(aggregate);

        var errors = ModelValidator.validate(schema);
        assertTrue(errors.stream().anyMatch(e -> e.contains("'item'") && e.contains("ambiguous type")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("'product'") && e.contains("ambiguous feature")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("broken link to EntityType")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("missing aggregates")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("invalid cardinality 2..1")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("invalid cardinality 0..-2")));
        assertThrows(UnsupportedOperationException.class, errors::clear);
    }

    @Test
    void acceptsRepeatedIdsAndNamesAcrossVariations() {
        var editor = USchemaEditor.create("Shop");
        editor.addEntity("Item").addVariation(1);
        editor.findEntity("Item").orElseThrow().addAttribute("code", "String");
        assertEquals(List.of(), editor.validate());
    }

    @Test
    void invalidModelCannotOverwriteOrCreateFiles(@TempDir Path temp) throws java.io.IOException {
        var editor = USchemaEditor.create("Shop");
        editor.addEntity("Item");
        var schema = editor.snapshot();
        var ref = FACTORY.createReference();
        ref.setName("supplier");
        schema.unwrap().getEntities().getFirst().getVariations().getFirst().getFeatures().add(ref);
        var invalidEditor = USchemaEditor.from(schema);
        assertTrue(invalidEditor.validate().stream().anyMatch(e -> e.contains("'supplier'") && e.contains("missing refsTo")));

        var existing = Files.writeString(temp.resolve("existing.xmi"), "original");
        var error = assertThrows(IllegalStateException.class, () -> invalidEditor.save(existing));
        assertTrue(error.getMessage().contains("supplier"));
        assertEquals("original", Files.readString(existing));
        var absent = temp.resolve("absent.xmi");
        assertThrows(IllegalStateException.class, () -> invalidEditor.save(absent.toString()));
        assertTrue(Files.notExists(absent));
    }
}

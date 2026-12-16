package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.USchema.USchemaFactory;

class SafeSaveTest {
    @TempDir
    Path directory;

    @Test
    void replacesExistingFileWithReloadableSchema() throws IOException {
        var target = Files.writeString(directory.resolve("model.XMI"), "previous content");
        var schema = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));

        USchemaWriter.save(schema, target);

        assertEquals(schema.getSummary(), USchemaLoader.load(target).getSummary());
        assertOnlyTargetRemains(target);
    }

    @Test
    void serializationFailurePreservesExistingBytesAndCleansUp() throws IOException {
        var target = Files.writeString(directory.resolve("model.uschema"), "previous content");
        byte[] original = Files.readAllBytes(target);
        var schema = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi")).unwrap();
        // EMF cannot serialize a cross-reference to an object outside any resource.
        schema.getEntities().getFirst().getParents().add(USchemaFactory.eINSTANCE.createEntityType());

        assertThrows(USchemaLoadException.class, () -> USchemaWriter.save(schema, target));

        assertOnlyTargetRemains(target);
        assertArrayEquals(original, Files.readAllBytes(target));
    }

    @Test
    void directoryDestinationIsNeverReplaced() throws IOException {
        var target = Files.createDirectory(directory.resolve("model.xmi"));
        var marker = Files.writeString(target.resolve("keep.txt"), "preserve");
        var schema = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));

        assertThrows(USchemaLoadException.class, () -> USchemaWriter.save(schema, target));

        assertOnlyTargetRemains(target);
        assertEquals("preserve", Files.readString(marker));
    }

    private void assertOnlyTargetRemains(Path target) throws IOException {
        try (var entries = Files.list(directory)) {
            assertEquals(List.of(target), entries.toList());
        }
    }
}

package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaRepositoryTest {

    @Test
    void ofVarargsRejectsExactDuplicateSchemaNames() {
        SchemaView first = schema("Tienda");
        SchemaView second = schema("Tienda");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SchemaRepository.of(first, second));

        assertTrue(ex.getMessage().contains("Tienda"));
    }

    @Test
    void ofListRejectsExactDuplicateSchemaNames() {
        List<SchemaView> schemas = List.of(schema("Tienda"), schema("Tienda"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SchemaRepository.of(schemas));

        assertTrue(ex.getMessage().contains("Tienda"));
    }

    @Test
    void ofRejectsCaseInsensitiveDuplicateSchemaNames() {
        SchemaView upper = schema("Tienda");
        SchemaView lower = schema("tienda");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SchemaRepository.of(upper, lower));

        assertTrue(ex.getMessage().contains("Tienda"));
        assertTrue(ex.getMessage().contains("tienda"));
    }

    @Test
    void fromDirectoryRejectsExactDuplicateSchemaNames(@TempDir Path tempDir) throws IOException {
        writeSchemaFile(tempDir.resolve("a.xmi"), "Tienda");
        writeSchemaFile(tempDir.resolve("b.xmi"), "Tienda");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SchemaRepository.fromDirectory(tempDir));

        assertTrue(ex.getMessage().contains("Tienda"));
    }

    @Test
    void fromDirectoryRejectsCaseInsensitiveDuplicateSchemaNames(@TempDir Path tempDir) throws IOException {
        writeSchemaFile(tempDir.resolve("a.xmi"), "Tienda");
        writeSchemaFile(tempDir.resolve("b.xmi"), "tienda");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SchemaRepository.fromDirectory(tempDir));

        assertTrue(ex.getMessage().contains("Tienda"));
        assertTrue(ex.getMessage().contains("tienda"));
    }

    @Test
    void ofLoadsDistinctSchemasAndSupportsLookup() {
        SchemaRepository repo = SchemaRepository.of(schema("Tienda"), schema("RedSocial"));

        assertEquals(2, repo.size());
        assertEquals(List.of("Tienda", "RedSocial"), repo.getSchemaNames());
        assertTrue(repo.contains("tienda"));
        assertTrue(repo.findSchema("REDSOCIAL").isPresent());
    }

    @Test
    void fromDirectoryLoadsDistinctSchemas(@TempDir Path tempDir) throws IOException {
        writeSchemaFile(tempDir.resolve("a.xmi"), "Alpha");
        writeSchemaFile(tempDir.resolve("b.uschema"), "Beta");

        SchemaRepository repo = SchemaRepository.fromDirectory(tempDir);

        assertEquals(2, repo.size());
        assertEquals(List.of("Alpha", "Beta"), repo.getSchemaNames());
        assertTrue(repo.contains("alpha"));
        assertTrue(repo.contains("BETA"));
    }

    @Test
    void ofVarargsRejectsNullEmptyAndBlankSchemaNames() {
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(schema(null)));
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(schema("")));
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(schema("   ")));
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(schema("Tienda"), schema("  \t ")));
    }

    @Test
    void ofListRejectsNullEmptyAndBlankSchemaNames() {
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(List.of(schema(null))));
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(List.of(schema(""))));
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.of(List.of(schema("   "))));
        assertThrows(
                IllegalArgumentException.class,
                () -> SchemaRepository.of(List.of(schema("Tienda"), schema(""))));
    }

    @Test
    void fromDirectoryRejectsMissingEmptyAndBlankSchemaNames(@TempDir Path tempDir) throws IOException {
        Path missingDir = Files.createDirectory(tempDir.resolve("missing"));
        writeUnnamedSchemaFile(missingDir.resolve("unnamed.xmi"));
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.fromDirectory(missingDir));

        Path emptyDir = Files.createDirectory(tempDir.resolve("empty"));
        writeSchemaFile(emptyDir.resolve("empty.xmi"), "");
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.fromDirectory(emptyDir));

        Path blankDir = Files.createDirectory(tempDir.resolve("blank"));
        writeSchemaFile(blankDir.resolve("blank.uschema"), "   ");
        assertThrows(IllegalArgumentException.class, () -> SchemaRepository.fromDirectory(blankDir));
    }

    @Test
    void findSchemaAndContainsReturnEmptyForNullEmptyAndBlankNames() {
        SchemaRepository repo = SchemaRepository.of(schema("Tienda"));

        assertTrue(repo.findSchema(null).isEmpty());
        assertTrue(repo.findSchema("").isEmpty());
        assertTrue(repo.findSchema("   ").isEmpty());
        assertFalse(repo.contains(null));
        assertFalse(repo.contains(""));
        assertFalse(repo.contains("   "));
    }

    private static SchemaView schema(String name) {
        USchema model = USchemaFactory.eINSTANCE.createUSchema();
        model.setName(name);
        return new SchemaView(model);
    }

    private static void writeSchemaFile(Path path, String schemaName) throws IOException {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:USchema="http://www.modelum.es/USchema"
                    name="%s"/>
                """.formatted(schemaName);
        Files.writeString(path, xml);
    }

    private static void writeUnnamedSchemaFile(Path path) throws IOException {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:USchema="http://www.modelum.es/USchema"/>
                """;
        Files.writeString(path, xml);
    }
}

package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CaseInsensitiveExtensionTest {

    private static final Path TIENDA_XMI = Path.of("examples", "schemas", "tienda.xmi");
    private static final Path RED_SOCIAL_XMI = Path.of("examples", "schemas", "red_social.xmi");

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @ValueSource(strings = { "tienda.XMI", "tienda.Xmi", "tienda.Uschema", "tienda.USCHEMA", "tienda.uScHeMa" })
    void loadsDirectlyFromPathWithMixedAndUpperExtensions(String fileName) throws IOException {
        Path target = tempDir.resolve(fileName);
        Files.copy(TIENDA_XMI, target);

        SchemaView schema = USchemaLoader.load(target);

        assertEquals("Tienda", schema.getName());
        assertFalse(schema.getEntities().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = { "tienda.XMI", "tienda.Xmi", "tienda.Uschema", "tienda.USCHEMA" })
    void loadsDirectlyFromInputStreamWithMixedAndUpperExtensions(String resourceName) throws IOException {
        try (InputStream in = Files.newInputStream(TIENDA_XMI)) {
            SchemaView schema = USchemaLoader.load(in, resourceName);

            assertEquals("Tienda", schema.getName());
            assertFalse(schema.getEntities().isEmpty());
        }
    }

    @Test
    void loadsFromDirectoryWithUppercaseAndMixedCaseExtensions() throws IOException {
        Files.copy(TIENDA_XMI, tempDir.resolve("a_tienda.XMI"));
        Files.copy(RED_SOCIAL_XMI, tempDir.resolve("b_red_social.Uschema"));
        Files.writeString(tempDir.resolve("notes.txt"), "ignored");

        SchemaRepository repo = SchemaRepository.fromDirectory(tempDir);

        assertEquals(2, repo.size());
        assertEquals(List.of("Tienda", "RedSocial"), repo.getSchemaNames());
        assertTrue(repo.findSchema("tienda").isPresent());
        assertTrue(repo.findSchema("redsocial").isPresent());
    }

    @Test
    void doesNotModifyGlobalEmfExtensionRegistry() throws IOException {
        Map<String, Object> globalMap = Resource.Factory.Registry.INSTANCE.getExtensionToFactoryMap();
        Map<String, Object> before = new HashMap<>(globalMap);

        Path upperXmi = tempDir.resolve("tienda.XMI");
        Path mixedUschema = tempDir.resolve("red_social.Uschema");
        Files.copy(TIENDA_XMI, upperXmi);
        Files.copy(RED_SOCIAL_XMI, mixedUschema);

        assertEquals("Tienda", USchemaLoader.load(upperXmi).getName());
        assertEquals("RedSocial", USchemaLoader.load(mixedUschema).getName());
        try (InputStream in = Files.newInputStream(TIENDA_XMI)) {
            assertEquals("Tienda", USchemaLoader.load(in, "stream.Uschema").getName());
        }
        assertEquals(2, SchemaRepository.fromDirectory(tempDir).size());

        assertEquals(before, globalMap, "Global Resource.Factory.Registry must not be mutated");
        for (String ext : List.of("XMI", "Xmi", "Uschema", "USCHEMA", "uschema")) {
            assertFalse(globalMap.containsKey(ext),
                    "Global registry must not contain extension '" + ext + "'");
        }
    }
}

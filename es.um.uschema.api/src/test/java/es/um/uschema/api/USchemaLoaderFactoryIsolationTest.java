package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class USchemaLoaderFactoryIsolationTest {

    private static final Path TIENDA_XMI = Path.of("examples", "schemas", "tienda.xmi");

    @TempDir
    Path tempDir;

    @Test
    void loadsXmiAndUschemaFromPath() throws IOException {
        SchemaView fromXmi = USchemaLoader.load(TIENDA_XMI);
        assertEquals("Tienda", fromXmi.getName());
        assertFalse(fromXmi.getEntities().isEmpty());

        Path uschemaFile = tempDir.resolve("tienda.uschema");
        Files.copy(TIENDA_XMI, uschemaFile);

        SchemaView fromUschema = USchemaLoader.load(uschemaFile);
        assertEquals("Tienda", fromUschema.getName());
        assertEquals(fromXmi.getEntities().size(), fromUschema.getEntities().size());
    }

    @Test
    void loadsXmiAndUschemaFromInputStream() throws IOException {
        try (InputStream xmiStream = Files.newInputStream(TIENDA_XMI)) {
            SchemaView fromXmi = USchemaLoader.load(xmiStream, "tienda.xmi");
            assertEquals("Tienda", fromXmi.getName());
            assertFalse(fromXmi.getEntities().isEmpty());
        }

        try (InputStream uschemaStream = Files.newInputStream(TIENDA_XMI)) {
            SchemaView fromUschema = USchemaLoader.load(uschemaStream, "tienda.uschema");
            assertEquals("Tienda", fromUschema.getName());
            assertFalse(fromUschema.getEntities().isEmpty());
        }
    }

    @Test
    void doesNotMutateGlobalResourceFactoryRegistry() throws IOException {
        Map<String, Object> globalMap = Resource.Factory.Registry.INSTANCE.getExtensionToFactoryMap();
        Map<String, Object> before = new HashMap<>(globalMap);

        Path uschemaFile = tempDir.resolve("isolated.uschema");
        Files.copy(TIENDA_XMI, uschemaFile);

        SchemaView fromXmi = USchemaLoader.load(TIENDA_XMI);
        SchemaView fromUschema = USchemaLoader.load(uschemaFile);
        try (InputStream in = Files.newInputStream(TIENDA_XMI)) {
            SchemaView fromStream = USchemaLoader.load(in, "stream.uschema");
            assertEquals("Tienda", fromStream.getName());
        }

        assertEquals("Tienda", fromXmi.getName());
        assertEquals("Tienda", fromUschema.getName());
        assertTrue(globalMap.equals(before), "Global Resource.Factory.Registry must not be mutated");
        assertFalse(globalMap.containsKey("uschema"), "Global registry must not have 'uschema' registered");
    }
}

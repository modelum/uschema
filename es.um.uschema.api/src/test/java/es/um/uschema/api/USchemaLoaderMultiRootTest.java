package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class USchemaLoaderMultiRootTest {

    private static final String MULTI_ROOT_XMI = """
            <?xml version="1.0" encoding="UTF-8"?>
            <xmi:XMI xmi:version="2.0"
                xmlns:xmi="http://www.omg.org/XMI"
                xmlns:USchema="http://www.modelum.es/USchema">
              <USchema:USchema name="FirstSchema">
                <entities name="Alpha" root="true"/>
              </USchema:USchema>
              <USchema:USchema name="SecondSchema">
                <entities name="Beta" root="true"/>
              </USchema:USchema>
            </xmi:XMI>
            """;

    private static final String SINGLE_ROOT_XMI = """
            <?xml version="1.0" encoding="UTF-8"?>
            <USchema:USchema xmi:version="2.0"
                xmlns:xmi="http://www.omg.org/XMI"
                xmlns:USchema="http://www.modelum.es/USchema"
                name="SingleSchema">
              <entities name="Alpha" root="true"/>
            </USchema:USchema>
            """;

    @TempDir
    Path tempDir;

    @Test
    void rejectsMultiRootXmiLoadedFromPath() throws IOException {
        Path file = tempDir.resolve("multi_root.xmi");
        Files.writeString(file, MULTI_ROOT_XMI, StandardCharsets.UTF_8);

        USchemaLoadException ex = assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(file));
        assertTrue(ex.getMessage().contains("single root") && ex.getMessage().contains("2"),
                "Unexpected exception message: " + ex.getMessage());
    }

    @Test
    void rejectsMultiRootXmiLoadedFromInputStream() throws IOException {
        try (InputStream in = new ByteArrayInputStream(MULTI_ROOT_XMI.getBytes(StandardCharsets.UTF_8))) {
            USchemaLoadException ex = assertThrows(USchemaLoadException.class,
                    () -> USchemaLoader.load(in, "multi_root.xmi"));
            assertTrue(ex.getMessage().contains("single root") && ex.getMessage().contains("2"),
                    "Unexpected exception message: " + ex.getMessage());
        }
    }

    @Test
    void loadsSingleRootXmiFromPathAndInputStream() throws IOException {
        Path file = tempDir.resolve("single_root.xmi");
        Files.writeString(file, SINGLE_ROOT_XMI, StandardCharsets.UTF_8);

        SchemaView fromPath = USchemaLoader.load(file);
        assertEquals("SingleSchema", fromPath.getName());
        assertEquals(1, fromPath.getEntities().size());
        assertEquals("Alpha", fromPath.getEntities().getFirst().getName());

        try (InputStream in = new ByteArrayInputStream(SINGLE_ROOT_XMI.getBytes(StandardCharsets.UTF_8))) {
            SchemaView fromStream = USchemaLoader.load(in, "single_root.xmi");
            assertEquals("SingleSchema", fromStream.getName());
            assertEquals(1, fromStream.getEntities().size());
            assertEquals("Alpha", fromStream.getEntities().getFirst().getName());
        }
    }
}

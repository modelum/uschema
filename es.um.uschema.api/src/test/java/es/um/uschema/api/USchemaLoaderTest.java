package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

class USchemaLoaderTest {

    private static final Path TIENDA_XMI = Path.of("examples", "schemas", "tienda.xmi");
    private static final Path RED_SOCIAL_XMI = Path.of("examples", "schemas", "red_social.xmi");

    @TempDir
    Path tempDir;

    @Test
    void loadsValidSchemasFromPath() {
        SchemaView tienda = USchemaLoader.load(TIENDA_XMI);
        assertEquals("Tienda", tienda.getName());
        assertTrue(!tienda.getEntities().isEmpty());

        SchemaView redSocial = USchemaLoader.load(RED_SOCIAL_XMI);
        assertNotNull(redSocial.getName());
        assertTrue(!redSocial.getEntities().isEmpty());
    }

    @Test
    void loadsValidSchemaFromInputStream() throws IOException {
        try (InputStream in = Files.newInputStream(TIENDA_XMI)) {
            SchemaView schema = USchemaLoader.load(in, "tienda.xmi");
            assertEquals("Tienda", schema.getName());
            assertTrue(!schema.getEntities().isEmpty());
        }
    }

    @Test
    void throwsWhenXmlIsMalformed() throws IOException {
        Path malformed = tempDir.resolve("malformed.xmi");
        Files.writeString(malformed, "<USchema:USchema name=\"Broken\"><entities name=\"A\"></USchema:USchema>",
                StandardCharsets.UTF_8);

        assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(malformed));
    }

    @Test
    void throwsWhenXmiHasUnknownFeatureCausingResourceErrors() throws IOException {
        String xmiWithUnknownFeature = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:USchema="http://www.modelum.es/USchema"
                    name="PartialError">
                  <entities name="Cliente" unknownFeature="badValue"/>
                </USchema:USchema>
                """;
        Path file = tempDir.resolve("unknown_feature.xmi");
        Files.writeString(file, xmiWithUnknownFeature, StandardCharsets.UTF_8);

        USchemaLoadException ex = assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(file));
        assertNotNull(ex.getMessage());
    }

    @Test
    void throwsWhenXmiHasBrokenRefsToProxy() throws IOException {
        String brokenRefXmi = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:USchema="http://www.modelum.es/USchema"
                    name="BrokenRef">
                  <entities name="Pedido" root="true">
                    <variations variationId="1" count="10">
                      <features xsi:type="USchema:Reference" name="cliente" refsTo="//@entities.99" lowerBound="1" upperBound="1"/>
                    </variations>
                  </entities>
                </USchema:USchema>
                """;
        Path file = tempDir.resolve("broken_ref.xmi");
        Files.writeString(file, brokenRefXmi, StandardCharsets.UTF_8);

        assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(file));
    }

    @Test
    void throwsWhenXmiHasUnresolvedExternalProxy() throws IOException {
        String externalProxyXmi = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:USchema="http://www.modelum.es/USchema"
                    name="ExternalProxy">
                  <entities name="Pedido" root="true">
                    <variations variationId="1" count="10">
                      <features xsi:type="USchema:Reference" name="cliente" refsTo="nonexistent.xmi#//@entities.0" lowerBound="1" upperBound="1"/>
                    </variations>
                  </entities>
                </USchema:USchema>
                """;
        Path file = tempDir.resolve("external_proxy.xmi");
        Files.writeString(file, externalProxyXmi, StandardCharsets.UTF_8);

        USchemaLoadException ex = assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(file));
        assertTrue(ex.getMessage().contains("unresolved proxy") && ex.getMessage().contains("nonexistent.xmi"),
                "Unexpected exception message: " + ex.getMessage());
    }

    @Test
    void throwsWhenXmiStreamHasBrokenAggregatesProxy() {
        String brokenAggregateXmi = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:USchema="http://www.modelum.es/USchema"
                    name="BrokenAggregate">
                  <entities name="Cliente" root="true">
                    <variations variationId="1" count="10">
                      <features xsi:type="USchema:Aggregate" name="direccion" aggregates="//@entities.99/@variations.0" lowerBound="0" upperBound="1"/>
                    </variations>
                  </entities>
                </USchema:USchema>
                """;
        ByteArrayInputStream in = new ByteArrayInputStream(brokenAggregateXmi.getBytes(StandardCharsets.UTF_8));

        assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(in, "broken_aggregate.xmi"));
    }

    @Test
    void throwsWhenXmiHasBrokenParentProxy() throws IOException {
        String brokenParentXmi = """
                <?xml version="1.0" encoding="UTF-8"?>
                <USchema:USchema xmi:version="2.0"
                    xmlns:xmi="http://www.omg.org/XMI"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                    xmlns:USchema="http://www.modelum.es/USchema"
                    name="BrokenParent">
                  <entities name="SubCliente" root="true" parents="//@entities.99"/>
                </USchema:USchema>
                """;
        Path file = tempDir.resolve("broken_parent.xmi");
        Files.writeString(file, brokenParentXmi, StandardCharsets.UTF_8);

        assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(file));
    }
}

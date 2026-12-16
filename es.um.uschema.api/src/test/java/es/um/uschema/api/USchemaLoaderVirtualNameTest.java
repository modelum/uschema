package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class USchemaLoaderVirtualNameTest {

    private static final Path TIENDA_XMI = Path.of("examples", "schemas", "tienda.xmi");

    @ParameterizedTest
    @ValueSource(strings = { "v#1.xmi", "v#1.uschema", "v#1", "my schema.xmi", "dir/v#1.xmi" })
    void loadsVirtualResourceNamesWithSpecialCharactersIdenticallyToPlainName(String virtualName) throws IOException {
        byte[] bytes = Files.readAllBytes(TIENDA_XMI);

        SchemaView baseline;
        try (InputStream in = new ByteArrayInputStream(bytes)) {
            baseline = USchemaLoader.load(in, "v1.xmi");
        }

        SchemaView loaded;
        try (InputStream in = new ByteArrayInputStream(bytes)) {
            loaded = USchemaLoader.load(in, virtualName);
        }

        assertEquals(baseline.getName(), loaded.getName());
        assertEquals(entityNames(baseline), entityNames(loaded));
        assertEquals(featureCounts(baseline), featureCounts(loaded));
        assertFalse(loaded.getEntities().isEmpty());
    }

    @Test
    void throwsUsefulDiagnosticMentioningVirtualNameWithHashWhenXmiIsInvalid() {
        byte[] invalidXml = "<USchema:USchema name=\"Broken\"><entities name=\"A\"></USchema:USchema>"
                .getBytes(StandardCharsets.UTF_8);

        USchemaLoadException ex = assertThrows(USchemaLoadException.class,
                () -> USchemaLoader.load(new ByteArrayInputStream(invalidXml), "v#1.xmi"));

        assertTrue(ex.getMessage().contains("v#1.xmi"),
                "Expected diagnostic to mention 'v#1.xmi' but was: " + ex.getMessage());
    }

    private static List<String> entityNames(SchemaView schema) {
        return schema.getEntities().stream()
                .map(EntityView::getName)
                .toList();
    }

    private static List<Integer> featureCounts(SchemaView schema) {
        return schema.getEntities().stream()
                .map(entity -> entity.getAttributes().size()
                        + entity.getKeys().size()
                        + entity.getReferences().size()
                        + entity.getAggregates().size())
                .toList();
    }
}

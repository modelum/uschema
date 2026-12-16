package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.examples.FeatureSearchExample;

class FeatureSearchExampleTest {
    @Test
    void renamesOnlyDeclarationsAndPreservesSource(@TempDir Path temp) throws Exception {
        Path source = Path.of("examples/schemas/tienda.xmi");
        byte[] before = Files.readAllBytes(source);
        Path output = temp.resolve("tienda.xmi");
        FeatureSearchExample.main(new String[] { output.toString() });
        assertArrayEquals(before, Files.readAllBytes(source));

        var copy = USchemaLoader.load(output);
        assertTrue(copy.entitiesWithEffectiveAttribute("nombre").isEmpty());
        assertEquals(List.of("Cliente", "Producto"), copy.entitiesWithAttribute("denominacion")
                .stream().map(EntityView::getName).toList());
        assertEquals(List.of("Cliente", "Producto", "ClienteVIP"),
                copy.entitiesWithEffectiveAttribute("denominacion").stream().map(EntityView::getName).toList());
    }
}

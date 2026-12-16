package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.examples.AdvancedEditingExample;

class AdvancedEditingExampleTest {
    private static final Path SOURCE = Path.of("examples/schemas/tienda.xmi");

    @Test
    void savesChangesWithoutOverwritingTienda(@TempDir Path temp) throws IOException {
        byte[] before = Files.readAllBytes(SOURCE);
        Path output = temp.resolve("edited.xmi");
        AdvancedEditingExample.main(new String[] { output.toString() });
        assertArrayEquals(before, Files.readAllBytes(SOURCE));

        var schema = USchemaLoader.load(output);
        var pedido = schema.findEntity("Pedido").orElseThrow();
        for (var variation : pedido.getVariations()) {
            assertEquals(List.of("tiendaId", "id"), variation.getKeys().getFirst().attributeNames());
            var products = variation.getReferences().stream()
                    .filter(ref -> ref.name().equals("productos")).findFirst().orElseThrow();
            assertEquals(new Cardinality(1, 50), products.cardinality());
        }
        var first = pedido.findVariation(1).orElseThrow();
        assertEquals(new Cardinality(0, 1), first.getAggregates().getFirst().cardinality());
        assertEquals(4200, first.getCount());
        var second = pedido.findVariation(2).orElseThrow();
        assertTrue(second.getAggregates().isEmpty());
        assertEquals(850, second.getCount());

        var vip = schema.findEntity("ClienteVIP").orElseThrow();
        assertEquals("ClienteSocio", vip.getParents().getFirst().getName());
        assertTrue(vip.findEffectiveAttribute("socioDesde").isPresent());
        assertTrue(vip.findEffectiveAttribute("email").isPresent());
    }

    @Test
    void rejectsSourceAsDestination() {
        assertThrows(IllegalArgumentException.class,
                () -> AdvancedEditingExample.main(new String[] { SOURCE.toString() }));
    }
}

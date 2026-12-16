package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.USchema.USchemaFactory;
import es.um.uschema.api.DataTypeView.ListDataType;
import es.um.uschema.api.DataTypeView.PrimitiveDataType;

class AttributeEditsTest {
    private static final Path TIENDA = Path.of("examples/schemas/tienda.xmi");

    @Test
    void changesTypeAndOptionalityIndependentlyAcrossSelections(@TempDir Path temp) {
        var editor = USchemaEditor.open(TIENDA);
        var pedido = editor.findEntity("Pedido").orElseThrow();
        var second = pedido.variation(2);
        second.setAttributeOptional("total", true);
        assertEquals("Double", second.findAttribute("total").orElseThrow().type().getDisplayName());

        var type = new ListDataType(new PrimitiveDataType("Decimal"));
        pedido.setAttributeType("total", type);
        assertTrue(second.findAttribute("total").orElseThrow().optional());
        var output = temp.resolve("edited.xmi");
        editor.save(output);
        var saved = USchemaEditor.open(output).findEntity("Pedido").orElseThrow();
        assertEquals(type, saved.findAttribute("total").orElseThrow().type());
        assertFalse(saved.variation(1).findAttribute("total").orElseThrow().optional());
        assertTrue(saved.variation(2).findAttribute("total").orElseThrow().optional());

        second.setAttributeType("total", "Long");
        assertEquals(type, pedido.variation(1).findAttribute("total").orElseThrow().type());
        assertEquals("Long", second.findAttribute("total").orElseThrow().type().getDisplayName());
        var union = pedido.findAttribute("total").orElseThrow().type();
        assertThrows(IllegalArgumentException.class, () -> pedido.setAttributeType("total", union));
        assertEquals(union, pedido.findAttribute("total").orElseThrow().type());
    }

    @Test
    void preservesBindingsAndDoesNotCreateMissingAttributes(@TempDir Path temp) {
        var editor = USchemaEditor.open(TIENDA);
        var pedido = editor.findEntity("Pedido").orElseThrow();
        pedido.setAttributeType("id", "Long").setAttributeOptional("clienteId", true)
                .setAttributeType("cuponDescuento", "Integer").setAttributeOptional("cuponDescuento", false);
        assertTrue(pedido.variation(1).findAttribute("cuponDescuento").isEmpty());
        assertFalse(pedido.variation(2).findAttribute("cuponDescuento").orElseThrow().optional());
        assertTrue(pedido.findAttribute("cuponDescuento").orElseThrow().optional());
        var output = temp.resolve("edited.uschema");
        editor.save(output);
        for (var v : USchemaLoader.load(output).findEntity("Pedido").orElseThrow().getVariations()) {
            assertEquals("Long", v.findAttribute("id").orElseThrow().type().getDisplayName());
            assertTrue(v.findAttribute("id").orElseThrow().key());
            assertTrue(v.findAttribute("clienteId").orElseThrow().optional());
            assertEquals(List.of("id"), v.getKeys().getFirst().attributeNames());
            assertEquals(List.of("clienteId"), v.getReferences().getFirst().backingAttributes());
        }
    }

    @Test
    void rejectsInvalidEditsBeforeChangingAnyVariation() {
        var source = USchemaLoader.load(TIENDA);
        var duplicate = USchemaFactory.eINSTANCE.createAttribute();
        duplicate.setName("total");
        source.findEntity("Pedido").orElseThrow().findVariation(2).orElseThrow()
                .unwrap().getFeatures().add(duplicate);
        var pedido = USchemaEditor.from(source).findEntity("Pedido").orElseThrow();
        var first = pedido.variation(1);
        var before = first.getAttributes();
        assertThrows(IllegalArgumentException.class, () -> pedido.setAttributeType("total", "Long"));
        assertThrows(IllegalArgumentException.class, () -> pedido.setAttributeOptional("total", true));
        assertThrows(IllegalArgumentException.class, () -> pedido.setAttributeType("id", "  "));
        assertThrows(IllegalArgumentException.class, () -> pedido.setAttributeOptional("unknown", true));
        assertEquals(before, first.getAttributes());
    }
}

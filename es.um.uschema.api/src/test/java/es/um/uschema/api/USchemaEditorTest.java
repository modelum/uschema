package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.examples.SchemaEditorExample;

class USchemaEditorTest {
    private static final Path TIENDA = Path.of("examples/schemas/tienda.xmi");

    @Test
    void examplePersistsChangesToSeparateFile(@TempDir Path temp) {
        var output = temp.resolve("edited.xmi");
        SchemaEditorExample.main(new String[] { output.toString() });
        var updated = USchemaLoader.load(output).findEntity("Cliente").orElseThrow();
        assertTrue(updated.findAttribute("telefono").orElseThrow().optional());
        assertTrue(updated.findAttribute("nombreCompleto").isPresent());
        assertTrue(updated.findAttribute("nombre").isEmpty());
        assertTrue(updated.findAttribute("email").isEmpty());
        assertTrue(USchemaLoader.load(TIENDA).findEntity("Cliente").orElseThrow().findAttribute("email").isPresent());
    }

    @Test
    void liveHandlesSeeEditsWhileOriginalAndSnapshotsStayDetached() {
        var source = USchemaLoader.load(TIENDA);
        var editor = USchemaEditor.from(source);
        var cliente = editor.findEntity("cliente").orElseThrow();
        var other = editor.findEntity("Cliente").orElseThrow();
        var before = editor.snapshot();
        cliente.addAttribute("telefono", "String", true);
        assertTrue(other.findAttribute("telefono").orElseThrow().optional());
        cliente.renameAttribute("nombre", "nombreCompleto").removeAttribute("email");
        assertTrue(cliente.findAttribute("nombreCompleto").isPresent());
        assertTrue(editor.findEntity("Cliente").orElseThrow().findAttribute("email").isEmpty());
        for (var copy : List.of(source, before)) {
            var original = USchemaLoader.from(copy.unwrap()).findEntity("Cliente").orElseThrow();
            assertTrue(original.findAttribute("nombre").isPresent());
            assertTrue(original.findAttribute("email").isPresent());
            assertTrue(original.findAttribute("telefono").isEmpty());
        }
    }

    @Test
    void selectionSurvivesSavingAndReloading(@TempDir Path temp) {
        var editor = USchemaEditor.open(TIENDA);
        var pedido = editor.findEntity("Pedido").orElseThrow();
        var first = pedido.variation(1);
        first.addAttribute("local", "String", false);
        pedido.addAttribute("shared", "String", false).renameAttribute("cuponDescuento", "cupon");
        assertTrue(first.findAttribute("shared").isPresent());
        assertTrue(pedido.findAttribute("local").orElseThrow().optional());
        var output = temp.resolve("edited.uschema").toString();
        editor.save(output);
        var reloaded = USchemaEditor.open(output).findEntity("Pedido").orElseThrow();
        assertTrue(reloaded.variation(1).findAttribute("local").isPresent());
        assertTrue(reloaded.variation(2).findAttribute("local").isEmpty());
        assertTrue(reloaded.variation(2).findAttribute("cupon").isPresent());
        assertFalse(reloaded.findAttribute("shared").orElseThrow().optional());
    }

    @Test
    void collisionInSecondVariationLeavesFirstUntouched() {
        var pedido = USchemaEditor.open(TIENDA).findEntity("Pedido").orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> pedido.renameAttribute("fecha", "cuponDescuento"));
        assertThrows(IllegalArgumentException.class, () -> pedido.addAttribute("cuponDescuento", "String", true));
        assertTrue(pedido.variation(1).findAttribute("fecha").isPresent());
        assertTrue(pedido.variation(1).findAttribute("cuponDescuento").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> pedido.removeAttribute("unknown"));
    }

    @Test
    void renamePreservesKeyAndReferenceLinksAndRemovalProtectsThem(@TempDir Path temp) {
        var editor = USchemaEditor.open(TIENDA);
        var pedido = editor.findEntity("Pedido").orElseThrow();
        pedido.renameAttribute("id", "numero").renameAttribute("clienteId", "codigoCliente");
        assertThrows(IllegalStateException.class, () -> pedido.removeAttribute("numero"));
        assertThrows(IllegalStateException.class, () -> pedido.removeAttribute("codigoCliente"));
        var output = temp.resolve("linked.xmi");
        editor.save(output);
        for (var variation : USchemaLoader.load(output).findEntity("Pedido").orElseThrow().getVariations()) {
            assertEquals(List.of("numero"), variation.getKeys().getFirst().attributeNames());
            assertEquals(List.of("codigoCliente"), variation.getReferences().getFirst().backingAttributes());
        }
    }

    @Test
    void rejectsAmbiguousEditsAndUsesExactCase() {
        var source = USchemaLoader.load(TIENDA);
        var variation = source.findEntity("Cliente").orElseThrow().getVariations().getFirst().unwrap();
        var duplicate = es.um.uschema.USchema.USchemaFactory.eINSTANCE.createAttribute();
        duplicate.setName("nombre");
        variation.getFeatures().add(duplicate);
        var cliente = USchemaEditor.from(source).findEntity("Cliente").orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> cliente.removeAttribute("nombre"));
        assertThrows(IllegalArgumentException.class, () -> cliente.renameAttribute("nombre", "otro"));
        cliente.addAttribute("EMAIL", "String");
        assertThrows(IllegalArgumentException.class, () -> cliente.removeAttribute("Email"));
        cliente.removeAttribute("EMAIL");
        assertTrue(cliente.findAttribute("email").isPresent());
        cliente.addAttribute("codigo", "String");
        assertFalse(cliente.findAttribute("codigo").orElseThrow().optional());
    }

    @Test
    void repeatedIdsCannotSilentlySelectOneVariation() {
        var editor = USchemaEditor.create("Test");
        editor.addEntity("Item").addVariation(1);
        var item = editor.findEntity("Item").orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> item.variation(1));
        assertThrows(IllegalArgumentException.class, () -> item.variation(2));
        item.addAttribute("value", "String", false);
        assertFalse(item.findAttribute("value").orElseThrow().optional());
    }
}

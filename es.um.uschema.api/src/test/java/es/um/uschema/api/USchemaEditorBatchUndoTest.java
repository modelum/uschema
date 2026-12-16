package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class USchemaEditorBatchUndoTest {
    private static final Path TIENDA = Path.of("examples/schemas/tienda.xmi");

    @Test
    void rollbackRevertsPriorAdditionAfterFailedKeyAttributeRemovalWhilePreservingEarlierEdits() {
        var editor = USchemaEditor.open(TIENDA);
        editor.findEntity("Cliente").orElseThrow().addAttribute("prior", "String", true);

        assertFalse(editor.inBatch());
        editor.begin();
        assertTrue(editor.inBatch());

        var cliente = editor.findEntity("Cliente").orElseThrow();
        cliente.addAttribute("temporal", "String", true);
        editor.addEntity("Borrador").addAttribute("codigo", "String");
        assertTrue(cliente.findAttribute("temporal").isPresent());
        assertTrue(editor.findEntity("Borrador").isPresent());

        assertThrows(IllegalStateException.class, () -> cliente.removeAttribute("id"));

        editor.rollback();
        assertFalse(editor.inBatch());

        // Stale handle obtained before rollback must reject further edits instead of mutating a detached model.
        assertThrows(IllegalStateException.class, () -> cliente.getName());

        var restoredCliente = editor.findEntity("Cliente").orElseThrow();
        assertTrue(restoredCliente.findAttribute("prior").isPresent());
        assertTrue(restoredCliente.findAttribute("id").isPresent());
        assertTrue(restoredCliente.findAttribute("temporal").isEmpty());
        assertTrue(editor.findEntity("Borrador").isEmpty());
        assertTrue(editor.snapshot().findEntity("Cliente").orElseThrow().findAttribute("prior").isPresent());
        assertTrue(editor.snapshot().findEntity("Cliente").orElseThrow().findAttribute("temporal").isEmpty());
        assertTrue(editor.validate().isEmpty());
    }

    @Test
    void batchAutomaticallyRollsBackOnFailureWithoutLosingPriorEdits(@TempDir Path temp) {
        var editor = USchemaEditor.open(TIENDA);
        editor.findEntity("Cliente").orElseThrow().addAttribute("fidelidad", "Integer", true);

        assertThrows(IllegalStateException.class, () -> editor.batch(e -> {
            e.rename("TiendaTemporal");
            var cliente = e.findEntity("Cliente").orElseThrow();
            cliente.addAttribute("descartado", "String", false);
            cliente.removeAttribute("id");
        }));

        assertFalse(editor.inBatch());
        assertEquals("Tienda", editor.getName());
        var cliente = editor.findEntity("Cliente").orElseThrow();
        assertTrue(cliente.findAttribute("fidelidad").isPresent());
        assertTrue(cliente.findAttribute("id").isPresent());
        assertTrue(cliente.findAttribute("descartado").isEmpty());

        var output = temp.resolve("restored.xmi");
        editor.save(output);
        var reloaded = USchemaLoader.load(output).findEntity("Cliente").orElseThrow();
        assertTrue(reloaded.findAttribute("fidelidad").isPresent());
        assertTrue(reloaded.findAttribute("descartado").isEmpty());
    }

    @Test
    void commitAndBatchKeepAllChangesOnNormalCompletion() {
        var editor = USchemaEditor.create("Comercio");
        editor.addEntity("Cliente").addAttribute("id", "Long").addKey("pk", "id");

        editor.begin()
                .findEntity("Cliente").orElseThrow()
                .addAttribute("nombre", "String")
                .addAttribute("activo", "Boolean");
        editor.commit();

        editor.batch(e -> e.addEntity("Pedido").addAttribute("numero", "Long"));

        assertFalse(editor.inBatch());
        var cliente = editor.findEntity("Cliente").orElseThrow();
        assertTrue(cliente.findAttribute("nombre").isPresent());
        assertTrue(cliente.findAttribute("activo").isPresent());
        assertTrue(editor.findEntity("Pedido").orElseThrow().findAttribute("numero").isPresent());
        assertTrue(editor.validate().isEmpty());
    }

    @Test
    void nestedGroupsSupportInnerAndOuterRollback() {
        var editor = USchemaEditor.create("Catalogo");
        editor.addEntity("Producto").addAttribute("sku", "String").addKey("pk", "sku");

        // Inner rollback keeps outer group changes.
        editor.begin();
        editor.findEntity("Producto").orElseThrow().addAttribute("nombre", "String");
        editor.begin();
        editor.findEntity("Producto").orElseThrow().addAttribute("temporal", "String");
        editor.rollback();
        assertTrue(editor.inBatch());
        assertTrue(editor.findEntity("Producto").orElseThrow().findAttribute("nombre").isPresent());
        assertTrue(editor.findEntity("Producto").orElseThrow().findAttribute("temporal").isEmpty());
        editor.commit();
        assertFalse(editor.inBatch());
        assertTrue(editor.findEntity("Producto").orElseThrow().findAttribute("nombre").isPresent());

        // Outer rollback reverts inner committed changes too, while preserving edits before outer begin().
        editor.begin();
        editor.findEntity("Producto").orElseThrow().addAttribute("precio", "Double");
        editor.begin();
        editor.addEntity("Categoria").addAttribute("titulo", "String");
        editor.commit();
        assertTrue(editor.inBatch());
        assertTrue(editor.findEntity("Categoria").isPresent());

        editor.rollback();
        assertFalse(editor.inBatch());
        var producto = editor.findEntity("Producto").orElseThrow();
        assertTrue(producto.findAttribute("nombre").isPresent());
        assertTrue(producto.findAttribute("precio").isEmpty());
        assertTrue(editor.findEntity("Categoria").isEmpty());
    }

    @Test
    void commitAndRollbackWithoutActiveGroupThrowIllegalStateException() {
        var editor = USchemaEditor.create("Vacio");
        assertFalse(editor.inBatch());
        assertThrows(IllegalStateException.class, editor::commit);
        assertThrows(IllegalStateException.class, editor::rollback);

        editor.begin().commit();
        assertThrows(IllegalStateException.class, editor::commit);
        assertThrows(IllegalStateException.class, editor::rollback);
    }
}

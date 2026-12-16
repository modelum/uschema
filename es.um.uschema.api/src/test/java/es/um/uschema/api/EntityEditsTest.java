package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EntityEditsTest {
    private static final Path TIENDA = Path.of("examples/schemas/tienda.xmi");

    @Test
    void createsEditableEntitiesAndPersistsSchemaNameAndRoot(@TempDir Path temp) {
        var editor = USchemaEditor.create("Catalogo");
        var product = editor.addEntity("Producto");
        assertFalse(product.isRoot());
        product.setRoot(true).addAttribute("sku", "String");
        editor.rename("Tienda").renameEntity("producto", "Articulo");
        assertEquals("Tienda", editor.getName());
        assertEquals("Articulo", product.getName());
        assertTrue(editor.findEntity("Producto").isEmpty());
        assertTrue(product.variation(1).findAttribute("sku").isPresent());
        var path = temp.resolve("schema.uschema");
        editor.save(path);
        var saved = USchemaEditor.open(path);
        assertEquals("Tienda", saved.getName());
        var article = saved.findEntity("ARTICULO").orElseThrow();
        assertTrue(article.isRoot());
        assertTrue(article.findAttribute("sku").isPresent());
        article.variation(1).setRoot(false);
        assertTrue(saved.snapshot().getRootEntities().isEmpty());
    }

    @Test
    void invalidNamesAndCollisionsFailWithoutRenaming() {
        assertThrows(IllegalArgumentException.class, () -> USchemaEditor.create(" "));
        var editor = USchemaEditor.create("Test");
        var first = editor.addEntity("First");
        editor.addEntity("Other");
        assertThrows(IllegalArgumentException.class, () -> editor.rename(null));
        assertThrows(IllegalArgumentException.class, () -> editor.addEntity(" "));
        assertThrows(IllegalArgumentException.class, () -> editor.addEntity("FIRST"));
        assertThrows(IllegalArgumentException.class, () -> editor.renameEntity("First", "other"));
        assertThrows(IllegalArgumentException.class, () -> editor.renameEntity("First", ""));
        assertThrows(IllegalArgumentException.class, () -> editor.removeEntity("unknown"));
        assertEquals("Test", editor.getName());
        assertEquals("First", first.getName());
        editor.renameEntity("First", "FIRST");
        assertEquals("FIRST", first.getName());
        assertEquals(2, editor.snapshot().getEntities().size());
    }

    @Test
    void renamesPreserveReferencesAggregationAndInheritance(@TempDir Path temp) {
        var editor = USchemaEditor.open(TIENDA);
        editor.renameEntity("Cliente", "Usuario").renameEntity("Direccion", "Domicilio");
        var path = temp.resolve("renamed.xmi");
        editor.save(path);
        var saved = USchemaLoader.load(path);
        var order = saved.findEntity("Pedido").orElseThrow();
        assertTrue(order.getReferences().stream().anyMatch(r -> r.targetEntity().equals("Usuario")));
        assertEquals(List.of("Domicilio"), order.getAggregates().getFirst().targetEntities());
        assertEquals("Usuario", saved.findEntity("ClienteVIP").orElseThrow().getParents().getFirst().getName());
    }

    @Test
    void refusesToBreakLinksButAllowsDeletionAfterRemovingDependents() {
        var editor = USchemaEditor.open(TIENDA);
        assertThrows(IllegalStateException.class, () -> editor.removeEntity("Producto"));
        assertThrows(IllegalStateException.class, () -> editor.removeEntity("Direccion"));
        editor.removeEntity("Pedido");
        assertThrows(IllegalStateException.class, () -> editor.removeEntity("Cliente"));
        assertEquals(4, editor.snapshot().getEntities().size());
        editor.removeEntity("ClienteVIP").removeEntity("Cliente").removeEntity("Direccion").removeEntity("Producto");
        assertTrue(editor.snapshot().getEntities().isEmpty());
    }

    @Test
    void staleSelectionsCannotEditAReplacementWithTheSameName() {
        var editor = USchemaEditor.create("Example");
        var entity = editor.addEntity("E");
        var variation = entity.variation(1);
        editor.removeEntity("e");
        var replacement = editor.addEntity("E");
        assertThrows(IllegalStateException.class, () -> entity.setRoot(true));
        assertThrows(IllegalStateException.class, entity::getAttributes);
        assertThrows(IllegalStateException.class, () -> variation.addAttribute("test", "String"));
        assertFalse(replacement.isRoot());
        assertTrue(replacement.getAttributes().isEmpty());
    }
}

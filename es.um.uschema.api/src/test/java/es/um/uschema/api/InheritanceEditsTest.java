package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InheritanceEditsTest {
    private static List<String> parents(SchemaView schema, String child) {
        return schema.findEntity(child).orElseThrow().getParents().stream()
                .map(SchemaTypeView::getName).toList();
    }

    @Test
    void multipleParentsUpdateEffectiveAttributesAndKeysAcrossReload(@TempDir Path temp) {
        var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
        var vip = editor.findEntity("ClienteVIP").orElseThrow();
        var original = editor.snapshot();
        vip.addParent("pedido").addParent("Pedido");
        var both = editor.snapshot();
        assertEquals(List.of("Cliente", "Pedido"), parents(both, "ClienteVIP"));
        assertTrue(both.findEntity("ClienteVIP").orElseThrow().findEffectiveAttribute("fecha").isPresent());
        assertEquals(List.of("Cliente"), parents(original, "ClienteVIP"));

        vip.variation(1).removeParent("Cliente");
        var onlyPedido = editor.snapshot().findEntity("ClienteVIP").orElseThrow();
        assertTrue(onlyPedido.findEffectiveAttribute("email").isEmpty());
        assertEquals(List.of("pk_pedido"), onlyPedido.getEffectiveKeys().stream()
                .map(k -> k.name().orElseThrow()).toList());

        vip.setParents("Pedido", "Cliente");
        var output = temp.resolve("vip.xmi");
        editor.save(output);
        var saved = USchemaLoader.load(output);
        assertEquals(List.of("Pedido", "Cliente"), parents(saved, "ClienteVIP"));
        var reloaded = saved.findEntity("ClienteVIP").orElseThrow();
        assertTrue(reloaded.findEffectiveAttribute("email").isPresent());
        assertEquals(List.of("pk_pedido", "pk_cliente"), reloaded.getEffectiveKeys().stream()
                .map(k -> k.name().orElseThrow()).toList());

        vip.setParents();
        assertTrue(editor.snapshot().findEntity("ClienteVIP").orElseThrow().getEffectiveKeys().isEmpty());
    }

    @Test
    void rejectsCyclesAndUnknownParentsWithoutPartialUpdates() {
        var editor = USchemaEditor.create("Graph");
        var base = editor.addEntity("Base");
        editor.addEntity("Left").addParent("Base");
        editor.addEntity("Right").addParent("Base");
        var leaf = editor.addEntity("Leaf").setParents("Left", "Right");
        assertThrows(IllegalArgumentException.class, () -> leaf.addParent("leaf"));
        assertThrows(IllegalArgumentException.class, () -> base.addParent("Leaf"));
        assertThrows(IllegalArgumentException.class, () -> leaf.setParents("Base", "Missing"));
        assertThrows(IllegalArgumentException.class, () -> leaf.setParents("Base", "Leaf"));
        assertEquals(List.of("Left", "Right"), parents(editor.snapshot(), "Leaf"));
        assertTrue(parents(editor.snapshot(), "Base").isEmpty());
    }

    @Test
    void parentLinksProtectDeletionAndFollowRenames() {
        var editor = USchemaEditor.create("Graph");
        editor.addEntity("Parent");
        var child = editor.addEntity("Child").addParent("Parent");
        editor.renameEntity("Parent", "Renamed");
        assertEquals(List.of("Renamed"), parents(editor.snapshot(), "Child"));
        assertThrows(IllegalStateException.class, () -> editor.removeEntity("Renamed"));
        child.removeParent("Renamed");
        editor.removeEntity("Renamed").removeEntity("Child");
        assertThrows(IllegalStateException.class, () -> child.setParents());
    }
}

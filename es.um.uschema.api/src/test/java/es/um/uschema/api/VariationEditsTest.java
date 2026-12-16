package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VariationEditsTest {
    @Test
    void liveEntityEditsIncludeNewVariationsAndPersistMetadata(@TempDir Path temp) {
        var editor = USchemaEditor.create("Shop");
        var item = editor.addEntity("Item");
        var another = editor.findEntity("Item").orElseThrow();
        var second = item.addVariation(2).addAttribute("note", "String");
        another.addAttribute("code", "Long").setCount(3).setTimestamps(10, 20);
        second.setCount(5_000_000_000L).setTimestamps(30, 40);
        assertTrue(item.findAttribute("note").orElseThrow().optional());
        assertFalse(second.findAttribute("code").orElseThrow().optional());
        var path = temp.resolve("shop.xmi");
        editor.save(path);
        var reloaded = USchemaLoader.load(path).findEntity("Item").orElseThrow();
        var first = reloaded.findVariation(1).orElseThrow();
        var last = reloaded.findVariation(2).orElseThrow();
        assertTrue(first.findAttribute("note").isEmpty());
        assertEquals(3, first.getCount());
        assertEquals(10, first.getFirstTimestamp());
        assertEquals(20, first.getLastTimestamp());
        assertEquals(5_000_000_000L, last.getCount());
        assertEquals(30, last.getFirstTimestamp());
        assertEquals(40, last.getLastTimestamp());
    }

    @Test
    void repeatedIdsRequirePositionAndSelectionTracksObjectAcrossRemoval() {
        var editor = USchemaEditor.create("Shop");
        var item = editor.addEntity("Item");
        var original = item.variation(1);
        item.addVariation(1);
        assertThrows(IllegalArgumentException.class, () -> item.variation(1));
        assertThrows(IllegalArgumentException.class, () -> item.removeVariation(1));
        var second = item.variationAt(1).setCount(17);
        item.removeVariationAt(0);
        second.addAttribute("retained", "String");
        assertTrue(item.variation(1).findAttribute("retained").isPresent());
        assertEquals(17, editor.snapshot().findEntity("Item").orElseThrow()
                .findVariation(1).orElseThrow().getCount());
        assertThrows(IllegalStateException.class, () -> original.setCount(9));
        assertThrows(IllegalStateException.class, () -> original.addAttribute("lost", "String"));
        assertThrows(IndexOutOfBoundsException.class, () -> item.removeVariationAt(1));
    }

    @Test
    void rejectsRemovalOfAggregateTargetEvenWhenIdIsRepeated() {
        var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
        var address = editor.findEntity("Direccion").orElseThrow();
        address.addVariation(1);
        assertThrows(IllegalStateException.class, () -> address.removeVariationAt(0));
        address.removeVariationAt(1);
        assertThrows(IllegalStateException.class, () -> address.removeVariation(1));
        assertTrue(editor.validate().isEmpty());
    }

    @Test
    void invalidMetadataLeavesOldValuesAndEmptyEntityCanBeRepopulated() {
        var editor = USchemaEditor.create("Shop");
        var item = editor.addEntity("Item");
        item.setCount(2).setTimestamps(7, 9);
        assertThrows(IllegalArgumentException.class, () -> item.setCount(-1));
        assertThrows(IllegalArgumentException.class, () -> item.setTimestamps(10, 8));
        var saved = editor.snapshot().findEntity("Item").orElseThrow().findVariation(1).orElseThrow();
        assertEquals(2, saved.getCount());
        assertEquals(7, saved.getFirstTimestamp());
        assertEquals(9, saved.getLastTimestamp());
        var old = item.variation(1);
        item.removeVariation(1);
        assertTrue(item.getAttributes().isEmpty());
        assertThrows(IllegalStateException.class, () -> item.setCount(0));
        item.addVariation(1).setCount(0);
        assertThrows(IllegalStateException.class, old::getAttributes);
    }
}

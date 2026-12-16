package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FeatureEditsTest {
    @TempDir Path temp;

    private USchemaEditor reload(USchemaEditor editor) {
        assertTrue(editor.validate().isEmpty(), () -> editor.validate().toString());
        var path = temp.resolve("edited.xmi");
        editor.save(path);
        return USchemaEditor.open(path);
    }

    private EntityView view(USchemaEditor editor, String name) {
        return editor.snapshot().findEntity(name).orElseThrow();
    }

    @Test
    void updatesCompositeKeyWithoutStealingOrLeavingAttributes() {
        var editor = USchemaEditor.create("S");
        var item = editor.addEntity("Item").addAttribute("a", "Long").addAttribute("b", "String")
                .addAttribute("c", "Long").addKey("pk", "a", "b");
        assertThrows(IllegalStateException.class, () -> item.addKey("other", "a"));
        assertThrows(IllegalArgumentException.class, () -> item.setKey("pk", "c", "c"));
        assertEquals(List.of("a", "b"), view(editor, "Item").getKeys().getFirst().attributeNames());
        item.setKey("pk", "c", "a").removeAttribute("b");
        assertEquals(List.of("c", "a"), view(reload(editor), "Item").getKeys().getFirst().attributeNames());
        item.removeKey("pk").removeAttribute("a").removeAttribute("c");
        assertTrue(view(reload(editor), "Item").getKeys().isEmpty());
    }

    @Test
    void managesReferenceBindingsAndCleansUpInboundOpposites() {
        var editor = USchemaEditor.open("examples/schemas/red_social.xmi");
        var author = editor.findEntity("Usuario").orElseThrow();
        var post = editor.findEntity("Publicacion").orElseThrow();
        post.addAttribute("autorId", "String")
                .addReference("autor", "Usuario", 0, 1)
                .setReferenceAttributes("autor", "autorId")
                .setReferenceFeaturedBy("autor", "SIGUE")
                .setReferenceOpposite("autor", "publica")
                .setReference("autor", "Usuario", 1, 1);
        assertThrows(IllegalStateException.class, () -> post.setReference("autor", "Publicacion", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> post.setReferenceFeaturedBy("autor", "missing"));
        var saved = reload(editor);
        var ref = view(saved, "Publicacion").getReferences().getFirst();
        assertEquals("publica", ref.oppositeName().orElseThrow());
        assertEquals(List.of("autorId"), ref.backingAttributes());
        assertEquals(List.of("SIGUE"), ref.featuredByRelationshipTypes());
        assertEquals(new Cardinality(1, 1), ref.cardinality());
        author.removeReference("publica");
        assertTrue(view(reload(editor), "Publicacion").getReferences().getFirst().oppositeName().isEmpty());
        post.removeReference("autor").removeAttribute("autorId");
        assertTrue(view(reload(editor), "Publicacion").getReferences().isEmpty());
    }

    @Test
    void rejectsConflictingInferredOppositeWithoutLosingFirstBinding() {
        var editor = USchemaEditor.create("S");
        var a = editor.addEntity("A");
        var b = editor.addEntity("B");
        b.addReference("back", "A", 0, -1);
        a.addReference("primary", "B", 1, 1).addReference("secondary", "B", 0, 1)
                .setReferenceOpposite("primary", "back");
        assertThrows(IllegalStateException.class, () -> a.setReferenceOpposite("secondary", "back"));
        assertEquals("primary", view(reload(editor), "B").getReferences().getFirst().oppositeName().orElseThrow());
    }

    @Test
    void changesTargetAfterUnlinkingOpposite() {
        var editor = USchemaEditor.create("S");
        var a = editor.addEntity("A");
        var b = editor.addEntity("B");
        a.addReference("toB", "B", 1, 1);
        b.addReference("back", "A", 0, -1).setReferenceOpposite("back", "toB");
        a.clearReferenceOpposite("toB").setReference("toB", "A", 0, 1);
        var result = reload(editor);
        assertEquals("A", view(result, "A").getReferences().getFirst().targetEntity());
        assertTrue(view(result, "B").getReferences().getFirst().oppositeName().isEmpty());
    }

    @Test
    void targetsSpecificVariationsAndRejectsBadBoundsAndMissingTargets() {
        var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
        var vip = editor.findEntity("ClienteVIP").orElseThrow();
        vip.addAggregate("historial", "Pedido", 0, -1);
        assertEquals(2, view(editor, "ClienteVIP").getAggregates().getFirst().targetVariations().size());
        var target = new VariationRef("Pedido", 2);
        vip.setAggregate("historial", new Cardinality(1, 3), true, target);
        assertThrows(IllegalArgumentException.class, () -> vip.setAggregate("historial", "Pedido", 3, 1));
        assertThrows(IllegalArgumentException.class, () -> vip.setAggregate("historial",
                new Cardinality(1, 1), false, new VariationRef("Pedido", 99)));
        var aggr = view(reload(editor), "ClienteVIP").getAggregates().getFirst();
        assertEquals(List.of(target), aggr.targetVariations());
        assertEquals(new Cardinality(1, 3), aggr.cardinality());
        assertTrue(aggr.optional());
        vip.removeAggregate("historial");
        assertTrue(view(reload(editor), "ClienteVIP").getAggregates().isEmpty());
    }

    @Test
    void validatesAllVariationsBeforeBindingOrAddingAnything() {
        var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
        var order = editor.findEntity("Pedido").orElseThrow();
        order.variation(1).addAttribute("local", "String");
        assertThrows(IllegalArgumentException.class, () -> order.addKey("other", "local"));
        assertThrows(IllegalArgumentException.class, () -> order.setReferenceAttributes("cliente", "local"));
        order.variation(1).removeAttribute("local");
        order.variation(2).addReference("extra", "Cliente", 1, 1);
        assertThrows(IllegalArgumentException.class, () -> order.addReference("extra", "Cliente", 1, 1));
        var result = view(reload(editor), "Pedido");
        assertEquals(List.of(2), result.getReferences().stream().filter(r -> r.name().equals("extra"))
                .findFirst().orElseThrow().variationIds());
        assertEquals(List.of("clienteId"), result.getReferences().stream().filter(r -> r.name().equals("cliente"))
                .findFirst().orElseThrow().backingAttributes());
    }
    @Test
    void repeatedOppositesRoundTripInBothDirectionsAndClearTogether() {
        for (String query : List.of("back", "BACK")) {
            var editor = USchemaEditor.create("S");
            var a = editor.addEntity("A");
            var b = editor.addEntity("B");
            b.addVariation(2);
            b.addReference("back", "A", 0, -1);
            a.addReference("toB", "B", 1, 1).setReferenceOpposite("toB", query);
            var copy = reload(editor);
            assertEquals("back", copy.entity("A").references().getFirst().oppositeName().orElseThrow());
            for (int id : List.of(1, 2)) {
                assertEquals("toB", copy.entity("B").variation(id).references().getFirst().oppositeName().orElseThrow());
            }
            copy.entity("A").clearReferenceOpposite("toB");
            assertTrue(copy.entity("B").references().getFirst().oppositeName().isEmpty());
            copy.entity("B").setReferenceOpposite("back", "TOB");
            assertEquals("back", reload(copy).entity("A").references().getFirst().oppositeName().orElseThrow());
        }
    }

    @Test
    void rejectsAmbiguousSpellingsAndManyToManyWithoutPartialLinks() {
        var editor = USchemaEditor.create("S");
        var a = editor.addEntity("A");
        var b = editor.addEntity("B");
        a.addVariation(2);
        a.addReference("toB", "B", 1, 1);
        b.addVariation(2);
        b.addReference("back", "A", 0, -1);
        assertThrows(IllegalArgumentException.class, () -> a.setReferenceOpposite("toB", "back"));
        assertTrue(a.references().getFirst().oppositeName().isEmpty());
        assertTrue(b.references().getFirst().oppositeName().isEmpty());
        b.variation(2).addReference("BACK", "A", 1, 1);
        assertThrows(IllegalArgumentException.class, () -> a.setReferenceOpposite("toB", "Back"));
        a.setReferenceOpposite("toB", "BACK");
        assertEquals("BACK", reload(editor).entity("A").references().getFirst().oppositeName().orElseThrow());
    }
}

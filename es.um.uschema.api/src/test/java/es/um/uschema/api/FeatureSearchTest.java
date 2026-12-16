package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class FeatureSearchTest {
    @Test
    void searchesConsolidatedFeaturesAndReturnsLiveSelectionsInOrder() {
        var editor = USchemaEditor.open("examples/schemas/tienda.xmi");
        var view = editor.snapshot();
        assertEquals(List.of("Cliente", "Producto"), view.entitiesWithFeature("NOMBRE").stream()
                .map(EntityView::getName).toList());
        assertEquals(3, editor.entitiesWithEffectiveAttribute("nombre").size());
        assertEquals(3, view.entitiesWithEffectiveAttribute("nombre").size());
        assertEquals(2, view.entitiesWithAttribute("nombre").size());
        assertEquals(1, editor.entitiesWithKey("PK_PEDIDO").size());
        assertEquals(1, view.entitiesWithKey("pk_pedido").size());
        assertEquals(1, editor.entitiesWithFeature("pk_pedido").size());
        assertEquals(1, view.entitiesWithReference("PRODUCTOS").size());
        assertEquals(1, editor.entitiesWithReference("productos").size());
        assertEquals(1, editor.entitiesWithAggregate("direccionEnvio").size());
        assertEquals(1, view.entitiesWithAggregate("direccionEnvio").size());
        assertEquals(1, view.entitiesWithAttribute(a -> a.optional() && a.name().equals("email")).size());
        assertEquals(1, editor.entitiesWithAttribute(a -> a.name().equals("total")).size());
        assertEquals(1, view.entitiesWithReference(r -> r.targetEntity().equals("Producto")).size());
        assertEquals(1, editor.entitiesWithReference(r -> r.targetEntity().equals("Producto")).size());
        assertTrue(editor.entitiesWithFeature("ClienteVIP").isEmpty());
        assertTrue(view.entitiesWithFeature("nom").isEmpty());
        assertTrue(editor.entitiesWithFeature(" ").isEmpty());
        var matches = editor.entitiesWithAttribute("nombre");
        assertThrows(UnsupportedOperationException.class, matches::clear);
        editor.batch(e -> matches.forEach(m -> m.renameAttribute("nombre", "denominacion")));
        assertTrue(editor.entitiesWithAttribute("nombre").isEmpty());
        assertEquals(2, view.entitiesWithAttribute("nombre").size());
        assertTrue(editor.entity("cliente").findAttribute("denominacion").isPresent());
        assertThrows(IllegalArgumentException.class, () -> editor.entity("Unknown"));
    }

    @Test
    void ambiguityIsResolvedPerEntity() {
        var editor = USchemaEditor.create("S");
        editor.addEntity("A").addAttribute("email", "String").addAttribute("EMAIL", "String");
        editor.addEntity("B").addAttribute("email", "String").addKey(null, "email");
        assertEquals(2, editor.entitiesWithFeature("EMAIL").size());
        assertEquals("B", editor.entitiesWithFeature("Email").getFirst().getName());
        assertEquals(1, editor.entitiesWithAttribute("Email").size());
        assertTrue(editor.entitiesWithKey("email").isEmpty());
    }
}

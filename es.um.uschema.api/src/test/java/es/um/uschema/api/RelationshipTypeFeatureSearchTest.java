package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class RelationshipTypeFeatureSearchTest {

    @Test
    void selectsRelationshipTypeOrRejectsMissingAndBlankNames() {
        var editor = USchemaEditor.create("Social");
        var sigue = editor.addRelationshipType("Sigue").addAttribute("desde", "String");

        var selectedExact = editor.relationshipType("Sigue");
        var selectedCi = editor.relationshipType("sigue");
        assertEquals("Sigue", selectedExact.getName());
        assertEquals("Sigue", selectedCi.getName());

        sigue.addAttribute("peso", "Double", true);
        assertTrue(selectedCi.findAttribute("peso").isPresent());

        assertThrows(IllegalArgumentException.class, () -> editor.relationshipType("Unknown"));
        assertThrows(IllegalArgumentException.class, () -> editor.relationshipType(" "));
        assertThrows(IllegalArgumentException.class, () -> editor.relationshipType(""));
        assertThrows(IllegalArgumentException.class, () -> editor.relationshipType(null));
    }

    @Test
    void searchesRelationshipTypeFeaturesAndTextsOnViewAndEditor() {
        var editor = USchemaEditor.create("SocialGraph");
        var usuario = editor.addEntity("Usuario").addAttribute("id", "Long");
        var grupo = editor.addEntity("Grupo").addAttribute("nombre", "String");

        var interaccion = editor.addRelationshipType("Interaccion")
                .addAttribute("fecha", "String")
                .addKey("pk_interaccion", "fecha");

        var sigue = editor.addRelationshipType("Sigue")
                .addParent("Interaccion")
                .addAttribute("peso", "Double", true)
                .addKey("pk_sigue", "peso")
                .addReference("origen", "Usuario", 1, 1)
                .addAggregate("etiqueta", "Grupo", 0, 1);
        sigue.addVariation(2)
                .addAttribute("peso", "Double", false)
                .addAttribute("canal", "String", true);

        var reacciona = editor.addRelationshipType("Reacciona")
                .addParent("Interaccion")
                .addAttribute("tipo", "String")
                .addAttribute("peso", "Integer", false)
                .addReference("autor", "Usuario", 1, 1);

        var view = editor.snapshot();

        // Declaration order, no duplicates across variations, immutable results
        assertEquals(List.of("Sigue", "Reacciona"),
                view.relationshipTypesWithFeature("PESO").stream().map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Sigue", "Reacciona"),
                editor.relationshipTypesWithAttribute("peso").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        // Effective attributes include inherited attributes on subtypes
        assertEquals(List.of("Interaccion", "Sigue", "Reacciona"),
                view.relationshipTypesWithEffectiveAttribute("FECHA").stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Interaccion", "Sigue", "Reacciona"),
                editor.relationshipTypesWithEffectiveAttribute("fecha").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Interaccion"),
                view.relationshipTypesWithAttribute("fecha").stream().map(RelationshipTypeView::getName).toList());

        // Keys, references, aggregates
        assertEquals(List.of("Sigue"),
                view.relationshipTypesWithKey("PK_SIGUE").stream().map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Sigue"),
                editor.relationshipTypesWithKey("pk_sigue").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Sigue"),
                editor.relationshipTypesWithFeature("pk_sigue").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        assertEquals(List.of("Sigue"),
                view.relationshipTypesWithReference("ORIGEN").stream().map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Reacciona"),
                editor.relationshipTypesWithReference("autor").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        assertEquals(List.of("Sigue"),
                view.relationshipTypesWithAggregate("ETIQUETA").stream().map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Sigue"),
                editor.relationshipTypesWithAggregate("etiqueta").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        // Predicates
        assertEquals(List.of("Sigue"),
                view.relationshipTypesWithAttribute(a -> a.optional() && a.name().equals("peso")).stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Reacciona"),
                editor.relationshipTypesWithAttribute(a -> !a.optional() && a.name().equals("peso")).stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Sigue", "Reacciona"),
                view.relationshipTypesWithReference(r -> r.targetEntity().equals("Usuario")).stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Sigue", "Reacciona"),
                editor.relationshipTypesWithReference(r -> r.targetEntity().equals("Usuario")).stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        // Text searches
        assertEquals(List.of("Interaccion"),
                view.searchRelationshipTypes(" inter ").stream().map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Reacciona"),
                editor.searchRelationshipTypes("reac").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Sigue"),
                view.searchRelationshipTypesByNameOrFeature("can").stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Sigue"),
                editor.searchRelationshipTypesByNameOrFeature("etiqu").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Sigue", "Reacciona"),
                editor.searchRelationshipTypesByNameOrFeature("pes").stream()
                        .map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        // Empty / non-matching / immutable
        assertTrue(editor.relationshipTypesWithFeature("Sigue").isEmpty());
        assertTrue(view.relationshipTypesWithFeature("pes").isEmpty());
        assertTrue(editor.relationshipTypesWithFeature(" ").isEmpty());
        assertTrue(view.searchRelationshipTypes(" ").isEmpty());
        assertTrue(editor.searchRelationshipTypesByNameOrFeature(null).isEmpty());

        var matches = editor.relationshipTypesWithAttribute("peso");
        assertThrows(UnsupportedOperationException.class, matches::clear);

        // Live batch edit via selections
        editor.batch(e -> e.relationshipTypesWithAttribute("peso")
                .forEach(rt -> rt.renameAttribute("peso", "relevancia")));
        assertTrue(editor.relationshipTypesWithAttribute("peso").isEmpty());
        assertEquals(2, editor.relationshipTypesWithAttribute("relevancia").size());
        assertEquals(2, view.relationshipTypesWithAttribute("peso").size());
        assertTrue(editor.relationshipType("sigue").findAttribute("relevancia").isPresent());
        assertEquals("Usuario", usuario.getName());
        assertEquals("Grupo", grupo.getName());
        assertEquals("Interaccion", interaccion.getName());
        assertEquals("Reacciona", reacciona.getName());
    }

    @Test
    void ambiguityAndExactFirstAreResolvedPerRelationshipType() {
        var editor = USchemaEditor.create("S");
        editor.addRelationshipType("A")
                .addAttribute("email", "String")
                .addAttribute("EMAIL", "String");
        editor.addRelationshipType("B")
                .addAttribute("email", "String")
                .addKey(null, "email");

        assertEquals(2, editor.relationshipTypesWithFeature("EMAIL").size());
        assertEquals("B", editor.relationshipTypesWithFeature("Email").getFirst().getName());
        assertEquals(1, editor.relationshipTypesWithAttribute("Email").size());
        assertTrue(editor.relationshipTypesWithKey("email").isEmpty());

        var view = editor.snapshot();
        assertEquals(2, view.relationshipTypesWithFeature("EMAIL").size());
        assertEquals("B", view.relationshipTypesWithFeature("Email").getFirst().getName());
        assertEquals(1, view.relationshipTypesWithAttribute("Email").size());
        assertTrue(view.relationshipTypesWithKey("email").isEmpty());
    }
}

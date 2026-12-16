package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class USchemaEditorRelationshipTypeTest {
    private static final Path RED_SOCIAL = Path.of("examples/schemas/red_social.xmi");

    @Test
    void createsListsFindsRenamesAndRemovesRelationshipTypes(@TempDir Path temp) {
        var editor = USchemaEditor.create("Social");
        var follows = editor.addRelationshipType("Sigue");
        var likes = editor.addRelationshipType("LeGusta");
        assertEquals(List.of("Sigue", "LeGusta"),
                editor.relationshipTypes().stream().map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        follows.addAttribute("desde", "String");
        editor.renameRelationshipType("sigue", "Follows");
        assertEquals("Follows", follows.getName());
        assertTrue(editor.findRelationshipType("Sigue").isEmpty());
        assertEquals("Follows", editor.findRelationshipType("FOLLOWS").orElseThrow().getName());

        editor.removeRelationshipType("legusta");
        assertThrows(IllegalStateException.class, likes::getName);
        assertEquals(List.of("Follows"),
                editor.relationshipTypes().stream().map(USchemaEditor.RelationshipTypeEditor::getName).toList());

        var output = temp.resolve("social.xmi");
        editor.save(output);
        var reloaded = USchemaLoader.load(output);
        assertEquals(1, reloaded.getRelationshipTypes().size());
        var rel = reloaded.findRelationshipType("follows").orElseThrow();
        assertTrue(rel.findAttribute("desde").isPresent());
    }

    @Test
    void rejectsInvalidNamesDuplicatesAndStaleHandles() {
        var editor = USchemaEditor.create("Graph");
        var rel = editor.addRelationshipType("Edge");
        var v1 = rel.variation(1);
        editor.addRelationshipType("Other");

        assertThrows(IllegalArgumentException.class, () -> editor.addRelationshipType(" "));
        assertThrows(IllegalArgumentException.class, () -> editor.addRelationshipType("EDGE"));
        assertThrows(IllegalArgumentException.class, () -> editor.renameRelationshipType("Edge", "other"));
        assertThrows(IllegalArgumentException.class, () -> editor.renameRelationshipType("Edge", ""));
        assertThrows(IllegalArgumentException.class, () -> editor.removeRelationshipType("missing"));

        editor.renameRelationshipType("Edge", "EDGE");
        assertEquals("EDGE", rel.getName());

        editor.removeRelationshipType("edge");
        var replacement = editor.addRelationshipType("EDGE");
        assertThrows(IllegalStateException.class, rel::getAttributes);
        assertThrows(IllegalStateException.class, () -> v1.addAttribute("weight", "Double"));
        assertTrue(replacement.getAttributes().isEmpty());
    }

    @Test
    void editsVariationsAttributesKeysReferencesAggregatesAndInheritance(@TempDir Path temp) {
        var editor = USchemaEditor.create("Academic");
        var user = editor.addEntity("User");
        user.addAttribute("id", "Long").addKey("pk_user", "id");
        var tag = editor.addEntity("Tag");
        tag.addAttribute("label", "String");

        var baseRel = editor.addRelationshipType("Interaction");
        baseRel.addAttribute("createdAt", "String").addKey("pk_int", "createdAt");

        var review = editor.addRelationshipType("Review");
        review.addParent("interaction")
                .addAttribute("rating", "Integer")
                .setAttributeType("rating", "Double")
                .setAttributeOptional("rating", true)
                .addVariation(2)
                .addAttribute("comment", "String")
                .setCount(42)
                .setTimestamps(100, 200);

        review.variation(1)
                .addReference("author", "User", 1, 1)
                .addAggregate("tags", "Tag", 0, -1);

        assertThrows(IllegalArgumentException.class, () -> baseRel.addParent("Review"));
        assertThrows(IllegalArgumentException.class, () -> review.addParent("Missing"));

        var output = temp.resolve("academic.xmi");
        editor.save(output);

        var saved = USchemaLoader.load(output);
        var relView = saved.findRelationshipType("Review").orElseThrow();
        assertEquals(List.of("Interaction"), relView.getParents().stream().map(SchemaTypeView::getName).toList());
        assertTrue(relView.findEffectiveAttribute("createdAt").isPresent());
        assertEquals(List.of("pk_int"),
                relView.getEffectiveKeys().stream().map(k -> k.name().orElseThrow()).toList());
        assertEquals(new DataTypeView.PrimitiveDataType("Double"), relView.findAttribute("rating").orElseThrow().type());
        assertTrue(relView.findAttribute("comment").orElseThrow().optional());

        var v1 = relView.findVariation(1).orElseThrow();
        assertEquals("User", v1.getReferences().getFirst().targetEntity());
        assertEquals(List.of("Tag"), v1.getAggregates().getFirst().targetEntities());
        var v2 = relView.findVariation(2).orElseThrow();
        assertEquals(42, v2.getCount());
        assertEquals(100, v2.getFirstTimestamp());
        assertEquals(200, v2.getLastTimestamp());
    }

    @Test
    void preservesAssociatedReferencesAcrossRenamesAndEditsAndProtectsRemoval(@TempDir Path temp) {
        var editor = USchemaEditor.open(RED_SOCIAL);
        var follows = editor.findRelationshipType("sigue").orElseThrow();
        follows.addAttribute("peso", "Double")
                .renameAttribute("desde", "fechaInicio")
                .addVariation(2)
                .addAttribute("origen", "String");
        editor.renameRelationshipType("SIGUE", "Follows");

        assertThrows(IllegalStateException.class, () -> follows.removeVariation(1));
        assertThrows(IllegalStateException.class, () -> editor.removeRelationshipType("Follows"));
        assertTrue(editor.validate().isEmpty());

        var output = temp.resolve("red_social_edited.xmi");
        editor.save(output);

        var reloaded = USchemaLoader.load(output);
        var followsView = reloaded.findRelationshipType("Follows").orElseThrow();
        assertFalse(followsView.getReferencingFeatures().isEmpty());
        assertTrue(followsView.findAttribute("peso").isPresent());
        assertTrue(followsView.findAttribute("fechaInicio").isPresent());
        assertTrue(followsView.findAttribute("desde").isEmpty());
        assertEquals(2, followsView.getVariationCount());

        var usuario = reloaded.findEntity("Usuario").orElseThrow();
        assertTrue(usuario.getReferences().stream()
                .anyMatch(r -> r.featuredByRelationshipTypes().contains("Follows")));

        var cleanup = USchemaEditor.open(output);
        cleanup.findEntity("Usuario").orElseThrow().setReferenceFeaturedBy("sigueA");
        cleanup.removeRelationshipType("Follows");
        assertTrue(cleanup.validate().isEmpty());
        assertTrue(cleanup.snapshot().getRelationshipTypes().isEmpty());
    }
}

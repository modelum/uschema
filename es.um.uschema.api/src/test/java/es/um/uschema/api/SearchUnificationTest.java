package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SearchUnificationTest {

    @Test
    void viewsAndEditorPrioritizeExactMatchAndRejectAmbiguousFallbackInSameVariation() {
        var editor = USchemaEditor.create("Users");
        var user = editor.addEntity("User");
        // Declare EMAIL before email to verify declaration order does not win over exact match
        user.addAttribute("EMAIL", "String", false)
                .addAttribute("email", "Integer", true)
                .addAttribute("correo", "String", false);

        var rel = editor.addRelationshipType("Notifies");
        rel.addAttribute("EMAIL", "String", false)
                .addAttribute("email", "Boolean", true)
                .addAttribute("correo", "String", false);

        var snapshot = editor.snapshot();
        var userView = snapshot.findEntity("user").orElseThrow();
        var userVar = userView.getVariations().getFirst();
        var relView = snapshot.findRelationshipType("notifies").orElseThrow();

        // Exact match always wins in both views and editor
        assertEquals("email", userView.findAttribute("email").orElseThrow().name());
        assertEquals("Integer", userView.findAttribute("email").orElseThrow().type().getDisplayName());
        assertEquals("EMAIL", userView.findAttribute("EMAIL").orElseThrow().name());
        assertEquals("String", userView.findAttribute("EMAIL").orElseThrow().type().getDisplayName());

        assertEquals("email", userVar.findAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", userVar.findAttribute("EMAIL").orElseThrow().name());

        assertEquals("email", user.findAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", user.findAttribute("EMAIL").orElseThrow().name());

        assertEquals("email", relView.findAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", relView.findAttribute("EMAIL").orElseThrow().name());
        assertEquals("email", rel.findAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", rel.findAttribute("EMAIL").orElseThrow().name());

        // Ambiguous case-insensitive fallback returns empty in find*
        assertTrue(userView.findAttribute("Email").isEmpty());
        assertTrue(userVar.findAttribute("Email").isEmpty());
        assertTrue(user.findAttribute("Email").isEmpty());
        assertTrue(relView.findAttribute("Email").isEmpty());
        assertTrue(rel.findAttribute("Email").isEmpty());

        // Unique case-insensitive fallback succeeds in both views and editor
        assertEquals("correo", userView.findAttribute("CORREO").orElseThrow().name());
        assertEquals("correo", userVar.findAttribute("CORREO").orElseThrow().name());
        assertEquals("correo", user.findAttribute("CORREO").orElseThrow().name());
        assertEquals("correo", relView.findAttribute("CORREO").orElseThrow().name());
        assertEquals("correo", rel.findAttribute("CORREO").orElseThrow().name());
    }

    @Test
    void editorEditsAffectOnlyExactAttributeAndRejectAmbiguousFallback() {
        var editor = USchemaEditor.create("Users");
        var user = editor.addEntity("User");
        user.addAttribute("EMAIL", "String", false)
                .addAttribute("email", "String", false)
                .addAttribute("correo", "String", false);

        // Ambiguous edits must fail without modifying either EMAIL or email
        assertThrows(IllegalArgumentException.class, () -> user.setAttributeType("Email", "Long"));
        assertThrows(IllegalArgumentException.class, () -> user.setAttributeOptional("Email", true));
        assertThrows(IllegalArgumentException.class, () -> user.renameAttribute("Email", "mail"));
        assertThrows(IllegalArgumentException.class, () -> user.removeAttribute("Email"));
        assertEquals("String", user.findAttribute("email").orElseThrow().type().getDisplayName());
        assertEquals("String", user.findAttribute("EMAIL").orElseThrow().type().getDisplayName());
        assertFalse(user.findAttribute("email").orElseThrow().optional());
        assertFalse(user.findAttribute("EMAIL").orElseThrow().optional());

        // Exact edits affect ONLY the targeted attribute
        user.setAttributeType("email", "Long").setAttributeOptional("email", true);
        assertEquals("Long", user.findAttribute("email").orElseThrow().type().getDisplayName());
        assertTrue(user.findAttribute("email").orElseThrow().optional());
        assertEquals("String", user.findAttribute("EMAIL").orElseThrow().type().getDisplayName());
        assertFalse(user.findAttribute("EMAIL").orElseThrow().optional());

        user.renameAttribute("EMAIL", "primaryEmail");
        assertEquals("email", user.findAttribute("EMAIL").orElseThrow().name());
        assertTrue(user.findAttribute("primaryEmail").isPresent());
        assertTrue(user.findAttribute("email").isPresent());

        user.removeAttribute("email");
        assertTrue(user.findAttribute("email").isEmpty());
        assertTrue(user.findAttribute("primaryEmail").isPresent());

        // Unique case-insensitive fallback works for editor mutations
        user.setAttributeOptional("CORREO", true);
        assertTrue(user.findAttribute("correo").orElseThrow().optional());
        user.renameAttribute("CORREO", "CORREO");
        assertEquals("CORREO", user.findAttribute("correo").orElseThrow().name());
        user.removeAttribute("correo");
        assertTrue(user.findAttribute("CORREO").isEmpty());
    }

    @Test
    void exactMatchAcrossVariationsNeverTouchesDifferentCaseInAnotherVariation() {
        var editor = USchemaEditor.create("Users");
        var user = editor.addEntity("User");
        user.variation(1).addAttribute("email", "String", false);
        user.addVariation(2).addAttribute("EMAIL", "String", false);

        // Exact lookups on the whole entity
        assertEquals("email", user.findAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", user.findAttribute("EMAIL").orElseThrow().name());
        assertTrue(user.findAttribute("Email").isEmpty());

        // Editing "email" must only modify variation 1, leaving EMAIL in variation 2 untouched
        user.setAttributeOptional("email", true).setAttributeType("email", "Long");
        assertTrue(user.variation(1).findAttribute("email").orElseThrow().optional());
        assertEquals("Long", user.variation(1).findAttribute("email").orElseThrow().type().getDisplayName());
        assertFalse(user.variation(2).findAttribute("EMAIL").orElseThrow().optional());
        assertEquals("String", user.variation(2).findAttribute("EMAIL").orElseThrow().type().getDisplayName());

        // Editing "Email" across variations with both email and EMAIL is ambiguous
        assertThrows(IllegalArgumentException.class, () -> user.setAttributeOptional("Email", true));
        assertThrows(IllegalArgumentException.class, () -> user.removeAttribute("Email"));

        // Removing "EMAIL" only removes it from variation 2
        user.removeAttribute("EMAIL");
        assertTrue(user.variation(2).findAttribute("EMAIL").isEmpty());
        assertTrue(user.variation(1).findAttribute("email").isPresent());
    }

    @Test
    void effectiveAttributesFollowSameExactFirstAndAmbiguityRulesAcrossInheritance() {
        var editor = USchemaEditor.create("Users");
        var base = editor.addEntity("Base").addAttribute("EMAIL", "String", false).addAttribute("telefono", "String", false);
        var child = editor.addEntity("Child").addParent("base").addAttribute("email", "Integer", true);

        var snapshot = editor.snapshot();
        var childView = snapshot.findEntity("child").orElseThrow();

        assertEquals("email", child.findEffectiveAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", child.findEffectiveAttribute("EMAIL").orElseThrow().name());
        assertTrue(child.findEffectiveAttribute("Email").isEmpty());
        assertEquals("telefono", child.findEffectiveAttribute("TELEFONO").orElseThrow().name());

        assertEquals("email", childView.findEffectiveAttribute("email").orElseThrow().name());
        assertEquals("EMAIL", childView.findEffectiveAttribute("EMAIL").orElseThrow().name());
        assertTrue(childView.findEffectiveAttribute("Email").isEmpty());
        assertEquals("telefono", childView.findEffectiveAttribute("TELEFONO").orElseThrow().name());
    }

    @Test
    void featureEditsPrioritizeExactMatchAndRejectAmbiguousFallback() {
        var editor = USchemaEditor.create("Shop");
        var address = editor.addEntity("Address").addAttribute("street", "String");
        var user = editor.addEntity("User")
                .addAttribute("id", "Long")
                .addAttribute("ID", "String")
                .addAttribute("uniqueAttr", "String");

        user.addKey("pk", "id").addKey("PK", "ID");
        assertThrows(IllegalArgumentException.class, () -> user.setKey("Pk", "uniqueAttr"));
        assertThrows(IllegalArgumentException.class, () -> user.removeKey("Pk"));
        user.removeKey("pk");
        assertEquals(1, user.keys().size());
        assertEquals("PK", user.keys().getFirst().name().orElseThrow());

        user.addReference("ref", "address", 0, 1).addReference("REF", "Address", 1, 1);
        assertThrows(IllegalArgumentException.class, () -> user.setReference("Ref", "Address", 0, -1));
        assertThrows(IllegalArgumentException.class, () -> user.removeReference("Ref"));
        user.setReference("ref", "Address", 1, -1);
        assertEquals(new Cardinality(1, -1),
                user.references().stream().filter(r -> r.name().equals("ref")).findFirst().orElseThrow().cardinality());
        assertEquals(new Cardinality(1, 1),
                user.references().stream().filter(r -> r.name().equals("REF")).findFirst().orElseThrow().cardinality());

        // Unique case-insensitive fallback for backing attribute
        user.setReferenceAttributes("ref", "UNIQUEATTR");
        assertEquals("uniqueAttr",
                user.references().stream().filter(r -> r.name().equals("ref")).findFirst().orElseThrow()
                        .backingAttributes().getFirst());
    }
}

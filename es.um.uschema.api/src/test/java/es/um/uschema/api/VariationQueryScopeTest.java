package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class VariationQueryScopeTest {
    @Test
    void localSelectionExcludesSiblingFeaturesAndKeepsInheritedOnes() {
        var editor = USchemaEditor.create("S");
        editor.addEntity("Base").addAttribute("id", "String").addKey("pk", "id");
        var child = editor.addEntity("Child").addParent("Base");
        var first = child.variation(1);
        child.addVariation(1).addAttribute("other", "Int").addKey("otherKey", "other")
                .addReference("owner", "Base", 0, 1);
        assertTrue(first.findEffectiveAttribute("other").isEmpty());
        assertTrue(first.findEffectiveAttribute("id").isPresent());
        assertEquals(1, first.effectiveKeys().size());
        assertEquals(2, child.variationAt(1).effectiveKeys().size());
        assertEquals(2, child.effectiveAttributes().size());
        assertTrue(first.references().isEmpty());
        assertEquals(child.outgoingRelations(), first.outgoingRelations());
    }

    @Test
    void relationshipSelectionOnlyShadowsParentsWithItsOwnFeatures() {
        var editor = USchemaEditor.create("S");
        editor.addRelationshipType("Base").addAttribute("x", "String");
        var child = editor.addRelationshipType("Child").addParent("Base");
        child.addVariation(2).addAttribute("x", "Int").addKey("key", "x");
        assertEquals("String", child.variation(1).findEffectiveAttribute("x").orElseThrow().type().getDisplayName());
        assertEquals("Int", child.variation(2).findEffectiveAttribute("x").orElseThrow().type().getDisplayName());
        assertTrue(child.variation(1).effectiveKeys().isEmpty());
        assertEquals(1, child.variation(2).effectiveKeys().size());
    }
}

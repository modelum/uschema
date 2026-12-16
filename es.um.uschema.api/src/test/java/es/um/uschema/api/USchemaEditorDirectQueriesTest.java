package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class USchemaEditorDirectQueriesTest {

    @Test
    void schemaLevelQueriesReflectEditsLive() {
        var editor = USchemaEditor.create("Universidad");
        var persona = editor.addEntity("Persona").setRoot(true);
        persona.addAttribute("dni", "String").addKey("pk_persona", "dni");
        var curso = editor.addEntity("Curso");
        curso.addAttribute("codigo", "String");

        assertEquals(List.of("Persona", "Curso"),
                editor.entities().stream().map(USchemaEditor.EntityEditor::getName).toList());
        assertEquals(List.of("Persona"),
                editor.rootEntities().stream().map(USchemaEditor.EntityEditor::getName).toList());
        assertEquals(List.of("Persona"),
                editor.searchEntities("pers").stream().map(USchemaEditor.EntityEditor::getName).toList());
        assertEquals(List.of("Curso"),
                editor.searchEntitiesByNameOrFeature("cod").stream().map(USchemaEditor.EntityEditor::getName).toList());
        assertEquals(2, editor.summary().entityCount());
        assertEquals(1, editor.summary().rootEntityCount());

        curso.setRoot(true);
        persona.addAttribute("email", "String");
        editor.renameEntity("Curso", "Asignatura");

        assertEquals(List.of("Persona", "Asignatura"),
                editor.rootEntities().stream().map(USchemaEditor.EntityEditor::getName).toList());
        assertEquals(List.of("Persona"),
                editor.searchEntitiesByNameOrFeature("email").stream().map(USchemaEditor.EntityEditor::getName).toList());
        assertEquals(3, editor.summary().totalAttributes());

        editor.removeEntity("Asignatura");
        assertEquals(1, editor.summary().entityCount());
        assertTrue(editor.searchEntities("Asignatura").isEmpty());
    }

    @Test
    void entitySelectionsReflectKeysReferencesAggregatesRelationsAndInheritanceLive() {
        var editor = USchemaEditor.create("Academia");
        var persona = editor.addEntity("Persona").setRoot(true);
        var estudiante = editor.addEntity("Estudiante");
        var curso = editor.addEntity("Curso").setRoot(true);
        var direccion = editor.addEntity("Direccion");

        // Hold selections before edits
        var personaSel = editor.findEntity("Persona").orElseThrow();
        var estudianteSel = editor.findEntity("Estudiante").orElseThrow();
        var cursoSel = editor.findEntity("Curso").orElseThrow();

        // Initially empty
        assertTrue(estudianteSel.keys().isEmpty());
        assertTrue(estudianteSel.parents().isEmpty());
        assertTrue(estudianteSel.effectiveAttributes().isEmpty());
        assertTrue(estudianteSel.outgoingRelations().isEmpty());
        assertTrue(estudianteSel.incomingRelations().isEmpty());

        // Edit Persona and inheritance
        persona.addAttribute("id", "Long")
                .addAttribute("nombre", "String")
                .addKey("pk_persona", "id");
        estudiante.addParent("Persona")
                .addAttribute("matricula", "String")
                .addKey("uk_matricula", "matricula")
                .addAttribute("direccion", "String");
        direccion.addAttribute("calle", "String");

        // Check held selections reflect inheritance and keys immediately
        assertEquals(List.of("Persona"), estudianteSel.parents());
        assertEquals(List.of("Estudiante"), personaSel.subtypes());
        assertEquals(List.of("uk_matricula"),
                estudianteSel.keys().stream().map(k -> k.name().orElseThrow()).toList());
        assertEquals(List.of("matricula", "direccion", "id", "nombre"),
                estudianteSel.effectiveAttributes().stream().map(AttributeView::name).toList());
        assertTrue(estudianteSel.findEffectiveAttribute("NOMBRE").isPresent());
        assertEquals(List.of("uk_matricula", "pk_persona"),
                estudianteSel.effectiveKeys().stream().map(k -> k.name().orElseThrow()).toList());

        // Add references, opposites, and aggregates
        curso.addAttribute("codigo", "String").addKey("pk_curso", "codigo")
                .addAttribute("delegadoId", "Long")
                .addReference("delegado", "Estudiante", 0, 1)
                .setReferenceAttributes("delegado", "delegadoId");
        estudiante.addAggregate("domicilio", "Direccion", 1, 1);
        estudiante.addReference("cursos", "Curso", 0, -1)
                .setReferenceOpposite("cursos", "delegado");

        // Verify held selections reflect references, inferred opposite, aggregates, and relations
        var cursosRef = estudianteSel.references().stream()
                .filter(r -> r.name().equals("cursos"))
                .findFirst().orElseThrow();
        assertEquals("Curso", cursosRef.targetEntity());
        assertEquals(Optional.of("delegado"), cursosRef.oppositeName());
        assertEquals(Optional.of("cursos"),
                cursoSel.references().getFirst().oppositeName());

        assertEquals(List.of("domicilio"),
                estudianteSel.aggregates().stream().map(AggregateView::name).toList());

        // Outgoing: cursos (REFERENCE), domicilio (AGGREGATE), extends (INHERITANCE)
        assertEquals(3, estudianteSel.outgoingRelations().size());
        // Incoming: delegado from Curso (REFERENCE)
        assertEquals(1, estudianteSel.incomingRelations().size());
        assertEquals("Curso", estudianteSel.incomingRelations().getFirst().sourceEntity());
        assertEquals(4, estudianteSel.relations().size());
        assertEquals(2, estudianteSel.relations(RelationKind.REFERENCE).size());
        assertEquals(1, estudianteSel.relations(RelationKind.AGGREGATE).size());
        assertEquals(1, estudianteSel.relations(RelationKind.INHERITANCE).size());

        assertEquals(List.of("Curso", "Direccion", "Persona"),
                estudianteSel.relatedEntities().stream().map(USchemaEditor.EntityEditor::getName).toList());

        // Subsequent mutations: rename parent, remove attribute/reference/parent
        editor.renameEntity("Persona", "Miembro");
        assertEquals(List.of("Miembro"), estudianteSel.parents());
        assertEquals(List.of("Miembro"),
                estudianteSel.relations(RelationKind.INHERITANCE).stream()
                        .map(RelationView::targetEntity).toList());

        personaSel.addAttribute("telefono", "String", true);
        assertTrue(estudianteSel.findEffectiveAttribute("telefono").isPresent());

        cursoSel.clearReferenceOpposite("delegado").removeReference("delegado");
        assertTrue(estudianteSel.incomingRelations().isEmpty());

        estudianteSel.removeParent("Miembro");
        assertTrue(estudianteSel.parents().isEmpty());
        assertTrue(personaSel.subtypes().isEmpty());
        assertTrue(estudianteSel.findEffectiveAttribute("telefono").isEmpty());
    }

    @Test
    void relationshipTypeSelectionsReflectFeaturesInheritanceAndReferencingFeaturesLive() {
        var editor = USchemaEditor.create("Red");
        var usuario = editor.addEntity("Usuario");
        usuario.addAttribute("id", "Long").addKey("pk_usuario", "id")
                .addReference("sigueA", "Usuario", 0, -1);

        var interaccion = editor.addRelationshipType("Interaccion");
        var sigue = editor.addRelationshipType("Sigue");

        var interaccionSel = editor.findRelationshipType("Interaccion").orElseThrow();
        var sigueSel = editor.findRelationshipType("Sigue").orElseThrow();

        assertTrue(sigueSel.referencingFeatures().isEmpty());
        assertTrue(sigueSel.parents().isEmpty());

        interaccion.addAttribute("fecha", "String").addKey("pk_int", "fecha");
        sigue.addParent("Interaccion")
                .addAttribute("peso", "Double")
                .addKey("pk_sigue", "peso")
                .addReference("origen", "Usuario", 1, 1)
                .addAggregate("etiqueta", "Usuario", 0, 1);

        usuario.setReferenceFeaturedBy("sigueA", "Sigue");

        assertEquals(List.of("Interaccion"), sigueSel.parents());
        assertEquals(List.of("Sigue"), interaccionSel.subtypes());
        assertEquals(List.of("peso", "fecha"),
                sigueSel.effectiveAttributes().stream().map(AttributeView::name).toList());
        assertTrue(sigueSel.findEffectiveAttribute("FECHA").isPresent());
        assertEquals(List.of("pk_sigue", "pk_int"),
                sigueSel.effectiveKeys().stream().map(k -> k.name().orElseThrow()).toList());
        assertEquals(List.of("origen"),
                sigueSel.references().stream().map(ReferenceView::name).toList());
        assertEquals(List.of("etiqueta"),
                sigueSel.aggregates().stream().map(AggregateView::name).toList());
        assertEquals(List.of("sigueA"),
                sigueSel.referencingFeatures().stream().map(ReferenceView::name).toList());

        // Subsequent edit removes featuredBy and renames attribute
        usuario.setReferenceFeaturedBy("sigueA");
        assertTrue(sigueSel.referencingFeatures().isEmpty());
        interaccionSel.renameAttribute("fecha", "creadoEn");
        assertTrue(sigueSel.findEffectiveAttribute("creadoEn").isPresent());
        assertTrue(sigueSel.findEffectiveAttribute("fecha").isEmpty());
    }

    @Test
    void variationSelectionsReflectMetadataAndFeaturesLive() {
        var editor = USchemaEditor.create("Catalogo");
        var categoria = editor.addEntity("Categoria");
        categoria.addAttribute("nombre", "String");
        var producto = editor.addEntity("Producto");
        producto.addAttribute("sku", "String").addKey("pk_sku", "sku");

        var v1 = producto.variation(1);
        var v2 = producto.addVariation(2);

        // Multi-variation selection rejects scalar variation metadata getters
        assertThrows(IllegalStateException.class, producto::variationId);
        assertThrows(IllegalStateException.class, producto::count);
        assertThrows(IllegalStateException.class, producto::firstTimestamp);
        assertThrows(IllegalStateException.class, producto::lastTimestamp);

        assertEquals(1, v1.variationId());
        assertEquals(2, v2.variationId());
        assertEquals(0L, v2.count());

        v2.setCount(25L).setTimestamps(1000L, 2000L)
                .addAttribute("descuento", "Double")
                .addKey("pk_v2", "descuento")
                .addReference("categoria", "Categoria", 1, 1)
                .addAggregate("subcategoria", "Categoria", 0, 1);

        assertEquals(25L, v2.count());
        assertEquals(1000L, v2.firstTimestamp());
        assertEquals(2000L, v2.lastTimestamp());
        assertEquals(List.of("descuento"),
                v2.attributes().stream().map(AttributeView::name).toList());
        assertTrue(v2.findAttribute("descuento").isPresent());
        assertEquals(List.of("pk_v2"),
                v2.keys().stream().map(k -> k.name().orElseThrow()).toList());
        assertEquals(List.of("categoria"),
                v2.references().stream().map(ReferenceView::name).toList());
        assertEquals(List.of("subcategoria"),
                v2.aggregates().stream().map(AggregateView::name).toList());

        // v1 does not see v2-only local features
        assertTrue(v1.references().isEmpty());
        assertTrue(v1.aggregates().isEmpty());
        assertEquals(List.of("pk_sku"),
                v1.keys().stream().map(k -> k.name().orElseThrow()).toList());

        // Subsequent edit on v2 via variationAt(1) is reflected on held v2
        producto.variationAt(1).setCount(99L).removeAggregate("subcategoria");
        assertEquals(99L, v2.count());
        assertTrue(v2.aggregates().isEmpty());
    }
}

package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.DataTypeView.SetDataType;
import es.um.uschema.api.examples.ModelEditingExamples;
import es.um.uschema.api.examples.MusicaExamples;
import es.um.uschema.api.examples.PeliculasExamples;

class USchemaEditorMigrationParityTest {

    @Test
    void bibliotecaMusicaAndPeliculasPreserveStructureAfterSaveAndReload(@TempDir Path tempDir) {
        SchemaView biblioteca = ModelEditingExamples.createAndSaveBiblioteca(tempDir.resolve("biblioteca.xmi"));
        assertEquals(List.of(), USchemaEditor.from(biblioteca).validate());
        SchemaSummary bibSummary = biblioteca.getSummary();
        assertEquals(3, bibSummary.entityCount());
        assertEquals(3, bibSummary.rootEntityCount());
        assertEquals(0, bibSummary.relationshipTypeCount());
        assertEquals(4, bibSummary.totalVariations());
        assertEquals(11, bibSummary.totalAttributes());
        assertEquals(3, bibSummary.totalReferences());
        assertEquals(0, bibSummary.totalAggregates());

        SchemaView musicaBuilt = MusicaExamples.buildMusicaSchema();
        SchemaView musicaReloaded = MusicaExamples.saveAndReload(musicaBuilt, tempDir.resolve("musica.uschema"));
        assertEquals(List.of(), USchemaEditor.from(musicaReloaded).validate());
        assertSchemaEquivalent(musicaBuilt, musicaReloaded);

        SchemaView peliculasBuilt = PeliculasExamples.buildPeliculasSchema();
        SchemaView peliculasReloaded = PeliculasExamples.createSaveAndReload(tempDir.resolve("peliculas.xmi"));
        assertEquals(List.of(), USchemaEditor.from(peliculasReloaded).validate());
        assertSchemaEquivalent(peliculasBuilt, peliculasReloaded);
    }

    @Test
    void editorSupportsUnnamedKeysRequiredDataTypeAttributeAndMultiVariationOpposites(@TempDir Path tempDir) {
        USchemaEditor editor = USchemaEditor.create("Editorial");
        var autor = editor.addEntity("Autor")
                .setRoot(true)
                .addAttribute("codigo", "String")
                .addAttribute("etiquetas", new SetDataType(new DataTypeView.PrimitiveDataType("String")))
                .addKey(null, "codigo");

        var libro = editor.addEntity("Libro").setRoot(true);
        libro.variation(1).addAttribute("isbn", "String").addReference("autores", "Autor", 1, -1);
        libro.addVariation(2).addAttribute("isbn", "String").addReference("autores", "Autor", 1, -1);

        autor.addReference("libros", "Libro", 0, -1)
                .setReferenceOpposite("libros", "autores");
        libro.setReferenceOpposite("autores", "libros");

        Path out = tempDir.resolve("editorial.xmi");
        editor.save(out);
        SchemaView reloaded = USchemaLoader.load(out);

        EntityView reloadedAutor = reloaded.findEntity("Autor").orElseThrow();
        assertEquals(Optional.empty(), reloadedAutor.getKeys().getFirst().name());
        assertEquals(List.of("codigo"), reloadedAutor.getKeys().getFirst().attributeNames());
        assertEquals(false, reloadedAutor.findAttribute("etiquetas").orElseThrow().optional());
        assertEquals("PSet<String>", reloadedAutor.findAttribute("etiquetas").orElseThrow().type().getDisplayName());
        assertEquals(Optional.of("autores"), reloadedAutor.getReferences().getFirst().oppositeName());

        EntityView reloadedLibro = reloaded.findEntity("Libro").orElseThrow();
        assertEquals(Optional.of("libros"), reloadedLibro.getReferences().getFirst().oppositeName());
        assertTrue(reloadedLibro.getVariations().stream()
                .allMatch(v -> v.getReferences().getFirst().oppositeName().equals(Optional.of("libros"))));
    }

    private static void assertSchemaEquivalent(SchemaView expected, SchemaView actual) {
        assertEquals(expected.getName(), actual.getName());
        assertEquals(expected.getSummary(), actual.getSummary());
        assertEquals(
                expected.getEntities().stream().map(EntityView::getName).toList(),
                actual.getEntities().stream().map(EntityView::getName).toList());
        assertEquals(
                expected.getRelationshipTypes().stream().map(RelationshipTypeView::getName).toList(),
                actual.getRelationshipTypes().stream().map(RelationshipTypeView::getName).toList());

        for (EntityView expectedEntity : expected.getEntities()) {
            EntityView actualEntity = actual.findEntity(expectedEntity.getName()).orElseThrow();
            assertEquals(expectedEntity.isRoot(), actualEntity.isRoot());
            assertEquals(expectedEntity.getVariationCount(), actualEntity.getVariationCount());
            assertEquals(
                    expectedEntity.getParents().stream().map(SchemaTypeView::getName).toList(),
                    actualEntity.getParents().stream().map(SchemaTypeView::getName).toList());
            assertEquals(expectedEntity.getAttributes(), actualEntity.getAttributes());
            assertEquals(expectedEntity.getKeys(), actualEntity.getKeys());
            assertEquals(expectedEntity.getReferences(), actualEntity.getReferences());
            assertEquals(expectedEntity.getAggregates(), actualEntity.getAggregates());
        }
    }
}

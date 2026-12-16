package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.examples.MusicaExamples;

class MusicaExampleTest {

    @Test
    void rollbackDemoPropagatesUnexpectedErrors(@TempDir Path tempDir) {
        Path output = tempDir.resolve("unexpected.xmi");
        var editor = USchemaEditor.from(MusicaExamples.buildMusicaSchema());
        editor.findEntity("Artista").orElseThrow().addAttribute("temporal", "String");
        assertThrows(IllegalArgumentException.class, () -> MusicaExamples.evolveSchema(editor.snapshot(), output));
        assertFalse(Files.exists(output));
    }

    @Test
    void buildMusicaSchemaExposesMultipleInheritanceKeysTypesSelfRefsAggregatesAndZeroVariations() {
        SchemaView musica = MusicaExamples.buildMusicaSchema();
        assertEquals("Musica", musica.getName());

        SchemaSummary summary = musica.getSummary();
        assertEquals(7, summary.entityCount());
        assertEquals(4, summary.rootEntityCount());
        assertEquals(1, summary.relationshipTypeCount());
        assertEquals(11, summary.totalVariations());

        assertEquals(List.of("Artista", "Album", "Pista", "Playlist"),
                musica.getRootEntities().stream().map(EntityView::getName).toList());
        assertFalse(musica.findEntity("AudioPublicable").orElseThrow().isRoot());
        assertFalse(musica.findEntity("ContenidoCatalogo").orElseThrow().isRoot());
        assertFalse(musica.findEntity("Episodio").orElseThrow().isRoot());

        // Multiple inheritance on Pista + single inheritance on Episodio
        EntityView pista = musica.findEntity("Pista").orElseThrow();
        assertEquals(List.of("AudioPublicable", "ContenidoCatalogo"),
                pista.getParents().stream().map(SchemaTypeView::getName).toList());
        assertEquals(List.of("albumId", "numeroPista", "titulo", "formato", "licencia", "duracionSeg", "codigoIsrc", "disponible"),
                pista.getEffectiveAttributes().stream().map(AttributeView::name).toList());

        EntityView episodio = musica.findEntity("Episodio").orElseThrow();
        assertEquals(List.of("AudioPublicable"),
                episodio.getParents().stream().map(SchemaTypeView::getName).toList());
        assertTrue(episodio.findEffectiveAttribute("licencia").isPresent());

        // Composite key + backing attribute (foreign key) + unnamed key
        KeyView pkPista = pista.getKeys().getFirst();
        assertEquals(Optional.of("pk_pista"), pkPista.name());
        assertEquals(List.of("albumId", "numeroPista"), pkPista.attributeNames());

        AttributeView albumId = pista.findAttribute("albumId").orElseThrow();
        assertTrue(albumId.key());
        assertTrue(albumId.isForeignKey());
        assertEquals(List.of("Album"), albumId.referencedEntities());

        List<KeyView> effectiveKeys = pista.getEffectiveKeys();
        assertEquals(2, effectiveKeys.size());
        assertEquals(Optional.of("pk_pista"), effectiveKeys.get(0).name());
        assertEquals(Optional.empty(), effectiveKeys.get(1).name());
        assertEquals(List.of("codigoIsrc"), effectiveKeys.get(1).attributeNames());

        // PMap, PTuple, and UnionDataType
        EntityView artista = musica.findEntity("Artista").orElseThrow();
        AttributeView enlaces = artista.findAttribute("enlaces").orElseThrow();
        assertEquals("PMap<String, String>", enlaces.type().getDisplayName());

        AttributeView formato = pista.findAttribute("formato").orElseThrow();
        DataTypeView.UnionDataType formatoUnion = assertInstanceOf(DataTypeView.UnionDataType.class, formato.type());
        assertEquals(Set.of(
                new DataTypeView.TupleDataType(List.of(
                        new DataTypeView.PrimitiveDataType("Int"),
                        new DataTypeView.PrimitiveDataType("String"))),
                DataTypeView.NullDataType.INSTANCE), formatoUnion.alternatives());
        assertEquals("Null | PTuple<Int, String>", formatoUnion.getDisplayName());

        // Self-references & RelationshipType COLABORA
        ReferenceView remixDe = pista.getReferences().stream()
                .filter(r -> r.name().equals("remixDe"))
                .findFirst().orElseThrow();
        assertEquals("Pista", remixDe.targetEntity());
        assertEquals("0..1", remixDe.cardinality().format());
        assertTrue(remixDe.cardinality().isOptional());

        ReferenceView colaboraCon = artista.getReferences().stream()
                .filter(r -> r.name().equals("colaboraCon"))
                .findFirst().orElseThrow();
        assertEquals("Artista", colaboraCon.targetEntity());
        assertEquals("0..*", colaboraCon.cardinality().format());

        RelationshipTypeView colabora = musica.findRelationshipType("COLABORA").orElseThrow();
        assertEquals(List.of("rol", "anioInicio"),
                colabora.getAttributes().stream().map(AttributeView::name).toList());
        assertEquals(1, colabora.getReferencingFeatures().size());
        assertEquals("Artista", colabora.getReferencingFeatures().getFirst().sourceEntity());
        assertEquals("colaboraCon", colabora.getReferencingFeatures().getFirst().name());

        // Homonymous aggregates to distinct targets with different cardinalities
        EntityView playlist = musica.findEntity("Playlist").orElseThrow();
        List<AggregateView> elementos = playlist.getAggregates();
        assertEquals(2, elementos.size());
        AggregateView toPista = elementos.stream()
                .filter(a -> a.targetEntities().contains("Pista"))
                .findFirst().orElseThrow();
        AggregateView toEpisodio = elementos.stream()
                .filter(a -> a.targetEntities().contains("Episodio"))
                .findFirst().orElseThrow();
        assertEquals("elementos", toPista.name());
        assertEquals("1..*", toPista.cardinality().format());
        assertEquals("elementos", toEpisodio.name());
        assertEquals("0..*", toEpisodio.cardinality().format());

        // Repeated variationId = 0 on Album
        EntityView album = musica.findEntity("Album").orElseThrow();
        List<VariationView> zeroVars = album.findVariations(0);
        assertEquals(2, zeroVars.size());
    }

    @Test
    void saveAndReloadUshemaAndEvolveSchemaWithoutMutatingOriginal(@TempDir Path tempDir) {
        SchemaView original = MusicaExamples.buildMusicaSchema();
        Path musicaFile = tempDir.resolve("musica.uschema");
        Path evolvedFile = tempDir.resolve("musica_evolucionada.uschema");

        SchemaView reloaded = MusicaExamples.saveAndReload(original, musicaFile);
        assertTrue(Files.exists(musicaFile));
        assertEquals("Musica", reloaded.getName());
        assertEquals(7, reloaded.getSummary().entityCount());
        assertEquals(2, reloaded.findEntity("Album").orElseThrow().findVariations(0).size());
        assertTrue(reloaded.findEntity("Pista").orElseThrow()
                .findAttribute("albumId").orElseThrow().isForeignKey());

        SchemaView evolved = MusicaExamples.evolveSchema(reloaded, evolvedFile);
        assertTrue(Files.exists(evolvedFile));
        assertTrue(reloaded.findEntity("SelloDiscografico").isEmpty());
        assertTrue(evolved.findEntity("SelloDiscografico").isPresent());
        assertTrue(evolved.findEntity("Artista").orElseThrow().findAttribute("temporal").isEmpty());
        assertEquals(List.of(), USchemaEditor.from(evolved).validate());
        assertEquals(8, evolved.getSummary().entityCount());
    }

    @Test
    void buildReportSavesUschemaFilesAndFormatsDistinctConstructs(@TempDir Path tempDir) {
        String report = MusicaExamples.buildReport(tempDir);

        assertTrue(Files.exists(tempDir.resolve("musica.uschema")));
        assertTrue(Files.exists(tempDir.resolve("evolucion/musica_evolucionada.uschema")));
        assertTrue(report.contains("Musica"));
        assertTrue(report.contains("Validacion: OK"));
        assertTrue(report.contains("Pista.parents(): [AudioPublicable, ContenidoCatalogo]"));
        assertTrue(report.contains("Episodio.parents(): [AudioPublicable]"));
        assertTrue(report.contains("Pista.albumId isKey=true, isForeignKey=true, referencedEntities=[Album]"));
        assertTrue(report.contains("Artista.enlaces: PMap<String, String>"));
        assertTrue(report.contains("Pista.formato (consolidado): Null | PTuple<Int, String>"));
        assertTrue(report.contains("COLABORA"));
        assertTrue(report.contains("Album.findVariations(0).size()=2 (ambiguedad=true)"));
        assertTrue(report.contains("Original tiene SelloDiscografico: false"));
        assertTrue(report.contains("Evolucionado tiene SelloDiscografico: true"));
        assertTrue(report.contains("Rollback limpio (Artista.temporal): true"));
        assertTrue(report.contains("Validacion evolucionado: OK"));
    }
}

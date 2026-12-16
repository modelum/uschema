package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.examples.PeliculasExamples;

class PeliculasExampleTest {

    @Test
    void buildPeliculasSchemaExposesEntitiesVariationsUnionTypesAndInheritance() {
        SchemaView peliculas = PeliculasExamples.buildPeliculasSchema();
        assertEquals("Peliculas", peliculas.getName());

        SchemaSummary summary = peliculas.getSummary();
        assertEquals(5, summary.entityCount());
        assertEquals(4, summary.rootEntityCount());
        assertEquals(2, summary.relationshipTypeCount());
        assertEquals(8, summary.totalVariations());

        assertEquals(List.of("Persona", "Director", "Actor", "Pelicula"),
                peliculas.getRootEntities().stream().map(EntityView::getName).toList());
        assertFalse(peliculas.findEntity("Critica").orElseThrow().isRoot());

        EntityView pelicula = peliculas.findEntity("Pelicula").orElseThrow();
        assertEquals(2, pelicula.getVariationCount());
        assertEquals("PSet<String>", pelicula.findAttribute("generos").orElseThrow().type().getDisplayName());

        AttributeView taquilla = pelicula.findAttribute("taquilla").orElseThrow();
        DataTypeView.UnionDataType union = assertInstanceOf(DataTypeView.UnionDataType.class, taquilla.type());
        assertEquals(Set.of(
                new DataTypeView.PrimitiveDataType("Double"),
                DataTypeView.NullDataType.INSTANCE), union.alternatives());
        assertEquals("Double | Null", union.getDisplayName());
        assertFalse(taquilla.optional());

        AttributeView plataforma = pelicula.findAttribute("plataforma").orElseThrow();
        assertTrue(plataforma.optional());
        assertEquals(List.of(2), plataforma.variationIds());

        KeyView pkPelicula = pelicula.getKeys().getFirst();
        assertEquals(Optional.of("pk_pelicula"), pkPelicula.name());
        assertEquals(List.of("titulo", "anio"), pkPelicula.attributeNames());

        EntityView director = peliculas.findEntity("Director").orElseThrow();
        assertEquals("PList<String>", director.findAttribute("premios").orElseThrow().type().getDisplayName());

        EntityView actor = peliculas.findEntity("Actor").orElseThrow();
        assertEquals(List.of("nombreArtistico"),
                actor.getAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("nombreArtistico", "id", "nombre", "nacionalidad"),
                actor.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertTrue(actor.getKeys().isEmpty());
        assertEquals(List.of(Optional.of("pk_persona")),
                actor.getEffectiveKeys().stream().map(KeyView::name).toList());
    }

    @Test
    void createSaveAndReloadPreservesRelationsOppositesAndRelationshipTypes(@TempDir Path tempDir) {
        Path outputXmi = tempDir.resolve("peliculas.xmi");

        SchemaView reloaded = PeliculasExamples.createSaveAndReload(outputXmi);

        assertTrue(Files.exists(outputXmi));
        assertEquals("Peliculas", reloaded.getName());
        assertEquals(5, reloaded.getSummary().entityCount());
        assertEquals(2, reloaded.getSummary().relationshipTypeCount());

        EntityView pelicula = reloaded.findEntity("Pelicula").orElseThrow();
        assertEquals(List.of("dirigidaPor", "reparto", "criticas"),
                pelicula.getOutgoingRelations().stream().map(RelationView::name).toList());
        assertEquals(List.of("actuaEn"),
                pelicula.getIncomingRelations().stream().map(RelationView::name).toList());

        ReferenceView reparto = pelicula.getReferences().stream()
                .filter(r -> r.name().equals("reparto"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("actuaEn"), reparto.oppositeName());

        EntityView actor = reloaded.findEntity("Actor").orElseThrow();
        ReferenceView actuaEn = actor.getReferences().stream()
                .filter(r -> r.name().equals("actuaEn"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("reparto"), actuaEn.oppositeName());

        RelationshipTypeView actuaEnRel = reloaded.findRelationshipType("ACTUA_EN").orElseThrow();
        assertEquals(List.of("Participacion"),
                actuaEnRel.getParents().stream().map(SchemaTypeView::getName).toList());
        assertEquals(List.of("personaje", "protagonista"),
                actuaEnRel.getAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("personaje", "protagonista", "fechaRegistro"),
                actuaEnRel.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals(1, actuaEnRel.getReferencingFeatures().size());
        assertEquals("Actor", actuaEnRel.getReferencingFeatures().getFirst().sourceEntity());
        assertEquals("actuaEn", actuaEnRel.getReferencingFeatures().getFirst().name());

        assertEquals(List.of("Pelicula"),
                reloaded.searchEntitiesByNameOrFeature("taquilla").stream()
                        .map(EntityView::getName)
                        .toList());
        assertEquals(List.of("Critica"),
                reloaded.searchEntitiesByNameOrFeature("puntuacion").stream()
                        .map(EntityView::getName)
                        .toList());
    }

    @Test
    void buildReportSavesXmiAndFormatsQueryWalkthrough(@TempDir Path tempDir) {
        Path outputXmi = tempDir.resolve("peliculas_report.xmi");

        String report = PeliculasExamples.buildReport(outputXmi);

        assertTrue(Files.exists(outputXmi));
        assertTrue(report.contains("Peliculas"));
        assertTrue(report.contains("Validacion: OK"));
        assertTrue(report.contains("Double | Null"));
        assertTrue(report.contains("ACTUA_EN"));
        assertTrue(report.contains("Pelicula.reparto opposite=actuaEn"));
        assertTrue(report.contains("Actor.actuaEn opposite=reparto"));
        assertTrue(report.contains("searchEntitiesByNameOrFeature(\"taquilla\"): [Pelicula]"));
    }
}

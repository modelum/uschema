package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import es.um.uschema.api.examples.UniversidadExamples;

class UniversidadExampleTest {

    private static final Path EXAMPLES_DIR = Path.of("examples/schemas");
    private static final Path UNIVERSIDAD_XMI = EXAMPLES_DIR.resolve("universidad.xmi");

    private static SchemaRepository repository;
    private static SchemaView universidad;

    @BeforeAll
    static void loadUniversidad() {
        repository = SchemaRepository.fromDirectory(EXAMPLES_DIR);
        universidad = USchemaLoader.load(UNIVERSIDAD_XMI);
    }

    @Test
    void loadsViaLoaderAndRepositoryWithExpectedSummary() {
        SchemaView fromRepo = repository.findSchema("Universidad").orElseThrow();
        assertEquals("Universidad", fromRepo.getName());
        assertEquals("Universidad", universidad.getName());

        SchemaSummary summary = universidad.getSummary();
        assertEquals(7, summary.entityCount());
        assertEquals(5, summary.rootEntityCount());
        assertEquals(2, summary.relationshipTypeCount());
        assertEquals(10, summary.totalVariations());

        List<String> rootNames = universidad.getRootEntities().stream()
                .map(EntityView::getName)
                .toList();
        assertEquals(List.of("Persona", "Estudiante", "Profesor", "Curso", "Departamento"), rootNames);
        assertFalse(universidad.findEntity("Contacto").orElseThrow().isRoot());
        assertFalse(universidad.findEntity("Modulo").orElseThrow().isRoot());
    }

    @Test
    void variationsUnionTypesAndCollectionsAreConsolidated() {
        EntityView estudiante = universidad.findEntity("Estudiante").orElseThrow();
        assertEquals(2, estudiante.getVariationCount());
        assertEquals(900L, estudiante.findVariation(1).orElseThrow().getCount());
        assertEquals(1, estudiante.findVariations(2).size());
        assertEquals(150L, estudiante.findVariations(2).getFirst().getCount());

        AttributeView beca = estudiante.findAttribute("beca").orElseThrow();
        DataTypeView.UnionDataType union = assertInstanceOf(DataTypeView.UnionDataType.class, beca.type());
        assertEquals(DataTypeKind.UNION, union.getKind());
        assertEquals(Set.of(
                DataTypeView.NullDataType.INSTANCE,
                new DataTypeView.PrimitiveDataType("String")), union.alternatives());
        assertEquals("Null | String", union.getDisplayName());
        assertFalse(beca.optional());

        AttributeView planEstudios = estudiante.findAttribute("planEstudios").orElseThrow();
        assertTrue(planEstudios.optional());
        assertEquals(List.of(2), planEstudios.variationIds());

        AttributeView favs = estudiante.findAttribute("asignaturasFav").orElseThrow();
        assertEquals(DataTypeKind.SET, favs.type().getKind());
        assertEquals("PSet<String>", favs.type().getDisplayName());

        EntityView profesor = universidad.findEntity("Profesor").orElseThrow();
        assertEquals("PList<String>", profesor.findAttribute("especialidades").orElseThrow().type().getDisplayName());
        assertEquals("PMap<String, String>", profesor.findAttribute("horarioTutorias").orElseThrow().type().getDisplayName());

        EntityView contacto = universidad.findEntity("Contacto").orElseThrow();
        assertEquals("PTuple<Double, Double>", contacto.findAttribute("coordenadasOficina").orElseThrow().type().getDisplayName());
    }

    @Test
    void supportsCompositeAndInheritedKeysAndAttributes() {
        EntityView curso = universidad.findEntity("Curso").orElseThrow();
        KeyView pkCurso = curso.getKeys().getFirst();
        assertEquals(Optional.of("pk_curso"), pkCurso.name());
        assertEquals(List.of("codigo", "anio"), pkCurso.attributeNames());

        EntityView estudiante = universidad.findEntity("Estudiante").orElseThrow();
        assertEquals(List.of("expediente", "beca", "asignaturasFav", "planEstudios"),
                estudiante.getAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("expediente", "beca", "asignaturasFav", "planEstudios", "dni", "nombre", "email"),
                estudiante.getEffectiveAttributes().stream().map(AttributeView::name).toList());

        assertEquals(List.of(Optional.of("pk_estudiante")),
                estudiante.getKeys().stream().map(KeyView::name).toList());
        assertEquals(List.of(Optional.of("pk_estudiante"), Optional.of("pk_persona")),
                estudiante.getEffectiveKeys().stream().map(KeyView::name).toList());

        EntityView profesor = universidad.findEntity("Profesor").orElseThrow();
        assertEquals(List.of(Optional.of("pk_persona")),
                profesor.getEffectiveKeys().stream().map(KeyView::name).toList());
    }

    @Test
    void exposesRelationsOppositesAndRelationshipTypeInheritance() {
        EntityView persona = universidad.findEntity("Persona").orElseThrow();
        assertEquals(List.of("Contacto"),
                persona.getOutgoingRelations().stream().map(RelationView::targetEntity).toList());
        assertEquals(List.of("Estudiante", "Profesor"),
                persona.getIncomingRelations().stream().map(RelationView::sourceEntity).toList());
        assertEquals(List.of("Contacto", "Estudiante", "Profesor"),
                persona.getRelatedEntities().stream().map(EntityView::getName).toList());

        EntityView profesor = universidad.findEntity("Profesor").orElseThrow();
        ReferenceView profDepto = profesor.getReferences().stream()
                .filter(r -> r.name().equals("departamento"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("profesores"), profDepto.oppositeName());

        EntityView departamento = universidad.findEntity("Departamento").orElseThrow();
        ReferenceView deptoProfs = departamento.getReferences().stream()
                .filter(r -> r.name().equals("profesores"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("departamento"), deptoProfs.oppositeName());

        EntityView curso = universidad.findEntity("Curso").orElseThrow();
        ReferenceView cursoEstudiantes = curso.getReferences().stream()
                .filter(r -> r.name().equals("estudiantes"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("matriculadoEn"), cursoEstudiantes.oppositeName());

        RelationshipTypeView matricula = universidad.findRelationshipType("MATRICULA").orElseThrow();
        assertEquals(List.of("VINCULO_ACADEMICO"),
                matricula.getParents().stream().map(SchemaTypeView::getName).toList());
        assertEquals(List.of("notaFinal", "convocatoria"),
                matricula.getAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("notaFinal", "convocatoria", "fechaAlta", "activo"),
                matricula.getEffectiveAttributes().stream().map(AttributeView::name).toList());
        assertEquals(1, matricula.getReferencingFeatures().size());
        ReferenceView ref = matricula.getReferencingFeatures().getFirst();
        assertEquals("Estudiante", ref.sourceEntity());
        assertEquals("matriculadoEn", ref.name());
        assertEquals("Curso", ref.targetEntity());
    }

    @Test
    void searchesEntitiesAndRunsExampleReport() {
        assertEquals(List.of("Profesor"),
                universidad.searchEntities("prof").stream().map(EntityView::getName).toList());
        assertEquals(List.of("Contacto"),
                universidad.searchEntitiesByNameOrFeature("coordenadas").stream().map(EntityView::getName).toList());

        String report = UniversidadExamples.buildReport(EXAMPLES_DIR);
        assertTrue(report.contains("Universidad"));
        assertTrue(report.contains("Null | String"));
        assertTrue(report.contains("MATRICULA"));
        assertTrue(report.contains("Departamento.profesores -> Profesor (opposite=departamento)"));
    }
}

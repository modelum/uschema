package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import es.um.uschema.api.examples.ModelEditingExamples;
import es.um.uschema.api.examples.ModelEditingExamples.ModificationResult;

class ModelEditingExampleTest {

    private static final Path EXAMPLES_DIR = Path.of("examples/schemas");

    @Test
    void blockedLibraryPreservesStoreOrLeavesItAbsent(@TempDir Path temp) throws Exception {
        Path library = Files.createDirectory(temp.resolve("biblioteca.xmi"));
        Path store = temp.resolve("tienda_modificada.xmi");
        assertThrows(java.io.UncheckedIOException.class, () -> ModelEditingExamples.buildReport(EXAMPLES_DIR, temp));
        assertFalse(Files.exists(store));
        Files.writeString(store, "original");
        assertThrows(java.io.UncheckedIOException.class, () -> ModelEditingExamples.buildReport(EXAMPLES_DIR, temp));
        assertEquals("original", Files.readString(store));
        assertTrue(Files.isDirectory(library));
        try (var files = Files.list(temp)) {
            assertEquals(2, files.count());
        }
    }

    @Test
    void blockedStorePreservesLibrary(@TempDir Path temp) throws Exception {
        Path library = Files.writeString(temp.resolve("biblioteca.xmi"), "original");
        Files.createDirectory(temp.resolve("tienda_modificada.xmi"));
        assertThrows(java.io.UncheckedIOException.class, () -> ModelEditingExamples.buildReport(EXAMPLES_DIR, temp));
        assertEquals("original", Files.readString(library));
    }

    @Test
    void missingStorePreservesLibrary(@TempDir Path temp) throws Exception {
        Path input = Files.createDirectory(temp.resolve("schemas"));
        Path library = Files.writeString(temp.resolve("biblioteca.xmi"), "original");
        assertThrows(USchemaLoadException.class, () -> ModelEditingExamples.buildReport(input, temp));
        assertEquals("original", Files.readString(library));
        assertFalse(Files.exists(temp.resolve("tienda_modificada.xmi")));
    }

    @Test
    void rejectsCopiesNextToOriginalBeforeWriting(@TempDir Path temp) throws Exception {
        Files.copy(EXAMPLES_DIR.resolve("tienda.xmi"), temp.resolve("tienda.xmi"));
        assertThrows(IllegalArgumentException.class,
                () -> ModelEditingExamples.buildReport(temp, temp.resolve(".")));
        assertFalse(Files.exists(temp.resolve("biblioteca.xmi")));
        assertFalse(Files.exists(temp.resolve("tienda_modificada.xmi")));
    }

    @Test
    void rejectsInputAsDestination(@TempDir Path tempDir) throws Exception {
        Path input = Files.copy(EXAMPLES_DIR.resolve("tienda.xmi"), tempDir.resolve("tienda.xmi"));
        byte[] before = Files.readAllBytes(input);
        for (Path destination : List.of(input, tempDir.resolve("./tienda.xmi"))) {
            assertThrows(IllegalArgumentException.class,
                    () -> ModelEditingExamples.modifyTiendaAndReload(input, destination));
            assertArrayEquals(before, Files.readAllBytes(input));
        }
    }

    @Test
    void keepsExplicitOutputDirectory(@TempDir Path tempDir) throws Exception {
        Path marker = Files.createFile(tempDir.resolve("keep.txt"));
        ModelEditingExamples.main(new String[] { EXAMPLES_DIR.toString(), tempDir.toString() });
        assertTrue(Files.exists(marker));
        assertTrue(Files.exists(tempDir.resolve("biblioteca.xmi")));
        assertTrue(Files.exists(tempDir.resolve("tienda_modificada.xmi")));
    }

    @Test
    void rollbackDemoPropagatesUnexpectedErrors(@TempDir Path tempDir) {
        Path output = tempDir.resolve("out/unexpected.xmi");
        var editor = USchemaEditor.open(EXAMPLES_DIR.resolve("tienda.xmi"));
        editor.findEntity("Cliente").orElseThrow().addAttribute("borrador", "String");
        Path input = tempDir.resolve("input.xmi");
        editor.save(input);
        assertThrows(IllegalArgumentException.class, () -> ModelEditingExamples.modifyTiendaAndReload(input, output));
        assertFalse(Files.exists(output));
    }

    @Test
    void createAndSaveBibliotecaBuildsSavesAndReloadsModel(@TempDir Path tempDir) {
        Path outputFile = tempDir.resolve("biblioteca.xmi");

        SchemaView reloaded = ModelEditingExamples.createAndSaveBiblioteca(outputFile);

        assertTrue(Files.exists(outputFile));
        assertEquals("Biblioteca", reloaded.getName());
        assertEquals(3, reloaded.getSummary().entityCount());

        EntityView autor = reloaded.findEntity("Autor").orElseThrow();
        assertTrue(autor.isRoot());
        assertEquals(List.of("id"), autor.getKeys().getFirst().attributeNames());
        ReferenceView librosRef = autor.getReferences().stream()
                .filter(r -> r.name().equals("libros"))
                .findFirst()
                .orElseThrow();
        assertEquals("Libro", librosRef.targetEntity());
        assertEquals(Optional.of("autores"), librosRef.oppositeName());

        EntityView libro = reloaded.findEntity("Libro").orElseThrow();
        assertEquals(2, libro.getVariationCount());
        assertEquals("PSet<String>", libro.findAttribute("etiquetas").orElseThrow().type().getDisplayName());
        assertTrue(libro.findAttribute("etiquetas").orElseThrow().optional());
        assertTrue(libro.findAttribute("idioma").orElseThrow().optional());

        EntityView prestamo = reloaded.findEntity("Prestamo").orElseThrow();
        ReferenceView libroRef = prestamo.getReferences().stream()
                .filter(r -> r.name().equals("libro"))
                .findFirst()
                .orElseThrow();
        assertEquals(List.of("libroIsbn"), libroRef.backingAttributes());
    }

    @Test
    void modifyTiendaAndReloadPreservesOriginalSchemaView(@TempDir Path tempDir) {
        Path tiendaXmi = EXAMPLES_DIR.resolve("tienda.xmi");
        Path outputFile = tempDir.resolve("tienda_modificada.xmi");

        ModificationResult result = ModelEditingExamples.modifyTiendaAndReload(tiendaXmi, outputFile);

        assertTrue(Files.exists(outputFile));

        SchemaView original = result.original();
        assertEquals(5, original.getSummary().entityCount());
        assertTrue(original.findEntity("Cupon").isEmpty());
        EntityView originalCliente = original.findEntity("Cliente").orElseThrow();
        assertTrue(originalCliente.findAttribute("telefono").isEmpty());
        assertTrue(originalCliente.findAttribute("email").orElseThrow().optional());

        SchemaView reloaded = result.reloaded();
        assertEquals(6, reloaded.getSummary().entityCount());
        EntityView cupon = reloaded.findEntity("Cupon").orElseThrow();
        assertTrue(cupon.isRoot());
        assertEquals(List.of("codigo"), cupon.getKeys().getFirst().attributeNames());
        assertEquals("Double", cupon.findAttribute("descuento").orElseThrow().type().getDisplayName());

        EntityView reloadedCliente = reloaded.findEntity("Cliente").orElseThrow();
        AttributeView telefono = reloadedCliente.findAttribute("telefono").orElseThrow();
        assertTrue(telefono.optional());
        assertEquals("String", telefono.type().getDisplayName());
        assertFalse(reloadedCliente.findAttribute("email").orElseThrow().optional());
        assertTrue(reloadedCliente.findAttribute("borrador").isEmpty());
        assertEquals(List.of(), USchemaEditor.from(reloaded).validate());
    }

    @Test
    void buildReportProducesSummaryAndOutputFiles(@TempDir Path tempDir) {
        String report = ModelEditingExamples.buildReport(EXAMPLES_DIR, tempDir);

        assertTrue(Files.exists(tempDir.resolve("biblioteca.xmi")));
        assertTrue(Files.exists(tempDir.resolve("tienda_modificada.xmi")));
        assertTrue(report.contains("Biblioteca"));
        assertTrue(report.contains("Tienda"));
        assertTrue(report.contains("Cupon"));
        assertTrue(report.contains("Cliente.telefono=true"));
        assertTrue(report.contains("Validacion: OK"));
        assertTrue(report.contains("validacion=OK"));
        assertTrue(report.contains("rollback(borrador)=true"));
    }
}

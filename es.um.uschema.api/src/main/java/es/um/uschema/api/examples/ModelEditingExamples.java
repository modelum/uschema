package es.um.uschema.api.examples;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.StandardCopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import es.um.uschema.api.AttributeView;
import es.um.uschema.api.DataTypeView.PrimitiveDataType;
import es.um.uschema.api.DataTypeView.SetDataType;
import es.um.uschema.api.EntityView;
import es.um.uschema.api.KeyView;
import es.um.uschema.api.SchemaSummary;
import es.um.uschema.api.SchemaView;
import es.um.uschema.api.USchemaEditor;
import es.um.uschema.api.USchemaEditor.EntityEditor;
import es.um.uschema.api.USchemaLoader;

/**
 * Runnable demonstration of creating, editing, validating, batching/rolling back,
 * querying live, and saving U-Schema models using {@link USchemaEditor}.
 */
public final class ModelEditingExamples {

    /**
     * Result of modifying an existing schema and reloading the saved XMI file.
     */
    public record ModificationResult(SchemaView original, SchemaView modified, SchemaView reloaded) {
    }

    private ModelEditingExamples() {
    }

    public static void main(String[] args) throws IOException {
        Path schemasDir = args.length > 0
                ? Path.of(args[0])
                : Path.of("examples/schemas");
        if (args.length > 1) {
            System.out.println(buildReport(schemasDir, Path.of(args[1])));
            return;
        }

        Path tempDir = Files.createTempDirectory("uschema-model-editing-");
        try {
            System.out.println(buildReport(schemasDir, tempDir));
        } finally {
            Files.deleteIfExists(tempDir.resolve("biblioteca.xmi"));
            Files.deleteIfExists(tempDir.resolve("tienda_modificada.xmi"));
            Files.deleteIfExists(tempDir);
        }
    }

    /**
     * Creates a new {@code Biblioteca} model from scratch using {@link USchemaEditor#create(String)},
     * validates it with {@link USchemaEditor#validate()}, saves it to {@code outputFile}
     * with {@link USchemaEditor#save(Path)}, and reloads it with {@link USchemaLoader#load(Path)}.
     */
    public static SchemaView createAndSaveBiblioteca(Path outputFile) {
        USchemaEditor editor = USchemaEditor.create("Biblioteca");

        var autor = editor.addEntity("Autor")
                .setRoot(true)
                .setCount(120)
                .addAttribute("id", "String")
                .addAttribute("nombre", "String")
                .addAttribute("nacionalidad", "String", true)
                .addKey("pk_autor", "id");

        var libro = editor.addEntity("Libro")
                .setRoot(true);
        libro.variation(1)
                .setCount(450)
                .addAttribute("isbn", "String")
                .addAttribute("titulo", "String")
                .addAttribute("anio", "Int")
                .addAttribute("etiquetas", new SetDataType(new PrimitiveDataType("String")), true)
                .addKey("pk_libro", "isbn");
        libro.addVariation(2)
                .setCount(80)
                .addAttribute("isbn", "String")
                .addAttribute("titulo", "String")
                .addAttribute("anio", "Int")
                .addAttribute("idioma", "String")
                .addKey("pk_libro", "isbn");

        var prestamo = editor.addEntity("Prestamo")
                .setRoot(true)
                .setCount(900)
                .addAttribute("id", "String")
                .addAttribute("fechaPrestamo", "Date")
                .addAttribute("libroIsbn", "String")
                .addKey("pk_prestamo", "id");

        autor.addReference("libros", "Libro", 0, -1);
        libro.variation(1).addReference("autores", "Autor", 1, -1)
                .setReferenceOpposite("autores", "libros");
        libro.variation(2).addReference("autores", "Autor", 1, -1);
        autor.setReferenceOpposite("libros", "autores");
        prestamo.addReference("libro", "Libro", 1, 1)
                .setReferenceAttributes("libro", "libroIsbn");

        List<String> issues = editor.validate();
        if (!issues.isEmpty()) {
            throw new IllegalStateException("Error de validación de Biblioteca: " + issues);
        }
        editor.save(outputFile);
        return USchemaLoader.load(outputFile);
    }

    /**
     * Loads {@code tiendaXmi}, creates a modified copy using {@link USchemaEditor#from(SchemaView)}
     * with {@link USchemaEditor#batch(java.util.function.Consumer)} (adding {@code Cupon} and
     * updating {@code Cliente}), demonstrates {@link USchemaEditor#rollback()} on a provisional edit,
     * validates, saves to {@code outputFile}, and reloads without mutating {@code original}.
     */
    public static ModificationResult modifyTiendaAndReload(Path tiendaXmi, Path outputFile) {
        ExamplePaths.checkCopy(tiendaXmi, outputFile);
        SchemaView original = USchemaLoader.load(tiendaXmi);

        USchemaEditor editor = USchemaEditor.from(original);
        editor.batch(e -> {
            e.addEntity("Cupon")
                    .setRoot(true)
                    .setCount(50)
                    .addAttribute("codigo", "String")
                    .addAttribute("descuento", "Double")
                    .addAttribute("activo", "Boolean", true)
                    .addKey("pk_cupon", "codigo");
            e.findEntity("Cliente").orElseThrow()
                    .variation(1)
                    .addAttribute("telefono", "String", true)
                    .setAttributeOptional("email", false);
        });

        // Discard the provisional attribute while keeping the previous batch.
        editor.begin();
        try {
            var cliente = editor.findEntity("Cliente").orElseThrow();
            cliente.addAttribute("borrador", "String", true);
        } finally {
            editor.rollback();
        }

        List<String> issues = editor.validate();
        if (!issues.isEmpty()) {
            throw new IllegalStateException("Error de validación de Tienda: " + issues);
        }
        SchemaView modified = editor.snapshot();
        editor.save(outputFile);
        SchemaView reloaded = USchemaLoader.load(outputFile);
        return new ModificationResult(original, modified, reloaded);
    }

    /**
     * Runs both model creation and modification examples using live editor queries
     * and returns a formatted summary report.
     */
    public static String buildReport(Path schemasDir, Path outputDir) {
        Path store = outputDir.resolve("tienda_modificada.xmi");
        Path library = outputDir.resolve("biblioteca.xmi");
        ExamplePaths.checkCopy(schemasDir.resolve("tienda.xmi"), store);
        try {
            Files.createDirectories(outputDir);
            Path stage = Files.createTempDirectory(outputDir, ".models-");
            Path stagedStore = stage.resolve(store.getFileName());
            Path stagedLibrary = stage.resolve(library.getFileName());
            try {
                String report = prepareReport(schemasDir, stage);
                publish(stagedStore, store, stagedLibrary, library);
                return report;
            } finally {
                Files.deleteIfExists(stagedStore);
                Files.deleteIfExists(stagedLibrary);
                Files.deleteIfExists(stage);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("No se pudieron guardar los dos modelos en " + outputDir, ex);
        }
    }

    // Prepare both models before replacing either. Keep a recoverable copy of the
    // first destination until the second move succeeds.
    private static void publish(Path stagedStore, Path store, Path stagedLibrary, Path library)
            throws IOException {
        if (Files.isDirectory(store) || Files.isDirectory(library)) {
            throw new IOException("El destino de un modelo es un directorio.");
        }
        Path backup = stagedStore.resolveSibling("previous.xmi");
        boolean existing = Files.exists(store, java.nio.file.LinkOption.NOFOLLOW_LINKS);
        if (existing) {
            Files.move(store, backup);
        }
        try {
            Files.move(stagedStore, store);
            Files.move(stagedLibrary, library, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            if (existing) {
                Files.move(backup, store, StandardCopyOption.REPLACE_EXISTING);
            } else if (Files.notExists(stagedStore)) {
                Files.deleteIfExists(store);
            }
            throw ex;
        }
        Files.deleteIfExists(backup);
    }

    private static String prepareReport(Path schemasDir, Path outputDir) {
        StringBuilder out = new StringBuilder();

        Path tiendaOutput = outputDir.resolve("tienda_modificada.xmi");
        ModificationResult mod = modifyTiendaAndReload(schemasDir.resolve("tienda.xmi"), tiendaOutput);

        Path bibliotecaFile = outputDir.resolve("biblioteca.xmi");
        USchemaEditor bibEditor = USchemaEditor.from(createAndSaveBiblioteca(bibliotecaFile));
        SchemaSummary bibSummary = bibEditor.summary();

        out.append("=== 1. Creacion desde cero: ").append(bibEditor.getName()).append(" ===\n");
        out.append("Guardado y recargado desde: ").append(bibliotecaFile.getFileName()).append('\n');
        var bibEditorIssues = bibEditor.validate();
        out.append("Validacion: ").append(bibEditorIssues.isEmpty() ? "OK" : bibEditorIssues).append('\n');
        out.append(String.format("Resumen: entidades=%d, variaciones=%d, atributos=%d, referencias=%d%n",
                bibSummary.entityCount(),
                bibSummary.totalVariations(),
                bibSummary.totalAttributes(),
                bibSummary.totalReferences()));

        for (EntityEditor entity : bibEditor.entities()) {
            out.append(String.format(" - %s (attrs=%s, keys=%s, refs=%s)%n",
                    entity.getName(),
                    entity.attributes().stream().map(AttributeView::name).toList(),
                    entity.keys().stream().map(k -> k.name().orElse("-")).toList(),
                    entity.references().stream()
                            .map(r -> r.name() + "->" + r.targetEntity()
                                    + r.oppositeName().map(op -> " (opp=" + op + ")").orElse(""))
                            .toList()));
        }

        USchemaEditor tiendaEditor = USchemaEditor.from(mod.reloaded());

        out.append("\n=== 2. Modificacion de modelo existente: Tienda ===\n");
        out.append("Original: entidades=").append(mod.original().getSummary().entityCount())
                .append(", tiene Cupon=").append(mod.original().findEntity("Cupon").isPresent())
                .append(", Cliente.telefono=").append(mod.original().findEntity("Cliente").orElseThrow()
                        .findAttribute("telefono").isPresent())
                .append(", Cliente.email.optional=").append(mod.original().findEntity("Cliente").orElseThrow()
                        .findAttribute("email").orElseThrow().optional())
                .append('\n');

        EntityEditor reloadedCliente = tiendaEditor.findEntity("Cliente").orElseThrow();
        EntityEditor reloadedCupon = tiendaEditor.findEntity("Cupon").orElseThrow();
        var tiendaIssues = tiendaEditor.validate();
        out.append("Recargado (").append(tiendaOutput.getFileName()).append("): entidades=")
                .append(tiendaEditor.summary().entityCount())
                .append(", validacion=").append(tiendaIssues.isEmpty() ? "OK" : tiendaIssues)
                .append(", rollback(borrador)=").append(reloadedCliente.findAttribute("borrador").isEmpty())
                .append(", Cupon.keys=").append(reloadedCupon.keys().stream()
                        .map(KeyView::attributeNames).toList())
                .append(", Cliente.telefono=").append(reloadedCliente.findAttribute("telefono").isPresent())
                .append(", Cliente.email.optional=").append(reloadedCliente.findAttribute("email")
                        .orElseThrow().optional())
                .append('\n');

        return out.toString();
    }
}

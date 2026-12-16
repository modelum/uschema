package es.um.uschema.api.examples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import es.um.uschema.api.AggregateView;
import es.um.uschema.api.AttributeView;
import es.um.uschema.api.DataTypeView.MapDataType;
import es.um.uschema.api.DataTypeView.NullDataType;
import es.um.uschema.api.DataTypeView.PrimitiveDataType;
import es.um.uschema.api.DataTypeView.TupleDataType;
import es.um.uschema.api.KeyView;
import es.um.uschema.api.ReferenceView;
import es.um.uschema.api.RelationshipTypeView;
import es.um.uschema.api.SchemaSummary;
import es.um.uschema.api.SchemaView;
import es.um.uschema.api.USchemaEditor;
import es.um.uschema.api.USchemaEditor.EntityEditor;
import es.um.uschema.api.USchemaEditor.RelationshipTypeEditor;
import es.um.uschema.api.USchemaLoader;
import es.um.uschema.api.VariationView;

/**
 * Runnable demonstration of building a {@code Musica} U-Schema model using
 * {@link USchemaEditor}, persisting it as {@code .uschema} with {@link USchemaEditor#save(Path)},
 * reloading with {@link USchemaLoader#load(Path)}, evolving a copy with
 * {@link USchemaEditor#from(SchemaView)}, {@link USchemaEditor#batch(java.util.function.Consumer)},
 * and {@link USchemaEditor#rollback()}, and running live queries over:
 * multiple inheritance, composite and unnamed keys, foreign-key backing attributes,
 * {@code PMap}/{@code PTuple} and union types, self-references, homonymous aggregates,
 * repeated {@code variationId = 0}, and {@link RelationshipTypeView}.
 */
public final class MusicaExamples {

    private MusicaExamples() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) {
            System.out.println(buildReport(Path.of(args[0])));
            return;
        }

        Path tempDir = Files.createTempDirectory("uschema-musica-");
        try {
            System.out.println(buildReport(tempDir));
        } finally {
            Files.deleteIfExists(tempDir.resolve("musica.uschema"));
            Files.deleteIfExists(tempDir.resolve("evolucion/musica_evolucionada.uschema"));
            Files.deleteIfExists(tempDir.resolve("evolucion"));
            Files.deleteIfExists(tempDir);
        }
    }

    /**
     * Builds the {@code Musica} schema from scratch using {@link USchemaEditor#create(String)}
     * and validates it with {@link USchemaEditor#validate()}.
     */
    public static SchemaView buildMusicaSchema() {
        USchemaEditor editor = USchemaEditor.create("Musica");
        var str = new PrimitiveDataType("String");
        var integer = new PrimitiveDataType("Int");

        editor.addEntity("AudioPublicable")
                .setRoot(false)
                .setCount(400)
                .addAttribute("licencia", "String")
                .addAttribute("duracionSeg", "Int");

        editor.addEntity("ContenidoCatalogo")
                .setRoot(false)
                .setCount(350)
                .addAttribute("codigoIsrc", "String")
                .addAttribute("disponible", "Boolean")
                .addKey(null, "codigoIsrc");

        editor.addRelationshipType("COLABORA")
                .setCount(320)
                .addAttribute("rol", "String")
                .addAttribute("anioInicio", "Int");

        editor.addEntity("Artista")
                .setRoot(true)
                .setCount(200)
                .addAttribute("artistaId", "String")
                .addAttribute("nombre", "String")
                .addAttribute("enlaces", new MapDataType(str, str))
                .addKey("pk_artista", "artistaId")
                .addReference("colaboraCon", "Artista", 0, -1)
                .setReferenceFeaturedBy("colaboraCon", "COLABORA");

        var album = editor.addEntity("Album")
                .setRoot(true)
                .removeVariation(1);
        album.addVariation(0)
                .setCount(120)
                .addAttribute("albumId", "String")
                .addAttribute("titulo", "String")
                .addAttribute("anio", "Int")
                .addKey("pk_album", "albumId")
                .addReference("publicadoPor", "Artista", 1, -1);
        album.addVariation(0)
                .setCount(45)
                .addAttribute("albumId", "String")
                .addAttribute("titulo", "String")
                .addAttribute("anio", "Int")
                .addAttribute("edicionEspecial", "String")
                .addKey("pk_album", "albumId")
                .addReference("publicadoPor", "Artista", 1, -1);

        var pista = editor.addEntity("Pista")
                .setRoot(true)
                .setParents("AudioPublicable", "ContenidoCatalogo");
        pista.variation(1)
                .setCount(1500)
                .addAttribute("albumId", "String")
                .addAttribute("numeroPista", "Int")
                .addAttribute("titulo", "String")
                .addAttribute("formato", new TupleDataType(List.of(integer, str)))
                .addKey("pk_pista", "albumId", "numeroPista")
                .addReference("perteneceA", "Album", 1, 1)
                .setReferenceAttributes("perteneceA", "albumId")
                .addReference("remixDe", "Pista", 0, 1);
        pista.addVariation(2)
                .setCount(300)
                .addAttribute("albumId", "String")
                .addAttribute("numeroPista", "Int")
                .addAttribute("titulo", "String")
                .addAttribute("formato", NullDataType.INSTANCE)
                .addKey("pk_pista", "albumId", "numeroPista")
                .addReference("perteneceA", "Album", 1, 1)
                .setReferenceAttributes("perteneceA", "albumId");

        editor.addEntity("Episodio")
                .setRoot(false)
                .setParents("AudioPublicable")
                .setCount(250)
                .addAttribute("episodioId", "String")
                .addAttribute("podcast", "String")
                .addAttribute("numero", "Int")
                .addKey("pk_episodio", "episodioId");

        var playlist = editor.addEntity("Playlist")
                .setRoot(true);
        playlist.variation(1)
                .setCount(500)
                .addAttribute("playlistId", "String")
                .addAttribute("nombre", "String")
                .addKey("pk_playlist", "playlistId")
                .addAggregate("elementos", "Pista", 1, -1);
        playlist.addVariation(2)
                .setCount(150)
                .addAttribute("playlistId", "String")
                .addAttribute("nombre", "String")
                .addAttribute("publica", "Boolean")
                .addKey("pk_playlist", "playlistId")
                .addAggregate("elementos", "Episodio", 0, -1);

        List<String> issues = editor.validate();
        if (!issues.isEmpty()) {
            throw new IllegalStateException("Falló la validación de Musica: " + issues);
        }
        return editor.snapshot();
    }

    /**
     * Saves {@code schema} to {@code outputPath} with {@link USchemaEditor#save(Path)}
     * and reloads it with {@link USchemaLoader#load(Path)}.
     */
    public static SchemaView saveAndReload(SchemaView schema, Path outputPath) {
        USchemaEditor.from(schema).save(outputPath);
        return USchemaLoader.load(outputPath);
    }

    /**
     * Creates an evolved copy of {@code musica} using {@link USchemaEditor#from(SchemaView)}
     * and {@link USchemaEditor#batch(java.util.function.Consumer)} (adding {@code SelloDiscografico}
     * without mutating {@code musica}), demonstrates safe {@link USchemaEditor#rollback()}
     * on a provisional edit, validates, saves to {@code evolvedPath}, and reloads it.
     */
    public static SchemaView evolveSchema(SchemaView musica, Path evolvedPath) {
        USchemaEditor editor = USchemaEditor.from(musica);
        editor.batch(e -> e.addEntity("SelloDiscografico")
                .setRoot(true)
                .setCount(60)
                .addAttribute("selloId", "String")
                .addAttribute("nombre", "String")
                .addAttribute("pais", "String")
                .addKey("pk_sello", "selloId"));

        // Discard the provisional attribute while keeping the previous batch.
        editor.begin();
        try {
            editor.findEntity("Artista").orElseThrow().addAttribute("temporal", "String", true);
        } finally {
            editor.rollback();
        }

        List<String> issues = editor.validate();
        if (!issues.isEmpty()) {
            throw new IllegalStateException("Falló la validación de Musica tras la evolución: " + issues);
        }
        editor.save(evolvedPath);
        return USchemaLoader.load(evolvedPath);
    }

    /**
     * Builds, saves/reloads {@code musica.uschema}, evolves a copy into
     * {@code evolucion/musica_evolucionada.uschema}, and returns a formatted live-query report.
     */
    public static String buildReport(Path tempDir) {
        SchemaView original = buildMusicaSchema();
        Path musicaFile = tempDir.resolve("musica.uschema");
        Path evolvedFile = tempDir.resolve("evolucion/musica_evolucionada.uschema");

        SchemaView reloaded = saveAndReload(original, musicaFile);
        SchemaView evolved = evolveSchema(reloaded, evolvedFile);

        StringBuilder out = new StringBuilder();
        USchemaEditor musicaEditor = USchemaEditor.from(reloaded);
        appendSummary(out, musicaEditor, musicaFile);
        appendInheritanceAndReferences(out, musicaEditor);
        appendAggregatesAndVariations(out, musicaEditor, reloaded);
        appendEvolution(out, musicaEditor, USchemaEditor.from(evolved));
        return out.toString();
    }

    private static void appendSummary(StringBuilder out, USchemaEditor musicaEditor, Path musicaFile) {
        out.append("Guardado y recargado desde: ").append(musicaFile.getFileName()).append('\n');

        SchemaSummary summary = musicaEditor.summary();
        out.append("\n=== 1. Resumen de ").append(musicaEditor.getName()).append(" ===\n");
        var musicaEditorIssues = musicaEditor.validate();
        out.append("Validacion: ").append(musicaEditorIssues.isEmpty() ? "OK" : musicaEditorIssues).append('\n');
        out.append(String.format(
                "Resumen: entidades=%d (root=%d), relationshipTypes=%d, variaciones=%d, atributos=%d, refs=%d, agregados=%d%n",
                summary.entityCount(),
                summary.rootEntityCount(),
                summary.relationshipTypeCount(),
                summary.totalVariations(),
                summary.totalAttributes(),
                summary.totalReferences(),
                summary.totalAggregates()));
        out.append("Entidades raiz: ")
                .append(musicaEditor.rootEntities().stream().map(EntityEditor::getName).toList())
                .append('\n');
    }

    private static void appendInheritanceAndReferences(StringBuilder out, USchemaEditor musicaEditor) {
        EntityEditor pista = musicaEditor.findEntity("Pista").orElseThrow();
        EntityEditor episodio = musicaEditor.findEntity("Episodio").orElseThrow();
        out.append("\n=== 2. Herencia multiple en Pista y simple en Episodio ===\n");
        out.append("Pista.parents(): ").append(pista.parents()).append('\n');
        out.append("Pista atributos efectivos: ").append(formatAttributes(pista.effectiveAttributes())).append('\n');
        out.append("Pista claves efectivas: ").append(formatKeys(pista.effectiveKeys())).append('\n');
        out.append("Episodio.parents(): ").append(episodio.parents()).append('\n');

        AttributeView albumId = pista.findAttribute("albumId").orElseThrow();
        out.append("\n=== 3. Clave compuesta, clave sin nombre y backing attributes ===\n");
        out.append("Pista claves locales: ").append(formatKeys(pista.keys())).append('\n');
        out.append("Pista.albumId isKey=").append(albumId.key())
                .append(", isForeignKey=").append(albumId.isForeignKey())
                .append(", referencedEntities=").append(albumId.referencedEntities()).append('\n');

        EntityEditor artista = musicaEditor.findEntity("Artista").orElseThrow();
        AttributeView enlaces = artista.findAttribute("enlaces").orElseThrow();
        AttributeView formato = pista.findAttribute("formato").orElseThrow();
        out.append("\n=== 4. Tipos complejos (PMap, PTuple) y union ===\n");
        out.append("Artista.enlaces: ").append(enlaces.type().getDisplayName()).append('\n');
        out.append("Pista.formato (consolidado): ").append(formato.type().getDisplayName()).append('\n');

        ReferenceView remixDe = pista.references().stream()
                .filter(r -> r.name().equals("remixDe"))
                .findFirst().orElseThrow();
        ReferenceView colaboraCon = artista.references().stream()
                .filter(r -> r.name().equals("colaboraCon"))
                .findFirst().orElseThrow();
        RelationshipTypeEditor colabora = musicaEditor.findRelationshipType("COLABORA").orElseThrow();
        out.append("\n=== 5. Autorreferencias y RelationshipType COLABORA ===\n");
        out.append("Pista.remixDe -> ").append(remixDe.targetEntity())
                .append(" (").append(remixDe.cardinality().format()).append(")\n");
        out.append("Artista.colaboraCon -> ").append(colaboraCon.targetEntity())
                .append(" (").append(colaboraCon.cardinality().format()).append(")\n");
        out.append("COLABORA atributos: ").append(formatAttributes(colabora.attributes())).append('\n');
        out.append("COLABORA referencias: ")
                .append(colabora.referencingFeatures().stream()
                        .map(r -> r.sourceEntity() + "." + r.name() + "->" + r.targetEntity())
                        .toList())
                .append('\n');
    }

    private static void appendAggregatesAndVariations(StringBuilder out, USchemaEditor musicaEditor,
            SchemaView reloaded) {
        EntityEditor playlist = musicaEditor.findEntity("Playlist").orElseThrow();
        out.append("\n=== 6. Agregados homonimos en Playlist ===\n");
        for (AggregateView agg : playlist.aggregates()) {
            out.append(String.format(" - %s -> %s (%s, optional=%s, vars=%s)%n",
                    agg.name(),
                    agg.targetEntities(),
                    agg.cardinality().format(),
                    agg.optional(),
                    agg.variationIds()));
        }

        List<VariationView> albumZeroVars = reloaded.findEntity("Album").orElseThrow().findVariations(0);
        out.append("\n=== 7. Variaciones con variationId = 0 en Album ===\n");
        out.append("Album.findVariations(0).size()=").append(albumZeroVars.size())
                .append(" (ambiguedad=").append(albumZeroVars.size() > 1).append(")\n");
    }

    private static void appendEvolution(StringBuilder out, USchemaEditor musicaEditor, USchemaEditor evolvedEditor) {
        out.append("\n=== 8. Evolucion inmutable con USchemaEditor.from, batch y rollback ===\n");
        out.append("Original tiene SelloDiscografico: ")
                .append(musicaEditor.findEntity("SelloDiscografico").isPresent()).append('\n');
        out.append("Evolucionado tiene SelloDiscografico: ")
                .append(evolvedEditor.findEntity("SelloDiscografico").isPresent()).append('\n');
        out.append("Rollback limpio (Artista.temporal): ")
                .append(evolvedEditor.findEntity("Artista").orElseThrow()
                        .findAttribute("temporal").isEmpty()).append('\n');
        var evolvedEditorIssues = evolvedEditor.validate();
        out.append("Validacion evolucionado: ").append(evolvedEditorIssues.isEmpty() ? "OK" : evolvedEditorIssues).append('\n');
        out.append("Entidades evolucionado=").append(evolvedEditor.summary().entityCount()).append('\n');
    }

    private static List<String> formatAttributes(List<AttributeView> attributes) {
        return attributes.stream()
                .map(a -> a.name() + ":" + a.type().getDisplayName() + (a.optional() ? "?" : ""))
                .toList();
    }

    private static List<String> formatKeys(List<KeyView> keys) {
        return keys.stream()
                .map(k -> k.name().orElse("(sin nombre)") + k.attributeNames())
                .toList();
    }
}

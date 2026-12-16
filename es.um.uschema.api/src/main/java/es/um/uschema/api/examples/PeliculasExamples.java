package es.um.uschema.api.examples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import es.um.uschema.api.AttributeView;
import es.um.uschema.api.DataTypeView.ListDataType;
import es.um.uschema.api.DataTypeView.NullDataType;
import es.um.uschema.api.DataTypeView.PrimitiveDataType;
import es.um.uschema.api.DataTypeView.SetDataType;
import es.um.uschema.api.KeyView;
import es.um.uschema.api.ReferenceView;
import es.um.uschema.api.RelationView;
import es.um.uschema.api.SchemaSummary;
import es.um.uschema.api.SchemaView;
import es.um.uschema.api.USchemaEditor;
import es.um.uschema.api.USchemaEditor.EntityEditor;
import es.um.uschema.api.USchemaEditor.RelationshipTypeEditor;
import es.um.uschema.api.USchemaLoader;
import es.um.uschema.api.VariationView;

/**
 * Runnable demonstration of building a {@code Peliculas} U-Schema model from scratch
 * using {@link USchemaEditor}, validating and saving it directly with {@link USchemaEditor#save(Path)},
 * reloading it with {@link USchemaEditor#open(Path)}, and running live queries on
 * {@link EntityEditor} and {@link RelationshipTypeEditor}.
 */
public final class PeliculasExamples {

    private PeliculasExamples() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0) {
            Path outputXmi = Path.of(args[0]);
            System.out.println(buildReport(outputXmi));
            return;
        }

        Path tempDir = Files.createTempDirectory("uschema-peliculas-");
        Path outputXmi = tempDir.resolve("peliculas.xmi");
        try {
            System.out.println(buildReport(outputXmi));
        } finally {
            Files.deleteIfExists(outputXmi);
            Files.deleteIfExists(tempDir);
        }
    }

    private static USchemaEditor createPeliculasEditor() {
        USchemaEditor editor = USchemaEditor.create("Peliculas");

        editor.addEntity("Persona")
                .setRoot(true)
                .setCount(500)
                .addAttribute("id", "String")
                .addAttribute("nombre", "String")
                .addAttribute("nacionalidad", "String", true)
                .addKey("pk_persona", "id");

        editor.addEntity("Director")
                .setRoot(true)
                .setParents("Persona")
                .setCount(80)
                .addAttribute("premios", new ListDataType(new PrimitiveDataType("String")));

        var actor = editor.addEntity("Actor")
                .setRoot(true)
                .setParents("Persona")
                .setCount(420)
                .addAttribute("nombreArtistico", "String", true);

        editor.addEntity("Critica")
                .setRoot(false)
                .setCount(1200)
                .addAttribute("autor", "String")
                .addAttribute("puntuacion", "Int")
                .addAttribute("comentario", "String", true);

        var pelicula = editor.addEntity("Pelicula")
                .setRoot(true);
        pelicula.variation(1)
                .setCount(300)
                .addAttribute("titulo", "String")
                .addAttribute("anio", "Int")
                .addAttribute("duracionMin", "Int")
                .addAttribute("generos", new SetDataType(new PrimitiveDataType("String")))
                .addAttribute("taquilla", "Double")
                .addKey("pk_pelicula", "titulo", "anio")
                .addReference("dirigidaPor", "Director", 1, 1)
                .addReference("reparto", "Actor", 1, -1)
                .addAggregate("criticas", "Critica", 0, -1);
        pelicula.addVariation(2)
                .setCount(120)
                .addAttribute("titulo", "String")
                .addAttribute("anio", "Int")
                .addAttribute("duracionMin", "Int")
                .addAttribute("generos", new SetDataType(new PrimitiveDataType("String")))
                .addAttribute("taquilla", NullDataType.INSTANCE)
                .addAttribute("plataforma", "String")
                .addKey("pk_pelicula", "titulo", "anio")
                .addReference("dirigidaPor", "Director", 1, 1)
                .addReference("reparto", "Actor", 1, -1)
                .addAggregate("criticas", "Critica", 0, -1);

        editor.addRelationshipType("Participacion")
                .setCount(1500)
                .addAttribute("fechaRegistro", "Date");

        editor.addRelationshipType("ACTUA_EN")
                .setParents("Participacion")
                .setCount(1500)
                .addAttribute("personaje", "String")
                .addAttribute("protagonista", "Boolean");

        actor.addReference("actuaEn", "Pelicula", 1, -1)
                .setReferenceFeaturedBy("actuaEn", "ACTUA_EN")
                .setReferenceOpposite("actuaEn", "reparto");
        pelicula.setReferenceOpposite("reparto", "actuaEn");

        List<String> issues = editor.validate();
        if (!issues.isEmpty()) {
            throw new IllegalStateException("Falló la validación de Peliculas: " + issues);
        }
        return editor;
    }

    /**
     * Builds the {@code Peliculas} schema from scratch using {@link USchemaEditor#create(String)}.
     */
    public static SchemaView buildPeliculasSchema() {
        return createPeliculasEditor().snapshot();
    }

    /**
     * Builds the {@code Peliculas} schema, saves it to {@code outputXmi} with
     * {@link USchemaEditor#save(Path)}, and reloads it with {@link USchemaLoader#load(Path)}.
     */
    public static SchemaView createSaveAndReload(Path outputXmi) {
        USchemaEditor editor = createPeliculasEditor();
        editor.save(outputXmi);
        return USchemaLoader.load(outputXmi);
    }

    /**
     * Queries a {@code Peliculas} {@link SchemaView} by opening a {@link USchemaEditor} view over it.
     */
    public static String queryPeliculas(SchemaView peliculas) {
        return queryPeliculas(USchemaEditor.from(peliculas));
    }

    /**
     * Queries a {@code Peliculas} {@link USchemaEditor} directly and returns a formatted report
     * covering validation, summary, root vs embedded entities, variations, union types,
     * inherited features, relations, opposite references, {@link RelationshipTypeEditor} inheritance,
     * and searches.
     */
    public static String queryPeliculas(USchemaEditor peliculas) {
        StringBuilder out = new StringBuilder();

        appendSummary(out, peliculas);
        appendVariations(out, peliculas);
        appendInheritanceAndRelations(out, peliculas);
        appendRelationshipTypeAndSearches(out, peliculas);
        return out.toString();
    }

    private static void appendSummary(StringBuilder out, USchemaEditor peliculas) {
        SchemaSummary summary = peliculas.summary();
        out.append("=== 1. Resumen de ").append(peliculas.getName()).append(" ===\n");
        var peliculasIssues = peliculas.validate();
        out.append("Validacion: ").append(peliculasIssues.isEmpty() ? "OK" : peliculasIssues).append('\n');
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
                .append(peliculas.rootEntities().stream().map(EntityEditor::getName).toList())
                .append('\n');
        EntityEditor critica = peliculas.findEntity("Critica").orElseThrow();
        out.append("Critica.isRoot(): ").append(critica.isRoot()).append('\n');
    }

    private static void appendVariations(StringBuilder out, USchemaEditor peliculas) {
        EntityEditor pelicula = peliculas.findEntity("Pelicula").orElseThrow();
        out.append("\n=== 2. Variaciones y tipos union en Pelicula ===\n");
        for (VariationView var : peliculas.snapshot().findEntity("Pelicula").orElseThrow().getVariations()) {
            out.append(String.format(" - var %d (count=%d): attrs=%s%n",
                    var.getVariationId(),
                    var.getCount(),
                    var.getAttributes().stream()
                            .map(a -> a.name() + ":" + a.type().getDisplayName())
                            .toList()));
        }
        AttributeView taquilla = pelicula.findAttribute("taquilla").orElseThrow();
        AttributeView plataforma = pelicula.findAttribute("plataforma").orElseThrow();
        out.append("Consolidado taquilla: ").append(taquilla.type().getDisplayName())
                .append(" (optional=").append(taquilla.optional()).append(")\n");
        out.append("Consolidado plataforma: ").append(plataforma.type().getDisplayName())
                .append(" (optional=").append(plataforma.optional()).append(")\n");
    }

    private static void appendInheritanceAndRelations(StringBuilder out, USchemaEditor peliculas) {
        EntityEditor pelicula = peliculas.findEntity("Pelicula").orElseThrow();
        EntityEditor actor = peliculas.findEntity("Actor").orElseThrow();
        out.append("\n=== 3. Herencia en Actor (de Persona) ===\n");
        out.append("Atributos locales: ").append(formatAttributes(actor.attributes())).append('\n');
        out.append("Atributos efectivos: ").append(formatAttributes(actor.effectiveAttributes())).append('\n');
        out.append("Claves locales: ").append(formatKeys(actor.keys())).append('\n');
        out.append("Claves efectivas: ").append(formatKeys(actor.effectiveKeys())).append('\n');

        out.append("\n=== 4. Relaciones de Pelicula y opuestos ===\n");
        for (RelationView rel : pelicula.relations()) {
            out.append(String.format(" - [%s | %s] %s --(%s, %s)--> %s%n",
                    rel.direction(),
                    rel.kind(),
                    rel.sourceEntity(),
                    rel.name(),
                    rel.cardinality().format(),
                    rel.targetEntity()));
        }
        ReferenceView reparto = pelicula.references().stream()
                .filter(r -> r.name().equals("reparto"))
                .findFirst().orElseThrow();
        ReferenceView actuaEn = actor.references().stream()
                .filter(r -> r.name().equals("actuaEn"))
                .findFirst().orElseThrow();
        out.append("Pelicula.reparto opposite=").append(reparto.oppositeName().orElse("-")).append('\n');
        out.append("Actor.actuaEn opposite=").append(actuaEn.oppositeName().orElse("-")).append('\n');
    }

    private static void appendRelationshipTypeAndSearches(StringBuilder out, USchemaEditor peliculas) {
        RelationshipTypeEditor actuaEnRel = peliculas.findRelationshipType("ACTUA_EN").orElseThrow();
        out.append("\n=== 5. RelationshipType ").append(actuaEnRel.getName()).append(" ===\n");
        out.append("Padres: ").append(actuaEnRel.parents()).append('\n');
        out.append("Atributos locales: ").append(formatAttributes(actuaEnRel.attributes())).append('\n');
        out.append("Atributos efectivos: ").append(formatAttributes(actuaEnRel.effectiveAttributes())).append('\n');
        out.append("Referencias que la usan: ")
                .append(actuaEnRel.referencingFeatures().stream()
                        .map(r -> r.sourceEntity() + "." + r.name() + "->" + r.targetEntity())
                        .toList())
                .append('\n');

        out.append("\n=== 6. Busquedas ===\n");
        List<String> byTaquilla = peliculas.searchEntitiesByNameOrFeature("taquilla").stream()
                .map(EntityEditor::getName)
                .toList();
        List<String> byPuntuacion = peliculas.searchEntitiesByNameOrFeature("puntuacion").stream()
                .map(EntityEditor::getName)
                .toList();
        out.append("searchEntitiesByNameOrFeature(\"taquilla\"): ").append(byTaquilla).append('\n');
        out.append("searchEntitiesByNameOrFeature(\"puntuacion\"): ").append(byPuntuacion).append('\n');
    }

    /**
     * Creates, saves, and reopens the {@code Peliculas} schema at {@code outputXmi},
     * then returns the formatted live query report.
     */
    public static String buildReport(Path outputXmi) {
        createPeliculasEditor().save(outputXmi);
        USchemaEditor reopened = USchemaEditor.open(outputXmi);
        return "Guardado y recargado desde: " + outputXmi.getFileName() + "\n\n" + queryPeliculas(reopened);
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

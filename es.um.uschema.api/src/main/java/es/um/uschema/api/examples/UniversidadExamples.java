package es.um.uschema.api.examples;

import java.nio.file.Path;
import java.util.List;

import es.um.uschema.api.AttributeView;
import es.um.uschema.api.EntityView;
import es.um.uschema.api.KeyView;
import es.um.uschema.api.ReferenceView;
import es.um.uschema.api.RelationView;
import es.um.uschema.api.RelationshipTypeView;
import es.um.uschema.api.SchemaRepository;
import es.um.uschema.api.SchemaSummary;
import es.um.uschema.api.SchemaTypeView;
import es.um.uschema.api.SchemaView;
import es.um.uschema.api.USchemaLoader;
import es.um.uschema.api.VariationView;

/**
 * Runnable demonstration of {@code es.um.uschema.api} using the
 * {@code Universidad} schema ({@code examples/schemas/universidad.xmi}).
 *
 * <p>Covers loading via {@link USchemaLoader} and {@link SchemaRepository},
 * {@link SchemaSummary}, root vs embedded entities, structural variations,
 * union and collection data types, inherited attributes and keys,
 * bidirectional/inferred opposite references, {@link RelationshipTypeView}
 * inheritance, and entity/feature search.
 */
public final class UniversidadExamples {

    private UniversidadExamples() {
    }

    public static void main(String[] args) {
        Path schemasDir = args.length > 0
                ? Path.of(args[0])
                : Path.of("examples/schemas");

        System.out.println(buildReport(schemasDir));
    }

    /**
     * Loads {@code Universidad} directly and via {@link SchemaRepository} and
     * formats a full walkthrough of the query API capabilities.
     */
    public static String buildReport(Path schemasDir) {
        StringBuilder out = new StringBuilder();

        // 1. Carga directa con USchemaLoader y por directorio con SchemaRepository
        SchemaView directUniversidad = USchemaLoader.load(schemasDir.resolve("universidad.xmi"));
        SchemaRepository repo = SchemaRepository.fromDirectory(schemasDir);
        SchemaView universidad = repo.findSchema(directUniversidad.getName()).orElseThrow();

        out.append("=== 1. Repositorio y Resumen de ").append(universidad.getName()).append(" ===\n");
        out.append("Esquemas en repositorio: ").append(repo.getSchemaNames()).append('\n');

        SchemaSummary summary = universidad.getSummary();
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
                .append(universidad.getRootEntities().stream().map(EntityView::getName).toList())
                .append('\n');

        // 2. Variaciones, tipos union y colecciones en Estudiante
        EntityView estudiante = universidad.findEntity("Estudiante").orElseThrow();
        out.append("\n=== 2. Variaciones y tipos en Estudiante ===\n");
        out.append("findVariation(1): count=")
                .append(estudiante.findVariation(1).orElseThrow().getCount())
                .append('\n');
        out.append("findVariations(2).size()=")
                .append(estudiante.findVariations(2).size())
                .append('\n');
        for (VariationView var : estudiante.getVariations()) {
            out.append(String.format(" - var %d (count=%d): attrs=%s%n",
                    var.getVariationId(),
                    var.getCount(),
                    var.getAttributes().stream()
                            .map(a -> a.name() + ":" + a.type().getDisplayName())
                            .toList()));
        }

        // 3. Atributos y claves locales vs efectivos (herencia de Persona)
        out.append("\n=== 3. Local vs Efectivo (herencia) en Estudiante ===\n");
        out.append("Atributos locales: ")
                .append(formatAttributes(estudiante.getAttributes()))
                .append('\n');
        out.append("Atributos efectivos: ")
                .append(formatAttributes(estudiante.getEffectiveAttributes()))
                .append('\n');
        out.append("Claves locales: ")
                .append(formatKeys(estudiante.getKeys()))
                .append('\n');
        out.append("Claves efectivas: ")
                .append(formatKeys(estudiante.getEffectiveKeys()))
                .append('\n');

        // 4. Relaciones (salientes, entrantes, herencia) y entidades relacionadas
        EntityView persona = universidad.findEntity("Persona").orElseThrow();
        out.append("\n=== 4. Relaciones de Persona ===\n");
        for (RelationView rel : persona.getRelations()) {
            out.append(String.format(" - [%s | %s] %s --(%s, %s)--> %s%n",
                    rel.direction(),
                    rel.kind(),
                    rel.sourceEntity(),
                    rel.name(),
                    rel.cardinality().format(),
                    rel.targetEntity()));
        }
        out.append("Entidades relacionadas con Persona: ")
                .append(persona.getRelatedEntities().stream().map(EntityView::getName).toList())
                .append('\n');

        // 5. Opuestos de referencias (simetria unilateral)
        EntityView departamento = universidad.findEntity("Departamento").orElseThrow();
        EntityView profesor = universidad.findEntity("Profesor").orElseThrow();
        out.append("\n=== 5. Referencias opuestas ===\n");
        for (ReferenceView ref : profesor.getReferences()) {
            out.append(String.format(" - Profesor.%s -> %s (opposite=%s)%n",
                    ref.name(), ref.targetEntity(), ref.oppositeName().orElse("-")));
        }
        for (ReferenceView ref : departamento.getReferences()) {
            out.append(String.format(" - Departamento.%s -> %s (opposite=%s)%n",
                    ref.name(), ref.targetEntity(), ref.oppositeName().orElse("-")));
        }

        // 6. RelationshipType y su jerarquia
        RelationshipTypeView matricula = universidad.findRelationshipType("MATRICULA").orElseThrow();
        out.append("\n=== 6. RelationshipType ").append(matricula.getName()).append(" ===\n");
        out.append("Padres: ")
                .append(matricula.getParents().stream().map(SchemaTypeView::getName).toList())
                .append('\n');
        out.append("Atributos locales: ")
                .append(formatAttributes(matricula.getAttributes()))
                .append('\n');
        out.append("Atributos efectivos: ")
                .append(formatAttributes(matricula.getEffectiveAttributes()))
                .append('\n');
        out.append("Referencias que la usan: ")
                .append(matricula.getReferencingFeatures().stream()
                        .map(r -> r.sourceEntity() + "." + r.name() + "->" + r.targetEntity())
                        .toList())
                .append('\n');

        // 7. Busquedas por nombre y por feature
        out.append("\n=== 7. Busquedas ===\n");
        List<String> byName = universidad.searchEntities("prof").stream()
                .map(EntityView::getName)
                .toList();
        List<String> byFeature = universidad.searchEntitiesByNameOrFeature("coordenadas").stream()
                .map(EntityView::getName)
                .toList();
        out.append("searchEntities(\"prof\"): ").append(byName).append('\n');
        out.append("searchEntitiesByNameOrFeature(\"coordenadas\"): ").append(byFeature).append('\n');

        return out.toString();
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

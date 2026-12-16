package es.um.uschema.api.examples;

import java.nio.file.Path;
import java.util.List;

import es.um.uschema.api.AttributeView;
import es.um.uschema.api.EntityView;
import es.um.uschema.api.KeyView;
import es.um.uschema.api.RelationView;
import es.um.uschema.api.RelationshipTypeView;
import es.um.uschema.api.SchemaRepository;
import es.um.uschema.api.SchemaSummary;
import es.um.uschema.api.SchemaView;
import es.um.uschema.api.VariationView;

/**
 * Runnable demonstration of {@code es.um.uschema.api} covering all queries
 * needed by the MCP Server TFG (listing schemas, listing entities, describing an entity,
 * inspecting outgoing/incoming relationships, searching entities, and summarizing schemas).
 */
public final class QueryApiExamples {

    public static void main(String[] args) {
        Path schemasDir = args.length > 0
                ? Path.of(args[0])
                : Path.of("examples/schemas");

        // 1. listar_esquemas()
        SchemaRepository repo = SchemaRepository.fromDirectory(schemasDir);
        System.out.println("=== 1. Esquemas disponibles ===");
        System.out.println(repo.getSchemaNames());

        // 2. obtener_entidades("Tienda")
        SchemaView tienda = repo.findSchema("Tienda").orElseThrow(() ->
                new IllegalArgumentException("No se encontró el esquema Tienda en " + schemasDir.toAbsolutePath()));
        System.out.println("\n=== 2. Entidades de " + tienda.getName() + " ===");
        for (EntityView entity : tienda.getEntities()) {
            System.out.printf(" - %s (root=%s, variaciones=%d)%n",
                    entity.getName(), entity.isRoot(), entity.getVariationCount());
        }

        // 3. describir_entidad("Tienda", "Pedido")
        EntityView pedido = tienda.findEntity("Pedido").orElseThrow();
        System.out.println("\n=== 3. Descripcion de " + pedido.getName() + " ===");
        System.out.println("Atributos consolidados:");
        for (AttributeView attr : pedido.getAttributes()) {
            System.out.printf(" - %s : %s (optional=%s, key=%s, fk=%s, vars=%s)%n",
                    attr.name(),
                    attr.type().getDisplayName(),
                    attr.optional(),
                    attr.key(),
                    attr.referencedEntities(),
                    attr.variationIds());
        }
        System.out.println("Claves:");
        for (KeyView key : pedido.getKeys()) {
            System.out.printf(" - %s: %s%n", key.name().orElse("(sin nombre)"), key.attributeNames());
        }
        System.out.println("Detalle por variacion:");
        for (VariationView var : pedido.getVariations()) {
            System.out.printf(" - var %d (count=%d): %d atributos, %d refs, %d agregados%n",
                    var.getVariationId(),
                    var.getCount(),
                    var.getAttributes().size(),
                    var.getReferences().size(),
                    var.getAggregates().size());
        }

        // 4. obtener_relaciones("Tienda", "Cliente") -> incluye salientes y entrantes
        EntityView cliente = tienda.findEntity("Cliente").orElseThrow();
        System.out.println("\n=== 4. Relaciones de " + cliente.getName() + " ===");
        for (RelationView rel : cliente.getRelations()) {
            System.out.printf(" - [%s | %s] %s --(%s, %s)--> %s%n",
                    rel.direction(),
                    rel.kind(),
                    rel.sourceEntity(),
                    rel.name(),
                    rel.cardinality().format(),
                    rel.targetEntity());
        }

        // 5. buscar_entidades("Tienda", "client")
        List<EntityView> matches = tienda.searchEntities("client");
        System.out.println("\n=== 5. Busqueda 'client' en " + tienda.getName() + " ===");
        System.out.println(matches.stream().map(EntityView::getName).toList());

        // 6. resumir_esquema("Tienda")
        SchemaSummary summary = tienda.getSummary();
        System.out.println("\n=== 6. Resumen de " + summary.schemaName() + " ===");
        System.out.printf("Entidades=%d (root=%d), RelationshipTypes=%d, Variaciones=%d, Atributos=%d, Refs=%d, Agregados=%d%n",
                summary.entityCount(),
                summary.rootEntityCount(),
                summary.relationshipTypeCount(),
                summary.totalVariations(),
                summary.totalAttributes(),
                summary.totalReferences(),
                summary.totalAggregates());

        // 7. Ejemplo de grafo con RelationshipType (RedSocial)
        repo.findSchema("RedSocial").ifPresent(redSocial -> {
            System.out.println("\n=== 7. Tipos de relacion en " + redSocial.getName() + " ===");
            for (RelationshipTypeView relType : redSocial.getRelationshipTypes()) {
                System.out.printf(" - %s: atributos=%s, usada en refs=%s%n",
                        relType.getName(),
                        relType.getAttributes().stream().map(a -> a.name() + ":" + a.type().getDisplayName()).toList(),
                        relType.getReferencingFeatures().stream()
                                .map(r -> r.sourceEntity() + "." + r.name() + "->" + r.targetEntity())
                                .toList());
            }
        });
    }
}

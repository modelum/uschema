package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class USchemaQueryApiTest {

    private static final Path EXAMPLES_DIR = Path.of("examples/schemas");

    private static SchemaRepository repository;
    private static SchemaView tienda;
    private static SchemaView redSocial;

    @BeforeAll
    static void loadSchemas() {
        repository = SchemaRepository.fromDirectory(EXAMPLES_DIR);
        tienda = repository.findSchema("Tienda").orElseThrow();
        redSocial = repository.findSchema("RedSocial").orElseThrow();
    }

    @Test
    void repositoryListsAndFindsSchemasCaseInsensitively() {
        assertEquals(3, repository.size());
        assertEquals(List.of("RedSocial", "Tienda", "Universidad"), repository.getSchemaNames());
        assertTrue(repository.contains("tienda"));
        assertTrue(repository.findSchema("REDSOCIAL").isPresent());
        assertTrue(repository.findSchema("universidad").isPresent());
        assertTrue(repository.findSchema("Desconocido").isEmpty());
    }

    @Test
    void schemaViewListsEntitiesAndRoots() {
        List<String> allNames = tienda.getEntities().stream().map(EntityView::getName).toList();
        assertEquals(List.of("Cliente", "Pedido", "Producto", "Direccion", "ClienteVIP"), allNames);

        List<String> rootNames = tienda.getRootEntities().stream().map(EntityView::getName).toList();
        assertEquals(List.of("Cliente", "Pedido", "Producto", "ClienteVIP"), rootNames);

        assertTrue(tienda.findEntity("pedido").isPresent());
        assertTrue(tienda.findEntity("Inexistente").isEmpty());
    }

    @Test
    void entityViewConsolidatesAttributesAcrossVariations() {
        EntityView pedido = tienda.findEntity("Pedido").orElseThrow();
        assertEquals(2, pedido.getVariationCount());

        AttributeView id = pedido.findAttribute("id").orElseThrow();
        assertEquals("String", id.type().getDisplayName());
        assertTrue(id.key());
        assertFalse(id.optional());
        assertEquals(List.of(1, 2), id.variationIds());

        // Present only in variation 2 -> consolidated as optional across the entity
        AttributeView cupon = pedido.findAttribute("cuponDescuento").orElseThrow();
        assertTrue(cupon.optional());
        assertEquals(List.of(2), cupon.variationIds());

        AttributeView clienteId = pedido.findAttribute("clienteId").orElseThrow();
        assertTrue(clienteId.isForeignKey());
        assertEquals(List.of("Cliente"), clienteId.referencedEntities());

        // Per-variation inspection
        VariationView var1 = pedido.findVariation(1).orElseThrow();
        assertEquals(4200L, var1.getCount());
        assertTrue(var1.findAttribute("cuponDescuento").isEmpty());

        VariationView var2 = pedido.findVariation(2).orElseThrow();
        assertEquals(800L, var2.getCount());
        assertFalse(var2.findAttribute("cuponDescuento").orElseThrow().optional());
    }

    @Test
    void entityViewExposesOutgoingAndIncomingRelations() {
        EntityView cliente = tienda.findEntity("Cliente").orElseThrow();

        // Outgoing: Aggregate direccion -> Direccion (0..1)
        List<RelationView> outgoing = cliente.getOutgoingRelations();
        assertEquals(1, outgoing.size());
        RelationView dirRel = outgoing.getFirst();
        assertEquals(RelationKind.AGGREGATE, dirRel.kind());
        assertEquals(RelationDirection.OUTGOING, dirRel.direction());
        assertEquals("Direccion", dirRel.targetEntity());
        assertEquals("0..1", dirRel.cardinality().format());

        // Incoming: Reference Pedido -> Cliente (1..1), Inheritance ClienteVIP -> Cliente
        List<RelationView> incoming = cliente.getIncomingRelations();
        assertEquals(2, incoming.size());
        assertTrue(incoming.stream().anyMatch(r ->
                r.kind() == RelationKind.REFERENCE
                        && r.sourceEntity().equals("Pedido")
                        && r.cardinality().format().equals("1..1")));
        assertTrue(incoming.stream().anyMatch(r ->
                r.kind() == RelationKind.INHERITANCE
                        && r.sourceEntity().equals("ClienteVIP")));

        List<String> relatedNames = cliente.getRelatedEntities().stream().map(EntityView::getName).toList();
        assertEquals(List.of("Direccion", "Pedido", "ClienteVIP"), relatedNames);
    }

    @Test
    void inheritanceHierarchyWorksBothWays() {
        EntityView cliente = tienda.findEntity("Cliente").orElseThrow();
        EntityView clienteVip = tienda.findEntity("ClienteVIP").orElseThrow();

        assertEquals(List.of("Cliente"), clienteVip.getParents().stream().map(SchemaTypeView::getName).toList());
        assertEquals(List.of("ClienteVIP"), cliente.getSubtypes().stream().map(SchemaTypeView::getName).toList());
    }

    @Test
    void dataTypesFormatAndMatchCorrectly() {
        EntityView producto = tienda.findEntity("Producto").orElseThrow();

        DataTypeView etiquetasType = producto.findAttribute("etiquetas").orElseThrow().type();
        assertEquals(DataTypeKind.LIST, etiquetasType.getKind());
        assertEquals("PList<String>", etiquetasType.getDisplayName());
        assertTrue(etiquetasType.isCollection());

        DataTypeView especType = producto.findAttribute("especificaciones").orElseThrow().type();
        assertEquals(DataTypeKind.MAP, especType.getKind());
        assertEquals("PMap<String, String>", especType.getDisplayName());

        EntityView usuario = redSocial.findEntity("Usuario").orElseThrow();
        assertEquals("PSet<String>", usuario.findAttribute("intereses").orElseThrow().type().getDisplayName());

        EntityView publicacion = redSocial.findEntity("Publicacion").orElseThrow();
        DataTypeView coordsType = publicacion.findAttribute("coordenadas").orElseThrow().type();
        assertEquals("PTuple<Double, Double>", coordsType.getDisplayName());
        assertInstanceOf(DataTypeView.TupleDataType.class, coordsType);
    }

    @Test
    void graphRelationshipTypeIsIndexedWithReferencingFeatures() {
        RelationshipTypeView sigue = redSocial.findRelationshipType("SIGUE").orElseThrow();
        assertEquals(2, sigue.getAttributes().size());
        assertEquals("Date", sigue.findAttribute("desde").orElseThrow().type().getDisplayName());
        assertEquals("Boolean", sigue.findAttribute("notificaciones").orElseThrow().type().getDisplayName());

        assertEquals(1, sigue.getReferencingFeatures().size());
        ReferenceView ref = sigue.getReferencingFeatures().getFirst();
        assertEquals("Usuario", ref.sourceEntity());
        assertEquals("Usuario", ref.targetEntity());
        assertEquals("0..*", ref.cardinality().format());
        assertEquals(List.of("SIGUE"), ref.featuredByRelationshipTypes());
    }

    @Test
    void searchAndSummaryWorkAsExpected() {
        List<String> byName = tienda.searchEntities("client").stream().map(EntityView::getName).toList();
        assertEquals(List.of("Cliente", "ClienteVIP"), byName);

        List<String> byFeature = tienda.searchEntitiesByNameOrFeature("sku").stream().map(EntityView::getName).toList();
        assertEquals(List.of("Producto"), byFeature);

        SchemaSummary summary = tienda.getSummary();
        assertEquals("Tienda", summary.schemaName());
        assertEquals(5, summary.entityCount());
        assertEquals(4, summary.rootEntityCount());
        assertEquals(0, summary.relationshipTypeCount());
        assertEquals(6, summary.totalVariations());
        assertEquals(2, summary.totalReferences());
        assertEquals(2, summary.totalAggregates());
    }

    @Test
    void loadFromInputStreamAndErrorCases() throws IOException {
        try (InputStream in = Files.newInputStream(EXAMPLES_DIR.resolve("tienda.xmi"))) {
            SchemaView loaded = USchemaLoader.load(in, "tienda.xmi");
            assertEquals("Tienda", loaded.getName());
            assertEquals(5, loaded.getEntities().size());
        }

        assertThrows(USchemaLoadException.class, () -> USchemaLoader.load(Path.of("no_existe.xmi")));
        assertThrows(USchemaLoadException.class, () -> SchemaRepository.fromDirectory(Path.of("carpeta_inexistente")));
    }
}

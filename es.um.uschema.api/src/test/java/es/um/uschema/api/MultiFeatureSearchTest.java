package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import es.um.uschema.api.USchemaEditor.EntityEditor;
import es.um.uschema.api.USchemaEditor.RelationshipTypeEditor;

class MultiFeatureSearchTest {

    @Test
    void entitiesWithFeaturesMatchesMixedFeatureKindsAcrossVariations() {
        var editor = USchemaEditor.create("Shop");
        var customer = editor.addEntity("Customer");
        customer.addAttribute("id", "Long").addKey("pk_customer", "id");
        customer.addVariation(2).addAttribute("email", "String", true);

        var orderLine = editor.addEntity("OrderLine");
        orderLine.addAttribute("sku", "String").addAttribute("qty", "Integer");

        var order = editor.addEntity("Order");
        order.addAttribute("id", "Long")
                .addKey("pk_order", "id")
                .addReference("buyer", "Customer", 1, 1)
                .addAggregate("lines", "OrderLine", 1, -1);

        var view = editor.snapshot();

        assertEquals(List.of("Customer"),
                view.entitiesWithFeatures("pk_customer", "email").stream()
                        .map(EntityView::getName).toList());
        assertEquals(List.of("Order"),
                view.entitiesWithFeatures(List.of("id", "pk_order", "buyer", "lines")).stream()
                        .map(EntityView::getName).toList());
        assertEquals(List.of("Customer", "Order"),
                view.entitiesWithFeatures("id").stream()
                        .map(EntityView::getName).toList());
        assertTrue(view.entitiesWithFeatures("id", "missing").isEmpty());
    }

    @Test
    void entitiesWithAttributesAndEffectiveAttributesRespectInheritance() {
        var schema = USchemaLoader.load(Path.of("examples/schemas/tienda.xmi"));

        // Local attributes: Cliente has nombre and email; ClienteVIP inherits nombre/email and declares nivelFidelidad.
        assertEquals(List.of("Cliente"),
                schema.entitiesWithAttributes("nombre", "email").stream()
                        .map(EntityView::getName).toList());
        assertTrue(schema.entitiesWithAttributes("nombre", "nivelFidelidad").isEmpty());

        assertEquals(List.of("ClienteVIP"),
                schema.entitiesWithEffectiveAttributes("nombre", "email", "nivelFidelidad").stream()
                        .map(EntityView::getName).toList());
        assertEquals(List.of("ClienteVIP"),
                schema.entitiesWithEffectiveAttributes(List.of("NOMBRE", "NIVELFIDELIDAD")).stream()
                        .map(EntityView::getName).toList());
    }

    @Test
    void relationshipTypesAndEditorExposeMultiFeatureQueries() {
        var editor = USchemaEditor.create("Graph");
        var person = editor.addEntity("Person").addAttribute("name", "String");

        var baseEdge = editor.addRelationshipType("Interaction")
                .addAttribute("createdAt", "Date")
                .addKey("pk_edge", "createdAt");
        var follows = editor.addRelationshipType("Follows")
                .addParent("Interaction")
                .addAttribute("weight", "Double")
                .addReference("target", "Person", 1, 1);

        assertEquals(List.of("Follows"),
                editor.relationshipTypesWithFeatures("weight", "target").stream()
                        .map(RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Follows"),
                editor.relationshipTypesWithAttributes(List.of("weight")).stream()
                        .map(RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Follows"),
                editor.relationshipTypesWithEffectiveAttributes("createdAt", "weight").stream()
                        .map(RelationshipTypeEditor::getName).toList());
        assertEquals(List.of("Person"),
                editor.entitiesWithAttributes("name").stream()
                        .map(EntityEditor::getName).toList());
        assertEquals(List.of("Person"),
                editor.entitiesWithEffectiveAttributes("name").stream()
                        .map(EntityEditor::getName).toList());

        assertNotNull(person);
        assertNotNull(baseEdge);
        assertNotNull(follows);
    }

    @Test
    void multiReferencesAggregatesAndKeysWorkForEntitiesAndRelationshipTypes() {
        var editor = USchemaEditor.create("Commerce");
        var customer = editor.addEntity("Customer")
                .addAttribute("id", "Long")
                .addAttribute("code", "String")
                .addKey("pk_id", "id")
                .addKey("uk_code", "code");
        var product = editor.addEntity("Product")
                .addAttribute("sku", "String")
                .addKey("pk_sku", "sku");
        var order = editor.addEntity("Order")
                .addAttribute("id", "Long")
                .addAttribute("tag", "String")
                .addKey("pk_order", "id")
                .addKey("uk_tag", "tag")
                .addReference("buyer", "Customer", 1, 1)
                .addReference("mainItem", "Product", 1, 1)
                .addAggregate("items", "Product", 1, -1)
                .addAggregate("billing", "Customer", 1, 1);

        var shipment = editor.addRelationshipType("Shipment")
                .addAttribute("code", "String")
                .addAttribute("carrierId", "Long")
                .addKey("pk_ship", "code")
                .addKey("uk_carrier", "carrierId")
                .addReference("fromOrder", "Order", 1, 1)
                .addReference("toCustomer", "Customer", 1, 1)
                .addAggregate("packages", "Product", 1, -1)
                .addAggregate("recipient", "Customer", 1, 1);

        var view = editor.snapshot();

        assertEquals(List.of("Order"),
                view.entitiesWithReferences("buyer", "mainItem").stream().map(EntityView::getName).toList());
        assertEquals(List.of("Order"),
                editor.entitiesWithReferences(List.of("BUYER", "MAINITEM")).stream().map(EntityEditor::getName).toList());

        assertEquals(List.of("Order"),
                view.entitiesWithAggregates("items", "billing").stream().map(EntityView::getName).toList());
        assertEquals(List.of("Order"),
                editor.entitiesWithAggregates(List.of("items", "billing")).stream().map(EntityEditor::getName).toList());

        assertEquals(List.of("Customer"),
                view.entitiesWithKeys("pk_id", "uk_code").stream().map(EntityView::getName).toList());
        assertEquals(List.of("Order"),
                editor.entitiesWithKeys(List.of("pk_order", "uk_tag")).stream().map(EntityEditor::getName).toList());

        assertEquals(List.of("Shipment"),
                view.relationshipTypesWithReferences("fromOrder", "toCustomer").stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Shipment"),
                editor.relationshipTypesWithReferences(List.of("fromOrder", "toCustomer")).stream()
                        .map(RelationshipTypeEditor::getName).toList());

        assertEquals(List.of("Shipment"),
                view.relationshipTypesWithAggregates("packages", "recipient").stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Shipment"),
                editor.relationshipTypesWithAggregates(List.of("packages", "recipient")).stream()
                        .map(RelationshipTypeEditor::getName).toList());

        assertEquals(List.of("Shipment"),
                view.relationshipTypesWithKeys("pk_ship", "uk_carrier").stream()
                        .map(RelationshipTypeView::getName).toList());
        assertEquals(List.of("Shipment"),
                editor.relationshipTypesWithKeys(List.of("pk_ship", "uk_carrier")).stream()
                        .map(RelationshipTypeEditor::getName).toList());

        assertNotNull(customer);
        assertNotNull(product);
        assertNotNull(order);
        assertNotNull(shipment);
    }

    @Test
    void emptyNullOrBlankInputsReturnEmptyListWithoutError() {
        var editor = USchemaEditor.create("Empty");
        editor.addEntity("A").addAttribute("x", "String");
        var view = editor.snapshot();
        assertTrue(view.entitiesWithFeatures().isEmpty());
        assertTrue(view.entitiesWithFeatures((String[]) null).isEmpty());
        assertTrue(view.entitiesWithFeatures((List<String>) null).isEmpty());
        assertTrue(view.entitiesWithFeatures(Arrays.asList("x", null)).isEmpty());
        assertTrue(view.entitiesWithAttributes(" ").isEmpty());
        assertTrue(view.entitiesWithEffectiveAttributes(List.of()).isEmpty());
        assertTrue(view.relationshipTypesWithFeatures().isEmpty());
        assertTrue(view.relationshipTypesWithAttributes((List<String>) null).isEmpty());
        assertTrue(view.relationshipTypesWithEffectiveAttributes(" ").isEmpty());
    }
}

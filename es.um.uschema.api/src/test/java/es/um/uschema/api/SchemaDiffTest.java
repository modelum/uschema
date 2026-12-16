package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class SchemaDiffTest {

    private static final Path TIENDA = Path.of("examples/schemas/tienda.xmi");

    @Test
    void rejectsNullArguments() {
        SchemaView schema = USchemaEditor.create("Test").snapshot();
        assertThrows(NullPointerException.class, () -> SchemaDiff.compare(null, schema));
        assertThrows(NullPointerException.class, () -> SchemaDiff.compare(schema, null));
    }

    @Test
    void identicalSchemasProduceEmptyDiff() {
        SchemaView before = USchemaLoader.load(TIENDA);
        SchemaView after = USchemaLoader.load(TIENDA);

        SchemaDiff diff = SchemaDiff.compare(before, after);
        assertTrue(diff.isEmpty());
        assertFalse(diff.hasChanges());
        assertEquals("Tienda", diff.beforeName());
        assertEquals("Tienda", diff.afterName());
        assertTrue(diff.addedEntities().isEmpty());
        assertTrue(diff.removedEntities().isEmpty());
        assertTrue(diff.addedRelationshipTypes().isEmpty());
        assertTrue(diff.removedRelationshipTypes().isEmpty());
        assertTrue(diff.modifiedEntities().isEmpty());
        assertTrue(diff.modifiedRelationshipTypes().isEmpty());
        assertTrue(diff.format().contains("No changes"));
        assertEquals(diff.format(), diff.toString());
    }

    @Test
    void detectsEntityAndRelationshipTypeAdditionsRemovalsAndModifications() {
        var editor = USchemaEditor.create("Catalogo");

        var customer = editor.addEntity("Customer");
        customer.addAttribute("id", "String");
        customer.addAttribute("age", "Integer");
        customer.addAttribute("legacyCode", "String");
        customer.addKey("pk_customer", "id");

        var order = editor.addEntity("Order");
        order.addAttribute("orderId", "String");
        order.addReference("placedBy", "Customer", 1, 1);

        var address = editor.addEntity("Address");
        address.addAttribute("city", "String");

        var vip = editor.addEntity("VipCustomer");
        vip.addParent("Customer");

        var tempEntity = editor.addEntity("TempEntity");
        tempEntity.addAttribute("tmp", "String");

        var baseRel = editor.addRelationshipType("BaseLink");
        baseRel.addAttribute("since", "String");

        var worksFor = editor.addRelationshipType("WorksFor");
        worksFor.addAttribute("role", "String");
        worksFor.addReference("target", "Customer", 1, 1);
        worksFor.addParent("BaseLink");

        var oldRel = editor.addRelationshipType("DeprecatedRel");
        oldRel.addAttribute("flag", "Boolean");

        SchemaView before = editor.snapshot();

        // Evolve schema
        editor.rename("CatalogoV2");
        editor.removeEntity("TempEntity");
        editor.removeRelationshipType("DeprecatedRel");

        var warehouse = editor.addEntity("Warehouse");
        warehouse.addAttribute("code", "String");

        var category = editor.addEntity("Category");
        category.addAttribute("title", "String");

        var auditedBy = editor.addRelationshipType("AuditedBy");
        auditedBy.addAttribute("timestamp", "String");

        // Modify Customer: remove legacyCode, add email, change age type Integer -> String,
        // add second variation omitting email (optionality change on email is already added,
        // and omitting id in v2 makes id optional + changes key/optionality).
        customer.variation(1).removeAttribute("legacyCode");
        customer.variation(1).removeAttribute("age");
        customer.variation(1).addAttribute("age", "String");
        customer.variation(1).addAttribute("email", "String");
        customer.addKey("uk_email", "email");
        customer.addVariation(2).addAttribute("email", "String");

        // Modify Order: remove placedBy reference, add aggregate to Address, add reference to Warehouse
        order.variation(1).removeReference("placedBy");
        order.variation(1).addReference("shipsFrom", "Warehouse", 1, 1);
        order.variation(1).addAggregate("shippingAddress", "Address", 1, 1);

        // Modify VipCustomer: change parent Customer -> Warehouse
        vip.setParents("Warehouse");

        // Modify WorksFor relationship type: change role type, add attribute, remove parent BaseLink, add key
        worksFor.variation(1).removeAttribute("role");
        worksFor.variation(1).addAttribute("role", "Integer");
        worksFor.variation(1).addAttribute("level", "Integer");
        worksFor.addKey("pk_works", "level");
        worksFor.setParents();

        SchemaView after = editor.snapshot();
        SchemaDiff diff = SchemaDiff.compare(before, after);

        assertFalse(diff.isEmpty());
        assertTrue(diff.hasChanges());
        assertEquals("Catalogo", diff.beforeName());
        assertEquals("CatalogoV2", diff.afterName());

        // Declaration order preserved
        assertEquals(List.of("Warehouse", "Category"), diff.addedEntities());
        assertEquals(List.of("TempEntity"), diff.removedEntities());
        assertEquals(List.of("AuditedBy"), diff.addedRelationshipTypes());
        assertEquals(List.of("DeprecatedRel"), diff.removedRelationshipTypes());

        // Modified entities
        assertEquals(List.of("Customer", "Order", "VipCustomer"),
                diff.modifiedEntities().stream().map(SchemaDiff.TypeDiff::typeName).toList());

        SchemaDiff.TypeDiff customerDiff = diff.modifiedEntities().get(0);
        assertEquals(List.of("email"),
                customerDiff.addedAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("legacyCode"),
                customerDiff.removedAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("id", "age"),
                customerDiff.modifiedAttributes().stream().map(SchemaDiff.AttributeDiff::name).toList());

        SchemaDiff.AttributeDiff idDiff = customerDiff.modifiedAttributes().get(0);
        assertFalse(idDiff.typeChanged());
        assertTrue(idDiff.optionalityChanged());
        assertFalse(idDiff.keyChanged());

        SchemaDiff.AttributeDiff ageDiff = customerDiff.modifiedAttributes().get(1);
        assertTrue(ageDiff.typeChanged());
        assertEquals("Integer", ageDiff.before().type().getDisplayName());
        assertEquals("String", ageDiff.after().type().getDisplayName());
        assertTrue(ageDiff.optionalityChanged());

        assertEquals(List.of("uk_email"),
                customerDiff.addedKeys().stream().map(k -> k.name().orElseThrow()).toList());
        assertTrue(customerDiff.removedKeys().isEmpty());

        SchemaDiff.TypeDiff orderDiff = diff.modifiedEntities().get(1);
        assertEquals(List.of("shipsFrom"),
                orderDiff.addedReferences().stream().map(ReferenceView::name).toList());
        assertEquals(List.of("placedBy"),
                orderDiff.removedReferences().stream().map(ReferenceView::name).toList());
        assertEquals(List.of("shippingAddress"),
                orderDiff.addedAggregates().stream().map(AggregateView::name).toList());
        assertTrue(orderDiff.removedAggregates().isEmpty());

        SchemaDiff.TypeDiff vipDiff = diff.modifiedEntities().get(2);
        assertEquals(List.of("Warehouse"), vipDiff.addedParents());
        assertEquals(List.of("Customer"), vipDiff.removedParents());

        // Modified relationship types
        assertEquals(1, diff.modifiedRelationshipTypes().size());
        SchemaDiff.TypeDiff worksForDiff = diff.modifiedRelationshipTypes().get(0);
        assertEquals("WorksFor", worksForDiff.typeName());
        assertEquals(List.of("level"),
                worksForDiff.addedAttributes().stream().map(AttributeView::name).toList());
        assertEquals(List.of("role"),
                worksForDiff.modifiedAttributes().stream().map(SchemaDiff.AttributeDiff::name).toList());
        assertTrue(worksForDiff.modifiedAttributes().get(0).typeChanged());
        assertEquals(List.of("pk_works"),
                worksForDiff.addedKeys().stream().map(k -> k.name().orElseThrow()).toList());
        assertEquals(List.of("BaseLink"), worksForDiff.removedParents());

        // Readable format()
        String formatted = diff.format();
        assertTrue(formatted.contains("Added entities: Warehouse, Category"));
        assertTrue(formatted.contains("Removed entities: TempEntity"));
        assertTrue(formatted.contains("Added relationship types: AuditedBy"));
        assertTrue(formatted.contains("Removed relationship types: DeprecatedRel"));
        assertTrue(formatted.contains("Modified entities:"));
        assertTrue(formatted.contains("Customer:"));
        assertTrue(formatted.contains("+ attribute email"));
        assertTrue(formatted.contains("- attribute legacyCode"));
        assertTrue(formatted.contains("~ attribute age"));
        assertTrue(formatted.contains("+ key uk_email"));
        assertTrue(formatted.contains("+ reference shipsFrom -> Warehouse"));
        assertTrue(formatted.contains("- reference placedBy -> Customer"));
        assertTrue(formatted.contains("+ aggregate shippingAddress -> Address"));
        assertTrue(formatted.contains("+ parent Warehouse"));
        assertTrue(formatted.contains("- parent Customer"));
        assertTrue(formatted.contains("Modified relationship types:"));
        assertTrue(formatted.contains("WorksFor:"));
        assertEquals(formatted, diff.toString());

        // Immutability checks
        assertThrows(UnsupportedOperationException.class, () -> diff.addedEntities().add("X"));
        assertThrows(UnsupportedOperationException.class, () -> diff.removedEntities().add("X"));
        assertThrows(UnsupportedOperationException.class, () -> diff.addedRelationshipTypes().add("X"));
        assertThrows(UnsupportedOperationException.class, () -> diff.removedRelationshipTypes().add("X"));
        assertThrows(UnsupportedOperationException.class, () -> diff.modifiedEntities().clear());
        assertThrows(UnsupportedOperationException.class, () -> diff.modifiedRelationshipTypes().clear());
        assertThrows(UnsupportedOperationException.class, () -> customerDiff.addedAttributes().clear());
        assertThrows(UnsupportedOperationException.class, () -> customerDiff.removedAttributes().clear());
        assertThrows(UnsupportedOperationException.class, () -> customerDiff.modifiedAttributes().clear());
        assertThrows(UnsupportedOperationException.class, () -> customerDiff.addedKeys().clear());
        assertThrows(UnsupportedOperationException.class, () -> customerDiff.removedKeys().clear());
        assertThrows(UnsupportedOperationException.class, () -> orderDiff.addedReferences().clear());
        assertThrows(UnsupportedOperationException.class, () -> orderDiff.removedReferences().clear());
        assertThrows(UnsupportedOperationException.class, () -> orderDiff.addedAggregates().clear());
        assertThrows(UnsupportedOperationException.class, () -> orderDiff.removedAggregates().clear());
        assertThrows(UnsupportedOperationException.class, () -> vipDiff.addedParents().add("X"));
        assertThrows(UnsupportedOperationException.class, () -> vipDiff.removedParents().add("X"));
    }

    @Test
    void detectsKeyAndForeignKeyAttributeChanges() {
        var editor = USchemaEditor.create("Keys");
        var target = editor.addEntity("Target");
        target.addAttribute("id", "String");
        var source = editor.addEntity("Source");
        source.addAttribute("code", "String");
        source.addAttribute("targetId", "String");
        SchemaView before = editor.snapshot();

        source.addKey("pk_source", "code");
        source.variation(1).addReference("refTarget", "Target", 1, 1)
                .setReferenceAttributes("refTarget", "targetId");
        SchemaView after = editor.snapshot();

        SchemaDiff diff = SchemaDiff.compare(before, after);
        assertEquals(1, diff.modifiedEntities().size());
        SchemaDiff.TypeDiff sourceDiff = diff.modifiedEntities().get(0);
        assertEquals(List.of("code", "targetId"),
                sourceDiff.modifiedAttributes().stream().map(SchemaDiff.AttributeDiff::name).toList());
        assertTrue(sourceDiff.modifiedAttributes().get(0).keyChanged());
        assertTrue(sourceDiff.modifiedAttributes().get(1).foreignKeyChanged());
        assertEquals(List.of("pk_source"),
                sourceDiff.addedKeys().stream().map(k -> k.name().orElseThrow()).toList());
    }
    @Test
    void rootAndParentOrderAreStructural() {
        var e = USchemaEditor.create("S");
        e.addEntity("A").addAttribute("x", "String");
        e.addEntity("B").addAttribute("x", "Int");
        var c = e.addEntity("C").setParents("A", "B");
        var before = e.snapshot();
        c.setRoot(true);
        var root = SchemaDiff.compare(before, e.snapshot());
        assertTrue(root.hasChanges());
        assertTrue(root.modifiedEntities().getFirst().newRoot().orElseThrow());
        assertTrue(root.format().contains("root false -> true"));
        before = e.snapshot();
        c.setParents("B", "A");
        var parents = SchemaDiff.compare(before, e.snapshot());
        assertTrue(parents.hasChanges());
        assertEquals(List.of("B", "A"), parents.modifiedEntities().getFirst().currentParents());
        assertTrue(parents.format().contains("[A, B] -> [B, A]"));
    }

    @Test
    void repeatedIdsPreserveStructuralChangesButIgnoreCounts() {
        var e = USchemaEditor.create("S");
        var rel = e.addRelationshipType("R").addAttribute("x", "String", true);
        var second = rel.addVariation(1).addAttribute("x", "String");
        var before = e.snapshot();
        second.setCount(42);
        assertTrue(SchemaDiff.compare(before, e.snapshot()).isEmpty());
        second.setAttributeOptional("x", true);
        var diff = SchemaDiff.compare(before, e.snapshot());
        assertTrue(diff.hasChanges());
        var type = diff.modifiedRelationshipTypes().getFirst();
        assertTrue(type.modifiedAttributes().isEmpty());
        assertEquals(1, type.variationChanges().getFirst().index());
        assertTrue(diff.format().contains("variation[1] ID 1 -> 1 [attributes]"));
        before = e.snapshot();
        rel.addVariation(0);
        assertTrue(SchemaDiff.compare(before, e.snapshot()).format().contains("ID - -> 0"));
        assertTrue(SchemaDiff.compare(e.snapshot(), before).format().contains("ID 0 -> -"));
    }
}

package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.Null;
import es.um.uschema.USchema.PList;
import es.um.uschema.USchema.PMap;
import es.um.uschema.USchema.PSet;
import es.um.uschema.USchema.PTuple;
import es.um.uschema.USchema.PrimitiveType;
import es.um.uschema.USchema.USchemaFactory;
import es.um.uschema.api.DataTypeView.ListDataType;
import es.um.uschema.api.DataTypeView.MapDataType;
import es.um.uschema.api.DataTypeView.NullDataType;
import es.um.uschema.api.DataTypeView.PrimitiveDataType;
import es.um.uschema.api.DataTypeView.SetDataType;
import es.um.uschema.api.DataTypeView.TupleDataType;
import es.um.uschema.api.DataTypeView.UnionDataType;

class ApiValueTypesAndSearchTest {

    private static final PrimitiveDataType STRING = new PrimitiveDataType("String");
    private static final PrimitiveDataType INT = new PrimitiveDataType("Int");
    private static final PrimitiveDataType DOUBLE = new PrimitiveDataType("Double");

    @Test
    void dataTypeViewUnionValidationAndDeterministicFormatting() {
        assertThrows(IllegalArgumentException.class, () -> new UnionDataType(Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new UnionDataType(Set.of(STRING)));

        Set<DataTypeView> orderA = new LinkedHashSet<>(List.of(STRING, INT, DOUBLE));
        Set<DataTypeView> orderB = new LinkedHashSet<>(List.of(DOUBLE, INT, STRING));
        UnionDataType unionA = new UnionDataType(orderA);
        UnionDataType unionB = new UnionDataType(orderB);

        assertEquals(DataTypeKind.UNION, unionA.getKind());
        assertFalse(unionA.isPrimitive());
        assertFalse(unionA.isCollection());
        assertEquals("Double | Int | String", unionA.getDisplayName());
        assertEquals(unionA.getDisplayName(), unionB.getDisplayName());
        assertEquals(unionA, unionB);
    }

    @Test
    void dataTypeViewKindsCollectionsAndNestedTypes() {
        assertTrue(STRING.isPrimitive());
        assertFalse(STRING.isCollection());
        assertEquals(DataTypeKind.PRIMITIVE, STRING.getKind());

        PrimitiveDataType nullNamedPrimitive = new PrimitiveDataType(null);
        assertEquals("", nullNamedPrimitive.name());
        assertEquals("", nullNamedPrimitive.getDisplayName());

        ListDataType list = new ListDataType(STRING);
        SetDataType set = new SetDataType(INT);
        MapDataType map = new MapDataType(STRING, INT);
        TupleDataType emptyTuple = new TupleDataType(List.of());

        assertEquals(DataTypeKind.LIST, list.getKind());
        assertEquals(DataTypeKind.SET, set.getKind());
        assertEquals(DataTypeKind.MAP, map.getKind());
        assertEquals(DataTypeKind.TUPLE, emptyTuple.getKind());
        assertEquals("PTuple<>", emptyTuple.getDisplayName());

        for (DataTypeView collection : List.of(list, set, map, emptyTuple)) {
            assertFalse(collection.isPrimitive());
            assertTrue(collection.isCollection());
        }

        assertFalse(NullDataType.INSTANCE.isPrimitive());
        assertFalse(NullDataType.INSTANCE.isCollection());
        assertEquals(DataTypeKind.NULL, NullDataType.INSTANCE.getKind());
        assertEquals("Null", NullDataType.INSTANCE.getDisplayName());
        assertSame(NullDataType.INSTANCE, DataTypeView.fromEcore(null));

        // Nested collections: PList<PSet<PMap<String, PTuple<Int, Null>>>>
        DataTypeView nested = new ListDataType(
                new SetDataType(
                        new MapDataType(
                                STRING,
                                new TupleDataType(List.of(INT, NullDataType.INSTANCE)))));
        assertEquals("PList<PSet<PMap<String, PTuple<Int, Null>>>>", nested.getDisplayName());
        assertTrue(nested.isCollection());
        assertFalse(nested.isPrimitive());

        // Equivalent EMF conversion via fromEcore
        USchemaFactory f = USchemaFactory.eINSTANCE;
        PrimitiveType ptString = f.createPrimitiveType();
        ptString.setName("String");
        PrimitiveType ptInt = f.createPrimitiveType();
        ptInt.setName("Int");
        Null eNull = f.createNull();

        PTuple eTuple = f.createPTuple();
        eTuple.getElements().add(ptInt);
        eTuple.getElements().add(eNull);

        PMap eMap = f.createPMap();
        eMap.setKeyType(ptString);
        eMap.setValueType(eTuple);

        PSet eSet = f.createPSet();
        eSet.setElementType(eMap);

        PList eList = f.createPList();
        eList.setElementType(eSet);

        DataTypeView fromEcoreNested = DataTypeView.fromEcore(eList);
        assertEquals(nested, fromEcoreNested);
        assertEquals("PList<PSet<PMap<String, PTuple<Int, Null>>>>", fromEcoreNested.getDisplayName());
    }

    @Test
    void cardinalityBoundsAndFormatting() {
        Cardinality unspec = Cardinality.unspecified();
        assertEquals(0, unspec.lowerBound());
        assertEquals(0, unspec.upperBound());
        assertFalse(unspec.isSpecified());
        assertFalse(unspec.isOptional());
        assertFalse(unspec.isUnbounded());
        assertFalse(unspec.isMany());
        assertEquals("unspecified", unspec.format());
        assertEquals("unspecified", unspec.toString());

        Cardinality zeroOne = new Cardinality(0, 1);
        assertTrue(zeroOne.isSpecified());
        assertTrue(zeroOne.isOptional());
        assertFalse(zeroOne.isUnbounded());
        assertFalse(zeroOne.isMany());
        assertEquals("0..1", zeroOne.format());
        assertEquals("0..1", zeroOne.toString());

        Cardinality oneOne = new Cardinality(1, 1);
        assertTrue(oneOne.isSpecified());
        assertFalse(oneOne.isOptional());
        assertFalse(oneOne.isUnbounded());
        assertFalse(oneOne.isMany());
        assertEquals("1..1", oneOne.format());
        assertEquals("1..1", oneOne.toString());

        Cardinality zeroMany = new Cardinality(0, -1);
        assertTrue(zeroMany.isSpecified());
        assertTrue(zeroMany.isOptional());
        assertTrue(zeroMany.isUnbounded());
        assertTrue(zeroMany.isMany());
        assertEquals("0..*", zeroMany.format());
        assertEquals("0..*", zeroMany.toString());

        Cardinality oneMany = new Cardinality(1, -1);
        assertTrue(oneMany.isSpecified());
        assertFalse(oneMany.isOptional());
        assertTrue(oneMany.isUnbounded());
        assertTrue(oneMany.isMany());
        assertEquals("1..*", oneMany.format());
        assertEquals("1..*", oneMany.toString());

        Cardinality twoToFive = new Cardinality(2, 5);
        assertTrue(twoToFive.isSpecified());
        assertFalse(twoToFive.isOptional());
        assertFalse(twoToFive.isUnbounded());
        assertTrue(twoToFive.isMany());
        assertEquals("2..5", twoToFive.format());
        assertEquals("2..5", twoToFive.toString());
    }

    @Test
    void schemaViewLookupAndSearchMethods() {
        USchemaEditor editor = USchemaEditor.create("Catalog");
        editor.addEntity("Customer")
                .setRoot(true)
                .addAttribute("fullName", STRING)
                .addAttribute("emailAddress", STRING);
        editor.addEntity("Address")
                .addAttribute("postalCode", STRING);
        editor.addEntity("Order")
                .setRoot(true)
                .addAttribute("orderNumber", STRING)
                .addReference("placedBy", "Customer", 0, 1)
                .addAggregate("shippingAddress", "Address", 1, 1);
        editor.addRelationshipType("Purchased")
                .addAttribute("channel", STRING);
        SchemaView schema = editor.snapshot();

        // findEntity
        assertTrue(schema.findEntity(null).isEmpty());
        assertTrue(schema.findEntity("").isEmpty());
        assertTrue(schema.findEntity("   ").isEmpty());
        assertTrue(schema.findEntity("Missing").isEmpty());
        assertEquals("Customer", schema.findEntity("Customer").orElseThrow().getName());
        assertEquals("Customer", schema.findEntity("customer").orElseThrow().getName());
        assertEquals("Customer", schema.findEntity("CUSTOMER").orElseThrow().getName());

        // findRelationshipType
        assertTrue(schema.findRelationshipType(null).isEmpty());
        assertTrue(schema.findRelationshipType("").isEmpty());
        assertTrue(schema.findRelationshipType("   ").isEmpty());
        assertTrue(schema.findRelationshipType("Missing").isEmpty());
        assertEquals("Purchased", schema.findRelationshipType("Purchased").orElseThrow().getName());
        assertEquals("Purchased", schema.findRelationshipType("purchased").orElseThrow().getName());

        // searchEntities
        assertTrue(schema.searchEntities(null).isEmpty());
        assertTrue(schema.searchEntities("").isEmpty());
        assertTrue(schema.searchEntities("   ").isEmpty());
        assertTrue(schema.searchEntities("nomatch").isEmpty());
        assertEquals(List.of("Order"),
                schema.searchEntities("  ORD  ").stream().map(EntityView::getName).toList());
        assertEquals(List.of("Customer", "Order"),
                schema.searchEntities("er").stream().map(EntityView::getName).toList());

        // searchEntitiesByNameOrFeature
        assertTrue(schema.searchEntitiesByNameOrFeature(null).isEmpty());
        assertTrue(schema.searchEntitiesByNameOrFeature("").isEmpty());
        assertTrue(schema.searchEntitiesByNameOrFeature("   ").isEmpty());
        assertTrue(schema.searchEntitiesByNameOrFeature("nomatch").isEmpty());

        // Match by entity name
        assertEquals(List.of("Customer"),
                schema.searchEntitiesByNameOrFeature("  cust ").stream().map(EntityView::getName).toList());
        // Match by attribute name
        assertEquals(List.of("Customer"),
                schema.searchEntitiesByNameOrFeature("EMAIL").stream().map(EntityView::getName).toList());
        // Match by reference name
        assertEquals(List.of("Order"),
                schema.searchEntitiesByNameOrFeature("placedby").stream().map(EntityView::getName).toList());
        // Match by aggregate name
        assertEquals(List.of("Order"),
                schema.searchEntitiesByNameOrFeature("shipping").stream().map(EntityView::getName).toList());
    }

    @Test
    void entityRelationsByKindOtherEntityAndVariationViewDetails() {
        USchemaEditor editor = USchemaEditor.create("Org");
        editor.addEntity("Person")
                .addAttribute("name", STRING);
        editor.addEntity("Department")
                .setRoot(true)
                .addAttribute("title", STRING);
        editor.addEntity("Address")
                .addAttribute("street", STRING);
        var employeeEditor = editor.addEntity("Employee")
                .setRoot(true)
                .setParents("Person")
                .removeVariation(1);
        employeeEditor.addVariation(7)
                .setCount(42)
                .setTimestamps(100L, 900L)
                .addAttribute("empId", STRING)
                .addReference("department", "Department", 0, 1)
                .addAggregate("homeAddress", "Address", 1, 1);
        SchemaView schema = editor.snapshot();

        EntityView employee = schema.findEntity("Employee").orElseThrow();
        EntityView person = schema.findEntity("Person").orElseThrow();
        EntityView department = schema.findEntity("Department").orElseThrow();

        assertThrows(NullPointerException.class, () -> employee.getRelations(null));

        List<RelationView> empRefs = employee.getRelations(RelationKind.REFERENCE);
        assertEquals(1, empRefs.size());
        assertEquals(RelationDirection.OUTGOING, empRefs.getFirst().direction());
        assertEquals("Department", empRefs.getFirst().otherEntity());

        List<RelationView> deptRefs = department.getRelations(RelationKind.REFERENCE);
        assertEquals(1, deptRefs.size());
        assertEquals(RelationDirection.INCOMING, deptRefs.getFirst().direction());
        assertEquals("Employee", deptRefs.getFirst().otherEntity());

        List<RelationView> empAggrs = employee.getRelations(RelationKind.AGGREGATE);
        assertEquals(1, empAggrs.size());
        assertEquals("Address", empAggrs.getFirst().otherEntity());

        List<RelationView> empInheritance = employee.getRelations(RelationKind.INHERITANCE);
        assertEquals(1, empInheritance.size());
        assertEquals(RelationDirection.OUTGOING, empInheritance.getFirst().direction());
        assertEquals("Person", empInheritance.getFirst().otherEntity());

        List<RelationView> personInheritance = person.getRelations(RelationKind.INHERITANCE);
        assertEquals(1, personInheritance.size());
        assertEquals(RelationDirection.INCOMING, personInheritance.getFirst().direction());
        assertEquals("Employee", personInheritance.getFirst().otherEntity());

        VariationView var7 = employee.findVariation(7).orElseThrow();
        assertEquals(7, var7.getVariationId());
        assertEquals("Employee", var7.getContainerName());
        assertEquals(42L, var7.getCount());
        assertEquals(100L, var7.getFirstTimestamp());
        assertEquals(900L, var7.getLastTimestamp());
        assertTrue(var7.toString().contains("Employee_7"));

        assertTrue(var7.findAttribute(null).isEmpty());
        assertTrue(var7.findAttribute("").isEmpty());
        assertTrue(var7.findAttribute("   ").isEmpty());
        assertTrue(var7.findAttribute("missing").isEmpty());
        assertEquals("empId", var7.findAttribute("empId").orElseThrow().name());
        assertEquals("empId", var7.findAttribute("EMPID").orElseThrow().name());
    }
}

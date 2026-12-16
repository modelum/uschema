package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaViewReachabilityTest {

    private final USchemaFactory factory = USchemaFactory.eINSTANCE;

    @Test
    void directAndMultiHopReachabilityAndShortestPath() {
        USchema schema = schema("Shop");
        EntityType a = entity(schema, "Order");
        EntityType b = entity(schema, "LineItem");
        EntityType c = entity(schema, "Product");
        EntityType d = entity(schema, "Category");
        EntityType e = entity(schema, "Shortcut");
        EntityType isolated = entity(schema, "AuditLog");

        StructuralVariation bVar = variation(b, 1);
        addAggregate(a, 1, "items", bVar);
        addReference(b, 1, "product", c);
        addReference(c, 1, "category", d);

        // Longer path: Order -> LineItem -> Product -> Category (3 hops)
        // Shorter path: Order -> Shortcut -> Category (2 hops)
        addReference(a, 1, "shortcut", e);
        addReference(e, 1, "directCategory", d);

        SchemaView view = USchemaLoader.from(schema);

        assertTrue(view.canReach("Order", "LineItem"));
        assertTrue(view.canReach("Order", "Category"));
        assertTrue(view.canReach("order", "category"));
        assertFalse(view.canReach("Category", "Order"));
        assertFalse(view.canReach("Order", "AuditLog"));
        assertFalse(view.canReach("AuditLog", "Order"));

        // Self-reachability (0-hop)
        assertTrue(view.canReach("Order", "Order"));
        assertEquals(Optional.of(List.of()), view.findShortestPath("Order", "Order"));

        // Shortest path prefers 2-hop route over 3-hop route
        List<RelationView> shortest = view.findShortestPath("Order", "Category").orElseThrow();
        assertEquals(2, shortest.size());
        assertEquals("shortcut", shortest.get(0).name());
        assertEquals("Order", shortest.get(0).sourceEntity());
        assertEquals("Shortcut", shortest.get(0).targetEntity());
        assertEquals("directCategory", shortest.get(1).name());
        assertEquals("Shortcut", shortest.get(1).sourceEntity());
        assertEquals("Category", shortest.get(1).targetEntity());

        // Transitive closure in BFS order (1+ hops, no cycle back to Order)
        List<String> reachableNames = view.reachableEntities("Order").stream()
                .map(EntityView::getName)
                .toList();
        assertEquals(List.of("Shortcut", "LineItem", "Category", "Product"), reachableNames);
        assertTrue(view.reachableEntities("AuditLog").isEmpty());
        assertTrue(view.findShortestPath("Order", isolated.getName()).isEmpty());
    }

    @Test
    void filterByRelationKind() {
        USchema schema = schema("Academic");
        EntityType person = entity(schema, "Person");
        EntityType student = entity(schema, "Student");
        EntityType address = entity(schema, "Address");
        EntityType course = entity(schema, "Course");

        student.getParents().add(person); // INHERITANCE: Student -> Person
        StructuralVariation addrVar = variation(address, 1);
        addAggregate(person, 1, "address", addrVar); // AGGREGATE: Person -> Address
        addReference(student, 1, "enrolledIn", course); // REFERENCE: Student -> Course

        SchemaView view = USchemaLoader.from(schema);

        // Student -> Address requires INHERITANCE + AGGREGATE
        assertTrue(view.canReach("Student", "Address"));
        assertTrue(view.canReach("Student", "Address", EnumSet.of(RelationKind.INHERITANCE, RelationKind.AGGREGATE)));
        assertFalse(view.canReach("Student", "Address", Set.of(RelationKind.REFERENCE)));
        assertFalse(view.canReach("Student", "Address", Set.of(RelationKind.INHERITANCE)));
        assertFalse(view.canReach("Student", "Address", Set.of(RelationKind.AGGREGATE)));

        // Student -> Course is REFERENCE only
        assertTrue(view.canReach("Student", "Course", Set.of(RelationKind.REFERENCE)));
        assertFalse(view.canReach("Student", "Course", Set.of(RelationKind.AGGREGATE)));

        // Empty allowedKinds allows 0-hop self-reachability but no outgoing transitions
        assertTrue(view.canReach("Student", "Student", Set.of()));
        assertFalse(view.canReach("Student", "Course", Set.of()));
        assertTrue(view.reachableEntities("Student", Set.of()).isEmpty());

        List<RelationView> path = view.findShortestPath(
                "Student", "Address", EnumSet.of(RelationKind.INHERITANCE, RelationKind.AGGREGATE)).orElseThrow();
        assertEquals(2, path.size());
        assertEquals(RelationKind.INHERITANCE, path.get(0).kind());
        assertEquals(RelationKind.AGGREGATE, path.get(1).kind());

        assertEquals(
                List.of("Course"),
                view.reachableEntities("Student", Set.of(RelationKind.REFERENCE)).stream()
                        .map(EntityView::getName)
                        .toList());
    }

    @Test
    void cyclesAndSelfReferencesTerminateSafely() {
        USchema schema = schema("Graph");
        EntityType a = entity(schema, "A");
        EntityType b = entity(schema, "B");
        EntityType c = entity(schema, "C");
        EntityType selfOnly = entity(schema, "Self");

        addReference(a, 1, "toB", b);
        addReference(b, 1, "toA", a);
        addReference(selfOnly, 1, "parent", selfOnly);

        SchemaView view = USchemaLoader.from(schema);

        assertTrue(view.canReach("A", "B"));
        assertTrue(view.canReach("B", "A"));
        assertFalse(view.canReach("A", "C"));
        assertTrue(view.findShortestPath("A", "C").isEmpty());

        // Reachable entities from A in cycle A <-> B: B then A (once each, no infinite loop)
        assertEquals(
                List.of("B", "A"),
                view.reachableEntities("A").stream().map(EntityView::getName).toList());

        // Self-reference entity includes itself in 1+ hop reachableEntities
        assertEquals(
                List.of("Self"),
                view.reachableEntities("Self").stream().map(EntityView::getName).toList());
        assertEquals(Optional.of(List.of()), view.findShortestPath("Self", "Self"));
    }

    @Test
    void unknownBlankNullInputsAndExternalTargets() {
        USchema externalSchema = schema("External");
        EntityType remote = entity(externalSchema, "RemoteOnly");

        USchema localSchema = schema("Local");
        EntityType a = entity(localSchema, "A");
        addReference(a, 1, "toRemote", remote);

        SchemaView view = USchemaLoader.from(localSchema);

        // External target not in SchemaView is ignored
        assertFalse(view.canReach("A", "RemoteOnly"));
        assertTrue(view.findShortestPath("A", "RemoteOnly").isEmpty());
        assertTrue(view.reachableEntities("A").isEmpty());

        // Unknown / blank / null entity names
        assertFalse(view.canReach("Missing", "A"));
        assertFalse(view.canReach("A", "Missing"));
        assertFalse(view.canReach("", "A"));
        assertFalse(view.canReach(null, "A"));
        assertFalse(view.canReach("A", null));
        assertTrue(view.findShortestPath("Missing", "A").isEmpty());
        assertTrue(view.findShortestPath("A", " ").isEmpty());
        assertTrue(view.reachableEntities("Missing").isEmpty());
        assertTrue(view.reachableEntities(null).isEmpty());

        // Null allowedKinds throws NullPointerException
        assertThrows(NullPointerException.class, () -> view.canReach("A", "A", null));
        assertThrows(NullPointerException.class, () -> view.findShortestPath("A", "A", null));
        assertThrows(NullPointerException.class, () -> view.reachableEntities("A", null));
    }

    @Test
    void entityViewConvenienceMethodsDelegateToSchemaView() {
        USchema schema = schema("Org");
        EntityType dept = entity(schema, "Department");
        EntityType team = entity(schema, "Team");
        EntityType member = entity(schema, "Member");

        addReference(dept, 1, "teams", team);
        addReference(team, 1, "members", member);

        SchemaView view = USchemaLoader.from(schema);
        EntityView deptView = view.findEntity("Department").orElseThrow();

        assertTrue(deptView.canReach("Member"));
        assertTrue(deptView.canReach("Member", Set.of(RelationKind.REFERENCE)));
        assertFalse(deptView.canReach("Member", Set.of(RelationKind.AGGREGATE)));

        List<RelationView> path = deptView.findShortestPath("Member").orElseThrow();
        assertEquals(2, path.size());
        assertEquals("teams", path.get(0).name());
        assertEquals("members", path.get(1).name());
        assertTrue(deptView.findShortestPath("Member", Set.of(RelationKind.AGGREGATE)).isEmpty());

        assertEquals(
                List.of("Team", "Member"),
                deptView.reachableEntities().stream().map(EntityView::getName).toList());
        assertTrue(deptView.reachableEntities(Set.of(RelationKind.INHERITANCE)).isEmpty());
    }

    private USchema schema(String name) {
        USchema schema = factory.createUSchema();
        schema.setName(name);
        return schema;
    }

    private EntityType entity(USchema schema, String name) {
        EntityType entity = factory.createEntityType();
        entity.setName(name);
        schema.getEntities().add(entity);
        return entity;
    }

    private StructuralVariation variation(EntityType entity, int id) {
        for (StructuralVariation existing : entity.getVariations()) {
            if (existing.getVariationId() == id) {
                return existing;
            }
        }
        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        entity.getVariations().add(variation);
        return variation;
    }

    private Reference addReference(EntityType source, int variationId, String name, EntityType target) {
        StructuralVariation variation = variation(source, variationId);
        Reference ref = factory.createReference();
        ref.setName(name);
        ref.setRefsTo(target);
        ref.setLowerBound(1);
        ref.setUpperBound(1);
        variation.getFeatures().add(ref);
        return ref;
    }

    private Aggregate addAggregate(EntityType source, int variationId, String name, StructuralVariation target) {
        StructuralVariation variation = variation(source, variationId);
        Aggregate aggr = factory.createAggregate();
        aggr.setName(name);
        aggr.getAggregates().add(target);
        aggr.setLowerBound(1);
        aggr.setUpperBound(-1);
        variation.getFeatures().add(aggr);
        return aggr;
    }
}

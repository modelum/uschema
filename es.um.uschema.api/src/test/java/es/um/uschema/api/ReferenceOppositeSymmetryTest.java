package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class ReferenceOppositeSymmetryTest {

    private static final USchemaFactory FACTORY = USchemaFactory.eINSTANCE;

    @Test
    void propagatesOneSidedOppositeWithoutMutatingEmf() {
        USchema schema = FACTORY.createUSchema();
        schema.setName("Shop");

        EntityType cliente = createEntity(schema, "Cliente");
        StructuralVariation clienteVar = createVariation(cliente, 1);

        EntityType pedido = createEntity(schema, "Pedido");
        StructuralVariation pedidoVar = createVariation(pedido, 1);

        Reference pedidos = createReference(clienteVar, "pedidos", pedido, 0, -1);
        Reference clienteRef = createReference(pedidoVar, "cliente", cliente, 1, 1);
        clienteRef.setOpposite(pedidos);

        SchemaView view = USchemaLoader.from(schema);

        ReferenceView pedidoClienteView = view.findEntity("Pedido").orElseThrow()
                .getReferences().stream()
                .filter(r -> r.name().equals("cliente"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("pedidos"), pedidoClienteView.oppositeName());

        ReferenceView clientePedidosView = view.findEntity("Cliente").orElseThrow()
                .getReferences().stream()
                .filter(r -> r.name().equals("pedidos"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("cliente"), clientePedidosView.oppositeName());

        ReferenceView clientePedidosVarView = view.findEntity("Cliente").orElseThrow()
                .findVariation(1).orElseThrow()
                .getReferences().stream()
                .filter(r -> r.name().equals("pedidos"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("cliente"), clientePedidosVarView.oppositeName());

        assertNull(pedidos.getOpposite(), "Underlying EMF Reference.opposite must not be mutated");
    }

    @Test
    void preservesExplicitOppositeWhenBothSidesDeclareOne() {
        USchema schema = FACTORY.createUSchema();
        schema.setName("Explicit");

        EntityType a = createEntity(schema, "A");
        StructuralVariation aVar = createVariation(a, 1);

        EntityType b = createEntity(schema, "B");
        StructuralVariation bVar = createVariation(b, 1);

        Reference aToB = createReference(aVar, "toB", b, 1, 1);
        Reference aAltToB = createReference(aVar, "altToB", b, 0, 1);
        Reference bToA = createReference(bVar, "fromA", a, 0, -1);

        aAltToB.setOpposite(bToA);
        bToA.setOpposite(aToB);

        SchemaView view = USchemaLoader.from(schema);

        ReferenceView bFromAView = view.findEntity("B").orElseThrow()
                .getReferences().stream()
                .filter(r -> r.name().equals("fromA"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("toB"), bFromAView.oppositeName());

        ReferenceView aAltView = view.findEntity("A").orElseThrow()
                .getReferences().stream()
                .filter(r -> r.name().equals("altToB"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("fromA"), aAltView.oppositeName());
    }

    @Test
    void propagatesOneSidedOppositeOnSelfReference() {
        USchema schema = FACTORY.createUSchema();
        schema.setName("Tree");

        EntityType node = createEntity(schema, "Node");
        StructuralVariation nodeVar = createVariation(node, 1);

        Reference children = createReference(nodeVar, "children", node, 0, -1);
        Reference parent = createReference(nodeVar, "parent", node, 0, 1);
        parent.setOpposite(children);

        SchemaView view = USchemaLoader.from(schema);
        EntityView nodeView = view.findEntity("Node").orElseThrow();

        ReferenceView parentView = nodeView.getReferences().stream()
                .filter(r -> r.name().equals("parent"))
                .findFirst().orElseThrow();
        ReferenceView childrenView = nodeView.getReferences().stream()
                .filter(r -> r.name().equals("children"))
                .findFirst().orElseThrow();

        assertEquals(Optional.of("children"), parentView.oppositeName());
        assertEquals(Optional.of("parent"), childrenView.oppositeName());
        assertNull(children.getOpposite());
    }

    @Test
    void propagatesOneSidedOppositeAcrossRelationshipType() {
        USchema schema = FACTORY.createUSchema();
        schema.setName("Graph");

        EntityType person = createEntity(schema, "Person");
        StructuralVariation personVar = createVariation(person, 1);

        RelationshipType knows = FACTORY.createRelationshipType();
        knows.setName("Knows");
        schema.getRelationships().add(knows);
        StructuralVariation knowsVar = createVariation(knows, 1);

        Reference personRef = createReference(knowsVar, "target", person, 1, 1);
        Reference knownBy = createReference(personVar, "knownBy", person, 0, -1);
        personRef.setOpposite(knownBy);

        SchemaView view = USchemaLoader.from(schema);

        ReferenceView knownByView = view.findEntity("Person").orElseThrow()
                .getReferences().stream()
                .filter(r -> r.name().equals("knownBy"))
                .findFirst().orElseThrow();
        assertEquals(Optional.of("target"), knownByView.oppositeName());
        assertNull(knownBy.getOpposite());
    }

    private static EntityType createEntity(USchema schema, String name) {
        EntityType entity = FACTORY.createEntityType();
        entity.setName(name);
        entity.setRoot(true);
        schema.getEntities().add(entity);
        return entity;
    }

    private static StructuralVariation createVariation(EntityType owner, int id) {
        StructuralVariation variation = FACTORY.createStructuralVariation();
        variation.setVariationId(id);
        owner.getVariations().add(variation);
        return variation;
    }

    private static StructuralVariation createVariation(RelationshipType owner, int id) {
        StructuralVariation variation = FACTORY.createStructuralVariation();
        variation.setVariationId(id);
        owner.getVariations().add(variation);
        return variation;
    }

    private static Reference createReference(
            StructuralVariation variation,
            String name,
            EntityType target,
            int lowerBound,
            int upperBound) {
        Reference ref = FACTORY.createReference();
        ref.setName(name);
        ref.setRefsTo(target);
        ref.setLowerBound(lowerBound);
        ref.setUpperBound(upperBound);
        variation.getFeatures().add(ref);
        return ref;
    }
}

package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Optional;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class ReferenceOppositeConflictTest {
    private final USchemaFactory factory = USchemaFactory.eINSTANCE;
    private final USchema schema = factory.createUSchema();
    private final EntityType source = entity("Source");
    private final EntityType target = entity("Target");

    @ParameterizedTest
    @CsvSource({
        "owner, client,",
        "client, owner,",
        "owner, owner, owner",
        "owner, , owner",
        ", owner, owner",
        ", ,"
    })
    void consolidatesOnlyUnambiguousNames(String first, String second, String expected) {
        addLink(1, first);
        addLink(2, second);
        var view = USchemaLoader.from(schema).findEntity("Source").orElseThrow();
        assertEquals(Optional.ofNullable(expected), view.getReferences().getFirst().oppositeName());
        assertEquals(Optional.ofNullable(first), view.findVariation(1).orElseThrow()
                .getReferences().getFirst().oppositeName());
        assertEquals(Optional.ofNullable(second), view.findVariation(2).orElseThrow()
                .getReferences().getFirst().oppositeName());
    }

    @ParameterizedTest
    @CsvSource({"owner, client,", "client, owner,", "owner, owner, owner"})
    void infersOnlyUnambiguousReverseNames(String first, String second, String expected) {
        var link = reference(source, 1, "link", target);
        reference(target, 1, first, source).setOpposite(link);
        reference(target, 2, second, source).setOpposite(link);
        reference(target, 3, first, source).setOpposite(link);
        var view = USchemaLoader.from(schema).findEntity("Source").orElseThrow();
        assertEquals(Optional.ofNullable(expected), view.getReferences().getFirst().oppositeName());
        assertNull(link.getOpposite());
    }

    private void addLink(int id, String opposite) {
        var link = reference(source, id, "link", target);
        if (opposite != null) {
            link.setOpposite(reference(target, id, opposite, source));
        }
    }

    private EntityType entity(String name) {
        var entity = factory.createEntityType();
        entity.setName(name);
        schema.getEntities().add(entity);
        return entity;
    }

    private Reference reference(EntityType owner, int id, String name, EntityType destination) {
        var variation = factory.createStructuralVariation();
        variation.setVariationId(id);
        owner.getVariations().add(variation);
        var ref = factory.createReference();
        ref.setName(name);
        ref.setRefsTo(destination);
        variation.getFeatures().add(ref);
        return ref;
    }
}

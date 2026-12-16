package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.EntityType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.RelationshipType;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

class SchemaViewRelationshipTypeIndexTest {

    private final USchemaFactory factory = USchemaFactory.eINSTANCE;

    @Test
    void referenceOnRelationshipTypeFeaturedByAnotherRelationshipTypeIsIndexedOnce() {
        USchema schema = schema("RelTypeRefIndex");
        EntityType targetEntity = entity(schema, "Person");
        RelationshipType sourceRel = relationshipType(schema, "WorksFor");
        RelationshipType featuringRel = relationshipType(schema, "ContractDetails");
        StructuralVariation featuringVar = variation(featuringRel, 1);

        addReference(sourceRel, 1, "manager", targetEntity, featuringVar);
        addReference(sourceRel, 2, "manager", targetEntity, featuringVar);

        SchemaView view = USchemaLoader.from(schema);
        RelationshipTypeView featuringView = view.findRelationshipType("ContractDetails").orElseThrow();
        RelationshipTypeView sourceView = view.findRelationshipType("WorksFor").orElseThrow();

        List<ReferenceView> referencing = featuringView.getReferencingFeatures();
        assertEquals(1, referencing.size());
        ReferenceView ref = referencing.getFirst();
        assertEquals("manager", ref.name());
        assertEquals("WorksFor", ref.sourceEntity());
        assertEquals("Person", ref.targetEntity());
        assertEquals(List.of("ContractDetails"), ref.featuredByRelationshipTypes());
        assertTrue(sourceView.getReferencingFeatures().isEmpty());
    }

    @Test
    void referenceOnEntityTypeFeaturedByRelationshipTypeRemainsIndexed() {
        USchema schema = schema("EntityRefIndex");
        EntityType person = entity(schema, "Person");
        EntityType company = entity(schema, "Company");
        RelationshipType employment = relationshipType(schema, "Employment");
        StructuralVariation employmentVar = variation(employment, 1);

        addReference(person, 1, "employer", company, employmentVar);

        SchemaView view = USchemaLoader.from(schema);
        RelationshipTypeView employmentView = view.findRelationshipType("Employment").orElseThrow();

        List<ReferenceView> referencing = employmentView.getReferencingFeatures();
        assertEquals(1, referencing.size());
        ReferenceView ref = referencing.getFirst();
        assertEquals("employer", ref.name());
        assertEquals("Person", ref.sourceEntity());
        assertEquals("Company", ref.targetEntity());
    }

    @Test
    void entityAndRelationshipTypeReferencesFeaturedBySameRelationshipTypeAreBothIndexedOnce() {
        USchema schema = schema("CombinedRefIndex");
        EntityType user = entity(schema, "User");
        EntityType project = entity(schema, "Project");
        RelationshipType membership = relationshipType(schema, "Membership");
        RelationshipType audit = relationshipType(schema, "Audit");
        StructuralVariation auditVar = variation(audit, 1);

        addReference(user, 1, "projects", project, auditVar);
        addReference(membership, 1, "reviewedBy", user, auditVar);

        SchemaView view = USchemaLoader.from(schema);
        RelationshipTypeView auditView = view.findRelationshipType("Audit").orElseThrow();

        List<ReferenceView> referencing = auditView.getReferencingFeatures();
        assertEquals(2, referencing.size());
        assertEquals(List.of("projects", "reviewedBy"),
                referencing.stream().map(ReferenceView::name).toList());
        assertEquals(List.of("User", "Membership"),
                referencing.stream().map(ReferenceView::sourceEntity).toList());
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

    private RelationshipType relationshipType(USchema schema, String name) {
        RelationshipType relType = factory.createRelationshipType();
        relType.setName(name);
        schema.getRelationships().add(relType);
        return relType;
    }

    private StructuralVariation variation(SchemaType owner, int variationId) {
        StructuralVariation variation = factory.createStructuralVariation();
        variation.setVariationId(variationId);
        owner.getVariations().add(variation);
        return variation;
    }

    private void addReference(
            SchemaType owner,
            int variationId,
            String refName,
            EntityType target,
            StructuralVariation... featuredBy) {
        StructuralVariation variation = variation(owner, variationId);
        Reference ref = factory.createReference();
        ref.setName(refName);
        ref.setRefsTo(target);
        ref.setLowerBound(1);
        ref.setUpperBound(1);
        for (StructuralVariation relVar : featuredBy) {
            ref.getIsFeaturedBy().add(relVar);
        }
        variation.getFeatures().add(ref);
    }
}

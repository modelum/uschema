package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.junit.jupiter.api.Test;

class AttributeTypesTest {
    @Test
    void heterogeneousTypesAreIndependentOfVariationOrder() {
        var type = consolidatedType("String", "Integer");
        var union = assertInstanceOf(DataTypeView.UnionDataType.class, type);
        assertEquals(DataTypeKind.UNION, union.getKind());
        assertEquals(Set.of(new DataTypeView.PrimitiveDataType("Integer"),
                new DataTypeView.PrimitiveDataType("String")), union.alternatives());
        assertEquals("Integer | String", union.getDisplayName());
        assertEquals(type, consolidatedType("Integer", "String"));
    }

    @Test
    void repeatedTypesRemainSimple() {
        assertEquals(new DataTypeView.PrimitiveDataType("String"), consolidatedType("String", "String"));
    }

    private DataTypeView consolidatedType(String first, String second) {
        String xml = """
                <USchema:USchema xmlns:USchema="http://www.modelum.es/USchema"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="Test">
                  <entities name="Item">
                    <variations variationId="1">
                      <features xsi:type="USchema:Attribute" name="value">
                        <type xsi:type="USchema:PrimitiveType" name="%s"/>
                      </features>
                    </variations>
                    <variations variationId="2">
                      <features xsi:type="USchema:Attribute" name="value">
                        <type xsi:type="USchema:PrimitiveType" name="%s"/>
                      </features>
                    </variations>
                  </entities>
                </USchema:USchema>
                """.formatted(first, second);
        var schema = USchemaLoader.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "test.xmi");
        var entity = schema.findEntity("Item").orElseThrow();
        assertEquals(first, entity.getVariations().getFirst().getAttributes().getFirst().type().getDisplayName());
        return entity.findAttribute("value").orElseThrow().type();
    }
}

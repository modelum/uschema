package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CardinalityConsolidationTest {
    @ParameterizedTest
    @CsvSource({
        "1, 2, 3, 5, 1, 5",
        "2, -1, 0, 3, 0, -1",
        "0, 0, 2, 4, 2, 4",
        "0, 0, 0, 0, 0, 0"
    })
    void combinesBothRelationKindsInEitherOrder(int l1, int u1, int l2, int u2, int lower, int upper) {
        var first = variation(1, l1, u1);
        var second = variation(2, l2, u2);
        var expected = new Cardinality(lower, upper);
        check(first + second, expected);
        check(second + first, expected);
    }

    private static String variation(int id, int lower, int upper) {
        return """
                <variations variationId="%d">
                  <features xsi:type="USchema:Reference" name="link" refsTo="//@entities.1"
                      lowerBound="%d" upperBound="%d"/>
                  <features xsi:type="USchema:Aggregate" name="part" aggregates="//@entities.1/@variations.0"
                      lowerBound="%d" upperBound="%d"/>
                </variations>
                """.formatted(id, lower, upper, lower, upper);
    }

    private static void check(String variations, Cardinality expected) {
        String xml = """
                <USchema:USchema xmlns:USchema="http://www.modelum.es/USchema"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="Test">
                  <entities name="Source">%s</entities>
                  <entities name="Target"><variations variationId="1"/></entities>
                </USchema:USchema>
                """.formatted(variations);
        var schema = USchemaLoader.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "test.xmi");
        var source = schema.findEntity("Source").orElseThrow();
        assertEquals(expected, source.getReferences().getFirst().cardinality());
        assertEquals(expected, source.getAggregates().getFirst().cardinality());
    }
}

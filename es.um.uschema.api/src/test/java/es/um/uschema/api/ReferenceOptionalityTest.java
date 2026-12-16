package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReferenceOptionalityTest {
    @Test
    void unspecifiedBoundsDoNotImplyOptionality() {
        assertFalse(Cardinality.unspecified().isOptional());
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0, true, false",
        "0, 0, false, true",
        "0, 1, true, true",
        "0, -1, true, true",
        "1, 1, true, false",
        "1, 1, false, true"
    })
    void bothDirectionsReflectSourceCoverageEvenWithoutVariationIds(
            int lower, int upper, boolean presentInBoth, boolean expectedOptional) {
        String reference = """
                <features xsi:type="USchema:Reference" name="link" refsTo="//@entities.1"
                          lowerBound="%d" upperBound="%d"/>
                """.formatted(lower, upper);
        String xml = """
                <USchema:USchema xmlns:USchema="http://www.modelum.es/USchema"
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="Test">
                  <entities name="Source">
                    <variations>%s</variations>
                    <variations>%s</variations>
                  </entities>
                  <entities name="Target"><variations/></entities>
                </USchema:USchema>
                """.formatted(reference, presentInBoth ? reference : "");
        var schema = USchemaLoader.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "test.xmi");
        var outgoing = schema.findEntity("Source").orElseThrow().getOutgoingRelations().getFirst();
        var incoming = schema.findEntity("Target").orElseThrow().getIncomingRelations().getFirst();
        assertEquals(expectedOptional, outgoing.optional());
        assertEquals(expectedOptional, incoming.optional());
        assertEquals(new Cardinality(lower, upper), outgoing.cardinality());
        assertEquals(outgoing.cardinality(), incoming.cardinality());
    }
}

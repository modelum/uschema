package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import es.um.uschema.USchema.PTuple;

class DataTypeConverterTest {
    private static final DataTypeView.PrimitiveDataType STRING = new DataTypeView.PrimitiveDataType("String");
    private static final DataTypeView.PrimitiveDataType INT = new DataTypeView.PrimitiveDataType("Int");

    @Test
    void roundTripsPrimitiveAndNullTypes() {
        assertEquals(STRING, DataTypeView.fromEcore(DataTypeConverter.toEcore(STRING)));
        var nullType = DataTypeView.NullDataType.INSTANCE;
        assertEquals(nullType, DataTypeView.fromEcore(DataTypeConverter.toEcore(nullType)));
    }

    @Test
    void nestedCollectionsPreserveOrderAndOwnIndependentElements() {
        var collection = new DataTypeView.MapDataType(STRING,
                new DataTypeView.ListDataType(new DataTypeView.SetDataType(INT)));
        var tuple = new DataTypeView.TupleDataType(List.of(collection, STRING, collection));
        var first = (PTuple) DataTypeConverter.toEcore(tuple);
        var second = (PTuple) DataTypeConverter.toEcore(tuple);
        assertEquals(tuple, DataTypeView.fromEcore(first));
        assertEquals(tuple, DataTypeView.fromEcore(second));
        assertNotSame(first.getElements().getFirst(), first.getElements().getLast());
        assertNotSame(first.getElements().getFirst(), second.getElements().getFirst());
    }

    @Test
    void rejectsUnionsAtAnyDepth() {
        var union = new DataTypeView.UnionDataType(Set.of(STRING, INT));
        assertThrows(IllegalArgumentException.class, () -> DataTypeConverter.toEcore(union));
        assertThrows(IllegalArgumentException.class,
                () -> DataTypeConverter.toEcore(new DataTypeView.ListDataType(union)));
    }
}

package es.um.uschema.api;

import es.um.uschema.USchema.DataType;
import es.um.uschema.USchema.PList;
import es.um.uschema.USchema.PMap;
import es.um.uschema.USchema.PSet;
import es.um.uschema.USchema.PTuple;
import es.um.uschema.USchema.PrimitiveType;
import es.um.uschema.USchema.USchemaFactory;

/** Converts immutable type views into independent EMF containment trees. */
final class DataTypeConverter {
    private static final USchemaFactory FACTORY = USchemaFactory.eINSTANCE;

    private DataTypeConverter() {}

    /**
     * Creates a fresh type for each attribute, e.g.
     * {@code attribute.setType(DataTypeConverter.toEcore(new DataTypeView.PrimitiveDataType("String")))}.
     *
     * @throws IllegalArgumentException if the view contains a union, which has no single EMF type
     */
    static DataType toEcore(DataTypeView view) {
        return switch (view) {
            case DataTypeView.PrimitiveDataType p -> {
                PrimitiveType pt = FACTORY.createPrimitiveType();
                pt.setName(p.name());
                yield pt;
            }
            case DataTypeView.ListDataType l -> {
                PList list = FACTORY.createPList();
                list.setElementType(toEcore(l.elementType()));
                yield list;
            }
            case DataTypeView.SetDataType s -> {
                PSet set = FACTORY.createPSet();
                set.setElementType(toEcore(s.elementType()));
                yield set;
            }
            case DataTypeView.MapDataType m -> {
                PMap map = FACTORY.createPMap();
                PrimitiveType keyType = FACTORY.createPrimitiveType();
                keyType.setName(m.keyType().name());
                map.setKeyType(keyType);
                map.setValueType(toEcore(m.valueType()));
                yield map;
            }
            case DataTypeView.TupleDataType t -> {
                PTuple tuple = FACTORY.createPTuple();
                for (DataTypeView el : t.elements()) {
                    tuple.getElements().add(toEcore(el));
                }
                yield tuple;
            }
            case DataTypeView.NullDataType _ -> FACTORY.createNull();
            case DataTypeView.UnionDataType u -> throw new IllegalArgumentException(
                    "UnionDataType cannot be converted to a single EMF DataType: " + u.getDisplayName());
        };
    }
}

package es.um.uschema.api;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import es.um.uschema.USchema.DataType;
import es.um.uschema.USchema.Null;
import es.um.uschema.USchema.PList;
import es.um.uschema.USchema.PMap;
import es.um.uschema.USchema.PSet;
import es.um.uschema.USchema.PTuple;
import es.um.uschema.USchema.PrimitiveType;

/**
 * Immutable, sealed representation of a U-Schema {@link DataType}.
 * Supports exhaustive pattern matching via {@code switch} as well as readable formatting
 * via {@link #getDisplayName()}.
 */
public sealed interface DataTypeView permits
        DataTypeView.PrimitiveDataType,
        DataTypeView.ListDataType,
        DataTypeView.SetDataType,
        DataTypeView.MapDataType,
        DataTypeView.TupleDataType,
        DataTypeView.UnionDataType,
        DataTypeView.NullDataType {

    DataTypeKind getKind();

    String getDisplayName();

    default boolean isPrimitive() {
        return getKind() == DataTypeKind.PRIMITIVE;
    }

    default boolean isCollection() {
        return switch (getKind()) {
            case LIST, SET, MAP, TUPLE -> true;
            case PRIMITIVE, UNION, NULL -> false;
        };
    }

    /** Distinct types observed across variations, independent of traversal order. */
    record UnionDataType(Set<DataTypeView> alternatives) implements DataTypeView {
        /** Validates that at least two distinct alternative types are present. */
        public UnionDataType {
            alternatives = Set.copyOf(alternatives);
            if (alternatives.size() < 2) {
                throw new IllegalArgumentException("A union requires at least two distinct types");
            }
        }

        /** Returns {@link DataTypeKind#UNION}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.UNION;
        }

        /** Returns the sorted alternative display names joined by {@code " | "}. */
        @Override
        public String getDisplayName() {
            return alternatives.stream().map(DataTypeView::getDisplayName)
                    .sorted().collect(Collectors.joining(" | "));
        }
    }

    /** Primitive data type such as {@code String}, {@code Integer}, or {@code Boolean}. */
    record PrimitiveDataType(String name) implements DataTypeView {
        /** Normalizes primitive type names. */
        public PrimitiveDataType {
            name = Objects.requireNonNullElse(name, "");
        }

        /** Returns {@link DataTypeKind#PRIMITIVE}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.PRIMITIVE;
        }

        /** Returns the primitive type name. */
        @Override
        public String getDisplayName() {
            return name;
        }
    }

    /** Ordered list collection type ({@code PList<...>}). */
    record ListDataType(DataTypeView elementType) implements DataTypeView {
        /** Validates that {@code elementType} is non-null. */
        public ListDataType {
            Objects.requireNonNull(elementType, "elementType must not be null");
        }

        /** Returns {@link DataTypeKind#LIST}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.LIST;
        }

        /** Returns {@code PList<elementType>}. */
        @Override
        public String getDisplayName() {
            return "PList<" + elementType.getDisplayName() + ">";
        }
    }

    /** Unique set collection type ({@code PSet<...>}). */
    record SetDataType(DataTypeView elementType) implements DataTypeView {
        /** Validates that {@code elementType} is non-null. */
        public SetDataType {
            Objects.requireNonNull(elementType, "elementType must not be null");
        }

        /** Returns {@link DataTypeKind#SET}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.SET;
        }

        /** Returns {@code PSet<elementType>}. */
        @Override
        public String getDisplayName() {
            return "PSet<" + elementType.getDisplayName() + ">";
        }
    }

    /** Key-value map collection type ({@code PMap<..., ...>}). */
    record MapDataType(PrimitiveDataType keyType, DataTypeView valueType) implements DataTypeView {
        /** Validates that {@code keyType} and {@code valueType} are non-null. */
        public MapDataType {
            Objects.requireNonNull(keyType, "keyType must not be null");
            Objects.requireNonNull(valueType, "valueType must not be null");
        }

        /** Returns {@link DataTypeKind#MAP}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.MAP;
        }

        /** Returns {@code PMap<keyType, valueType>}. */
        @Override
        public String getDisplayName() {
            return "PMap<" + keyType.getDisplayName() + ", " + valueType.getDisplayName() + ">";
        }
    }

    /** Fixed-arity heterogeneous tuple type ({@code PTuple<...>}). */
    record TupleDataType(List<DataTypeView> elements) implements DataTypeView {
        /** Validates and defensively copies tuple element types. */
        public TupleDataType {
            elements = List.copyOf(Objects.requireNonNull(elements, "elements must not be null"));
        }

        /** Returns {@link DataTypeKind#TUPLE}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.TUPLE;
        }

        /** Returns {@code PTuple<e1, e2, ...>}. */
        @Override
        public String getDisplayName() {
            return "PTuple<" + elements.stream()
                    .map(DataTypeView::getDisplayName)
                    .collect(Collectors.joining(", ")) + ">";
        }
    }

    /** Singleton {@code Null} data type. */
    record NullDataType() implements DataTypeView {
        /** Singleton instance of {@link NullDataType}. */
        public static final NullDataType INSTANCE = new NullDataType();

        /** Returns {@link DataTypeKind#NULL}. */
        @Override
        public DataTypeKind getKind() {
            return DataTypeKind.NULL;
        }

        /** Returns {@code "Null"}. */
        @Override
        public String getDisplayName() {
            return "Null";
        }
    }

    /**
     * Converts an EMF {@link DataType} into an immutable {@link DataTypeView}.
     */
    static DataTypeView fromEcore(DataType dataType) {
        return switch (dataType) {
            case null -> NullDataType.INSTANCE;
            case Null _ -> NullDataType.INSTANCE;
            case PrimitiveType pt -> new PrimitiveDataType(pt.getName());
            case PList list -> new ListDataType(fromEcore(list.getElementType()));
            case PSet set -> new SetDataType(fromEcore(set.getElementType()));
            case PMap map -> new MapDataType(
                    new PrimitiveDataType(map.getKeyType() != null ? map.getKeyType().getName() : ""),
                    fromEcore(map.getValueType()));
            case PTuple tuple -> new TupleDataType(
                    tuple.getElements().stream().map(DataTypeView::fromEcore).toList());
            default -> throw new IllegalArgumentException("Unsupported DataType: " + dataType.getClass().getName());
        };
    }
}

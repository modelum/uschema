package es.um.uschema.api;

import java.util.Objects;

import es.um.uschema.USchema.StructuralVariation;

/**
 * Lightweight identifier of a {@link VariationView} belonging to a schema type.
 */
public final class VariationRef {

    private final String schemaTypeName;
    private final int variationId;
    private final StructuralVariation target;

    /** Creates a reference to the given schema type name and variation ID. */
    public VariationRef(String schemaTypeName, int variationId) {
        this(schemaTypeName, variationId, null);
    }

    VariationRef(String schemaTypeName, int variationId, StructuralVariation target) {
        this.schemaTypeName = Objects.requireNonNull(schemaTypeName, "schemaTypeName must not be null");
        this.variationId = variationId;
        this.target = target;
    }

    /** Returns the owning schema type name. */
    public String schemaTypeName() {
        return schemaTypeName;
    }

    /** Returns the referenced variation ID. */
    public int variationId() {
        return variationId;
    }

    StructuralVariation target() {
        return target;
    }

    /** Formats this reference as {@code <schemaTypeName>_<variationId>}. */
    public String format() {
        return schemaTypeName + "_" + variationId;
    }

    /** Compares variation references by schema type name and variation ID. */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof VariationRef other)) {
            return false;
        }
        return variationId == other.variationId && schemaTypeName.equals(other.schemaTypeName);
    }

    /** Returns a hash code based on schema type name and variation ID. */
    @Override
    public int hashCode() {
        return Objects.hash(schemaTypeName, variationId);
    }

    /** Returns {@link #format()}. */
    @Override
    public String toString() {
        return format();
    }
}

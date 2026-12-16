package es.um.uschema.api;

/**
 * Multiplicity bounds of a U-Schema reference or aggregate.
 * In U-Schema/EMF, {@code upperBound == -1} represents an unbounded ("*") multiplicity.
 */
public record Cardinality(int lowerBound, int upperBound) {

    private static final Cardinality UNSPECIFIED = new Cardinality(0, 0);

    /** Returns the singleton unspecified cardinality ({@code 0..0}). */
    public static Cardinality unspecified() {
        return UNSPECIFIED;
    }

    /** Returns {@code true} if at least one bound is non-zero. */
    public boolean isSpecified() {
        return !(lowerBound == 0 && upperBound == 0);
    }

    /** Returns {@code true} if this cardinality is specified and allows zero elements. */
    public boolean isOptional() {
        return isSpecified() && lowerBound == 0;
    }

    /** Returns {@code true} if the upper bound is unbounded ({@code -1}). */
    public boolean isUnbounded() {
        return upperBound == -1;
    }

    /** Returns {@code true} if the upper bound allows more than one element. */
    public boolean isMany() {
        return upperBound == -1 || upperBound > 1;
    }

    /**
     * Formats the cardinality as a UML-like range string (e.g. {@code "1..1"}, {@code "0..*"},
     * {@code "1..*"}), or {@code "unspecified"} when both bounds are 0.
     */
    public String format() {
        if (!isSpecified()) {
            return "unspecified";
        }
        String upper = isUnbounded() ? "*" : Integer.toString(upperBound);
        return lowerBound + ".." + upper;
    }

    /** Returns the formatted range string produced by {@link #format()}. */
    @Override
    public String toString() {
        return format();
    }
}

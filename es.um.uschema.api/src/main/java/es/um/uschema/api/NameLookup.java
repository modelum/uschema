package es.um.uschema.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import es.um.uschema.USchema.StructuralVariation;

/**
 * Unified name lookup for views and editor operations: exact matches always win over
 * case-insensitive fallback, and ambiguous fallbacks never silently pick a candidate.
 */
final class NameLookup {
    private NameLookup() {}

    record VariationMatch<T>(StructuralVariation variation, T match) {}

    static <T> Optional<T> find(Collection<T> items, Function<T, String> nameOf, String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        for (T item : items) {
            if (query.equals(nameOf.apply(item))) {
                return Optional.of(item);
            }
        }
        String normalized = normalize(query);
        T match = null;
        for (T item : items) {
            String itemName = nameOf.apply(item);
            if (itemName != null && normalize(itemName).equals(normalized)) {
                if (match != null) {
                    return Optional.empty();
                }
                match = item;
            }
        }
        return Optional.ofNullable(match);
    }

    static <T> T require(Collection<T> items, Function<T, String> nameOf, String query, String kind) {
        requireNonBlank(query, kind);
        T exact = null;
        for (T item : items) {
            if (query.equals(nameOf.apply(item))) {
                if (exact != null) {
                    throw new IllegalArgumentException("Ambiguous " + kind + ": " + query);
                }
                exact = item;
            }
        }
        if (exact != null) {
            return exact;
        }
        String normalized = normalize(query);
        T ci = null;
        for (T item : items) {
            String itemName = nameOf.apply(item);
            if (itemName != null && normalize(itemName).equals(normalized)) {
                if (ci != null) {
                    throw new IllegalArgumentException("Ambiguous " + kind + ": " + query);
                }
                ci = item;
            }
        }
        if (ci == null) {
            throw new IllegalArgumentException("Unknown " + kind + ": " + query);
        }
        return ci;
    }

    static <T> List<VariationMatch<T>> selectInVariations(
            List<StructuralVariation> variations,
            Function<StructuralVariation, List<T>> itemsOf,
            Function<T, String> nameOf,
            String query,
            String kind) {
        requireNonBlank(query, kind);
        List<VariationMatch<T>> exactMatches = new ArrayList<>();
        for (StructuralVariation variation : variations) {
            T match = null;
            for (T item : itemsOf.apply(variation)) {
                if (query.equals(nameOf.apply(item))) {
                    if (match != null) {
                        throw new IllegalArgumentException("Ambiguous " + kind + ": " + query);
                    }
                    match = item;
                }
            }
            if (match != null) {
                exactMatches.add(new VariationMatch<>(variation, match));
            }
        }
        if (!exactMatches.isEmpty()) {
            return exactMatches;
        }

        String normalized = normalize(query);
        List<VariationMatch<T>> ciMatches = new ArrayList<>();
        String matchedName = null;
        for (StructuralVariation variation : variations) {
            T match = null;
            for (T item : itemsOf.apply(variation)) {
                String itemName = nameOf.apply(item);
                if (itemName != null && normalize(itemName).equals(normalized)) {
                    if (match != null) {
                        throw new IllegalArgumentException("Ambiguous " + kind + ": " + query);
                    }
                    if (matchedName != null && !matchedName.equals(itemName)) {
                        throw new IllegalArgumentException("Ambiguous " + kind + ": " + query);
                    }
                    match = item;
                    matchedName = itemName;
                }
            }
            if (match != null) {
                ciMatches.add(new VariationMatch<>(variation, match));
            }
        }
        if (ciMatches.isEmpty()) {
            throw new IllegalArgumentException("Unknown " + kind + ": " + query);
        }
        return ciMatches;
    }

    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    static void requireNonBlank(String value, String kind) {
        if (value == null || value.isBlank()) {
            String label = Character.toUpperCase(kind.charAt(0)) + kind.substring(1);
            throw new IllegalArgumentException(label + " name must not be blank");
        }
    }
}

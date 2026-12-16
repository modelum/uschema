package es.um.uschema.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Immutable in-memory repository of loaded {@link SchemaView} instances.
 * Designed for listing available schemas and looking them up by name.
 *
 * <p>Every schema in a repository must have a non-null, non-blank name so that it
 * can be retrieved via {@link #findSchema(String)} and {@link #contains(String)}.
 * Schemas whose name is {@code null}, empty, or contains only whitespace are rejected
 * with an {@link IllegalArgumentException} by {@link #of(SchemaView...)},
 * {@link #of(List)}, and {@link #fromDirectory(Path)}.
 *
 * <p>Schema names must also be unique case-insensitively across the repository.
 * Attempting to register or load multiple schemas whose names match either
 * exactly or case-insensitively (using {@link Locale#ROOT}) throws an
 * {@link IllegalArgumentException}.
 *
 * <p>Lookup methods ({@link #findSchema(String)} and {@link #contains(String)})
 * treat {@code null}, empty, and blank names as absent and return
 * {@link Optional#empty()} / {@code false}.
 */
public final class SchemaRepository {

    private final List<SchemaView> schemas;
    private final Map<String, SchemaView> byExactName;
    private final Map<String, SchemaView> byLowerName;

    private SchemaRepository(List<SchemaView> schemas) {
        Map<String, SchemaView> exact = new LinkedHashMap<>();
        Map<String, SchemaView> lower = new HashMap<>();

        for (SchemaView schema : schemas) {
            Objects.requireNonNull(schema, "schema must not be null");
            String name = schema.getName();
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Schema name must not be blank");
            }
            if (exact.putIfAbsent(name, schema) != null) {
                throw new IllegalArgumentException("Duplicate schema name: '" + name + "'");
            }
            SchemaView existing = lower.putIfAbsent(normalize(name), schema);
            if (existing != null) {
                throw new IllegalArgumentException(
                        "Duplicate schema name (case-insensitive collision): '" + name
                                + "' conflicts with existing schema '" + existing.getName() + "'");
            }
        }

        this.schemas = List.copyOf(exact.values());
        this.byExactName = Map.copyOf(exact);
        this.byLowerName = Map.copyOf(lower);
    }

    /**
     * Loads all {@code .xmi} and {@code .uschema} files in {@code directory} (non-recursive),
     * sorted alphabetically by file name.
     *
     * @param directory directory containing schema files
     * @return a repository holding the loaded schemas
     * @throws USchemaLoadException if {@code directory} is not a directory or a schema file cannot be read
     * @throws IllegalArgumentException if any schema has a {@code null} or blank name,
     *         or if two schema files define the same schema name (exact or case-insensitive match)
     */
    public static SchemaRepository fromDirectory(Path directory) {
        Objects.requireNonNull(directory, "directory must not be null");
        if (!Files.isDirectory(directory)) {
            throw new USchemaLoadException("Schema directory does not exist: " + directory);
        }

        try (Stream<Path> files = Files.list(directory)) {
            List<SchemaView> loaded = files
                    .filter(Files::isRegularFile)
                    .filter(SchemaRepository::isSchemaFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .map(USchemaLoader::load)
                    .toList();
            return new SchemaRepository(loaded);
        } catch (IOException e) {
            throw new USchemaLoadException("Failed to list schemas in directory: " + directory, e);
        }
    }

    /**
     * Creates a repository from an explicit list of {@link SchemaView} instances.
     *
     * @param schemas schemas to include in the repository
     * @return a repository holding the given schemas
     * @throws NullPointerException if {@code schemas} or any element is {@code null}
     * @throws IllegalArgumentException if any schema has a {@code null} or blank name,
     *         or if two schemas have the same name (exact or case-insensitive match)
     */
    public static SchemaRepository of(SchemaView... schemas) {
        Objects.requireNonNull(schemas, "schemas must not be null");
        return new SchemaRepository(List.of(schemas));
    }

    /**
     * Creates a repository from a collection of {@link SchemaView} instances.
     *
     * @param schemas schemas to include in the repository
     * @return a repository holding the given schemas
     * @throws NullPointerException if {@code schemas} or any element is {@code null}
     * @throws IllegalArgumentException if any schema has a {@code null} or blank name,
     *         or if two schemas have the same name (exact or case-insensitive match)
     */
    public static SchemaRepository of(List<SchemaView> schemas) {
        Objects.requireNonNull(schemas, "schemas must not be null");
        return new SchemaRepository(schemas);
    }

    /** Returns the names of all loaded schemas in repository order. */
    public List<String> getSchemaNames() {
        return schemas.stream().map(SchemaView::getName).toList();
    }

    /** Returns an immutable list of all loaded schemas in repository order. */
    public List<SchemaView> getSchemas() {
        return schemas;
    }

    /**
     * Finds a schema by name (exact match preferred, case-insensitive fallback).
     *
     * @param name schema name to look up
     * @return the matching schema, or {@link Optional#empty()} if {@code name} is
     *         {@code null}, blank, or not present in this repository
     */
    public Optional<SchemaView> findSchema(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        SchemaView exact = byExactName.get(name);
        if (exact != null) {
            return Optional.of(exact);
        }
        return Optional.ofNullable(byLowerName.get(normalize(name)));
    }

    /**
     * Returns whether this repository contains a schema with the given name
     * (case-insensitive).
     *
     * @param name schema name to check
     * @return {@code true} if a matching schema exists, {@code false} if {@code name}
     *         is {@code null}, blank, or not present
     */
    public boolean contains(String name) {
        return findSchema(name).isPresent();
    }

    /** Returns the number of schemas in this repository. */
    public int size() {
        return schemas.size();
    }

    /** Returns {@code true} if this repository contains no schemas. */
    public boolean isEmpty() {
        return schemas.isEmpty();
    }

    private static boolean isSchemaFile(Path path) {
        return USchemaLoader.hasSchemaExtension(path.getFileName().toString());
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}

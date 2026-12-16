package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.resource.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import es.um.uschema.USchema.USchema;

class USchemaWriterTest {

    private static final Path TIENDA_XMI = Path.of("examples", "schemas", "tienda.xmi");
    private static final Path UNIVERSIDAD_XMI = Path.of("examples", "schemas", "universidad.xmi");

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @ValueSource(strings = { "roundtrip.xmi", "roundtrip.Uschema", "roundtrip.XMI", "nested/dir/roundtrip.uschema" })
    void roundTripsTiendaAndUniversidadViaPath(String relativeTarget) {
        SchemaView tienda = USchemaLoader.load(TIENDA_XMI);
        Path tiendaOut = tempDir.resolve("tienda_" + relativeTarget);
        USchemaWriter.save(tienda, tiendaOut);
        assertTrue(Files.isRegularFile(tiendaOut));
        SchemaView tiendaReloaded = USchemaLoader.load(tiendaOut);
        assertSchemasEquivalent(tienda, tiendaReloaded);

        SchemaView universidad = USchemaLoader.load(UNIVERSIDAD_XMI);
        Path universidadOut = tempDir.resolve("universidad_" + relativeTarget);
        USchemaWriter.save(universidad, universidadOut);
        assertTrue(Files.isRegularFile(universidadOut));
        SchemaView universidadReloaded = USchemaLoader.load(universidadOut);
        assertSchemasEquivalent(universidad, universidadReloaded);
    }

    @Test
    void roundTripsRawUSchemaViaPathAndOutputStream() {
        SchemaView universidad = USchemaLoader.load(UNIVERSIDAD_XMI);
        USchema raw = universidad.unwrap();

        Path outPath = tempDir.resolve("raw.Uschema");
        USchemaWriter.save(raw, outPath);
        assertSchemasEquivalent(universidad, USchemaLoader.load(outPath));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        USchemaWriter.write(raw, out);
        SchemaView reloaded = USchemaLoader.load(new ByteArrayInputStream(out.toByteArray()), "raw.xmi");
        assertSchemasEquivalent(universidad, reloaded);
    }

    @Test
    void roundTripsViaOutputStream() {
        SchemaView tienda = USchemaLoader.load(TIENDA_XMI);
        ByteArrayOutputStream tiendaBytes = new ByteArrayOutputStream();
        USchemaWriter.write(tienda, tiendaBytes);
        SchemaView tiendaReloaded = USchemaLoader.load(
                new ByteArrayInputStream(tiendaBytes.toByteArray()), "roundtrip.xmi");
        assertSchemasEquivalent(tienda, tiendaReloaded);

        SchemaView universidad = USchemaLoader.load(UNIVERSIDAD_XMI);
        ByteArrayOutputStream universidadBytes = new ByteArrayOutputStream();
        USchemaWriter.write(universidad, universidadBytes, "roundtrip.Uschema");
        SchemaView universidadReloaded = USchemaLoader.load(
                new ByteArrayInputStream(universidadBytes.toByteArray()), "roundtrip.Uschema");
        assertSchemasEquivalent(universidad, universidadReloaded);
    }

    @Test
    void doesNotMutateGlobalResourceFactoryRegistry() {
        Map<String, Object> globalMap = Resource.Factory.Registry.INSTANCE.getExtensionToFactoryMap();
        Map<String, Object> before = new HashMap<>(globalMap);

        SchemaView tienda = USchemaLoader.load(TIENDA_XMI);
        USchemaWriter.save(tienda, tempDir.resolve("isolated.xmi"));
        USchemaWriter.save(tienda, tempDir.resolve("isolated.Uschema"));
        USchemaWriter.save(tienda, tempDir.resolve("isolated.XMI"));
        USchemaWriter.write(tienda, new ByteArrayOutputStream(), "stream.uschema");

        assertEquals(before, globalMap, "Global Resource.Factory.Registry must not be mutated");
        for (String ext : List.of("uschema", "Uschema", "XMI")) {
            assertFalse(globalMap.containsKey(ext),
                    "Global registry must not contain extension '" + ext + "'");
        }
    }

    @Test
    void doesNotMutateOrReparentSourceModelResource() {
        SchemaView universidad = USchemaLoader.load(UNIVERSIDAD_XMI);
        USchema source = universidad.unwrap();
        Resource originalResource = source.eResource();

        USchemaWriter.save(universidad, tempDir.resolve("copy.xmi"));
        USchemaWriter.write(universidad, new ByteArrayOutputStream());

        assertSame(originalResource, source.eResource(),
                "Source USchema eResource must not be mutated or reparented");
        assertSame(source, universidad.unwrap());
    }

    @ParameterizedTest
    @ValueSource(strings = { "model.txt", "model.json", "no_extension", "model.xmi.bak" })
    void rejectsUnsupportedFileExtensions(String fileName) {
        SchemaView tienda = USchemaLoader.load(TIENDA_XMI);
        Path target = tempDir.resolve(fileName);

        assertThrows(IllegalArgumentException.class, () -> USchemaWriter.save(tienda, target));
        assertThrows(IllegalArgumentException.class, () -> USchemaWriter.save(tienda.unwrap(), target));
        assertFalse(Files.exists(target));
    }

    @Test
    void rejectsNullArguments() {
        SchemaView tienda = USchemaLoader.load(TIENDA_XMI);
        Path validPath = tempDir.resolve("valid.xmi");
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertThrows(NullPointerException.class, () -> USchemaWriter.save((SchemaView) null, validPath));
        assertThrows(NullPointerException.class, () -> USchemaWriter.save((USchema) null, validPath));
        assertThrows(NullPointerException.class, () -> USchemaWriter.save(tienda, null));
        assertThrows(NullPointerException.class, () -> USchemaWriter.write((SchemaView) null, out));
        assertThrows(NullPointerException.class, () -> USchemaWriter.write((USchema) null, out));
        assertThrows(NullPointerException.class, () -> USchemaWriter.write(tienda, null));
    }

    private static void assertSchemasEquivalent(SchemaView expected, SchemaView actual) {
        assertEquals(expected.getSummary(), actual.getSummary());
        assertEquals(expected.getEntities().size(), actual.getEntities().size());
        assertEquals(expected.getRelationshipTypes().size(), actual.getRelationshipTypes().size());

        for (EntityView expectedEntity : expected.getEntities()) {
            EntityView actualEntity = actual.findEntity(expectedEntity.getName()).orElseThrow();
            assertEquals(expectedEntity.isRoot(), actualEntity.isRoot());
            assertEquals(expectedEntity.getVariationCount(), actualEntity.getVariationCount());
            assertEquals(
                    expectedEntity.getParents().stream().map(SchemaTypeView::getName).toList(),
                    actualEntity.getParents().stream().map(SchemaTypeView::getName).toList());
            assertSchemaTypeFeaturesEqual(expectedEntity, actualEntity);
        }

        for (RelationshipTypeView expectedRel : expected.getRelationshipTypes()) {
            RelationshipTypeView actualRel = actual.findRelationshipType(expectedRel.getName()).orElseThrow();
            assertEquals(expectedRel.getVariationCount(), actualRel.getVariationCount());
            assertSchemaTypeFeaturesEqual(expectedRel, actualRel);
        }
    }

    private static void assertSchemaTypeFeaturesEqual(SchemaTypeView expected, SchemaTypeView actual) {
        assertEquals(expected.getAttributes(), actual.getAttributes());
        assertEquals(expected.getKeys(), actual.getKeys());
        assertEquals(expected.getReferences(), actual.getReferences());
        assertEquals(expected.getAggregates(), actual.getAggregates());
    }
}

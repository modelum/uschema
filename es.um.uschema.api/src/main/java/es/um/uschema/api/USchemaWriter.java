package es.um.uschema.api;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceFactoryRegistryImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.BasicExtendedMetaData;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.ExtendedMetaData;
import org.eclipse.emf.ecore.xmi.XMLResource;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;

import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaPackage;

/**
 * Entry point for serializing U-Schema models ({@code .xmi} / {@code .uschema}) from
 * {@link SchemaView} or {@link USchema} instances without mutating the global EMF registry
 * or the caller's model containment.
 *
 * <p>File saves stage the complete XMI in the destination directory. A serialization
 * or stream-close failure leaves the existing file intact. Replacement uses an atomic
 * move where supported. Otherwise a regular replacing move is used, which cannot
 * guarantee atomicity if interrupted during the move. Replacement operates on the
 * directory entry, so it replaces a symbolic link rather than updating its target.
 *
 * <pre>{@code
 * var schema = USchemaLoader.load(Path.of("source.xmi"));
 * USchemaWriter.save(schema, Path.of("output/model.uschema"));
 * }</pre>
 */
public final class USchemaWriter {

    private static final String XMI_EXTENSION = "xmi";
    private static final String USCHEMA_EXTENSION = "uschema";
    private static final String DEFAULT_RESOURCE_NAME = "model.xmi";
    private static final String UTF_8 = "UTF-8";

    private USchemaWriter() {
    }

    /**
     * Saves a {@link SchemaView}'s underlying U-Schema model to a file on disk
     * ({@code .xmi} or {@code .uschema}, case-insensitive).
     *
     * @param schema   the schema view to serialize
     * @param filePath target file path ending in {@code .xmi} or {@code .uschema}
     * @throws NullPointerException     if {@code schema} or {@code filePath} is null
     * @throws IllegalArgumentException if {@code filePath} does not have a {@code .xmi} or {@code .uschema} extension
     * @throws USchemaLoadException     if parent directories cannot be created or serialization fails
     */
    public static void save(SchemaView schema, Path filePath) {
        Objects.requireNonNull(schema, "schema must not be null");
        save(schema.unwrap(), filePath);
    }

    /**
     * Saves an EMF {@link USchema} model to a file on disk
     * ({@code .xmi} or {@code .uschema}, case-insensitive).
     *
     * @param schema   the U-Schema model to serialize
     * @param filePath target file path ending in {@code .xmi} or {@code .uschema}
     * @throws NullPointerException     if {@code schema} or {@code filePath} is null
     * @throws IllegalArgumentException if {@code filePath} does not have a {@code .xmi} or {@code .uschema} extension
     * @throws USchemaLoadException     if parent directories cannot be created or serialization fails
     */
    public static void save(USchema schema, Path filePath) {
        Objects.requireNonNull(schema, "schema must not be null");
        Objects.requireNonNull(filePath, "filePath must not be null");

        Path fileName = filePath.getFileName();
        if (fileName == null || !USchemaLoader.hasSchemaExtension(fileName.toString())) {
            throw new IllegalArgumentException(
                    "Unsupported U-Schema file extension (expected .xmi or .uschema): " + filePath);
        }

        Path absolutePath = filePath.toAbsolutePath();
        try {
            Path parent = Files.createDirectories(absolutePath.getParent());
            if (Files.isDirectory(absolutePath)) {
                throw new USchemaLoadException("Destination is a directory: " + filePath);
            }
            Path temporary = Files.createTempFile(parent, ".uschema-", ".tmp");
            try {
                // Use the final URI for EMF's relative references, regardless of the staging filename.
                try (OutputStream out = Files.newOutputStream(temporary)) {
                    write(schema, out, absolutePath.toString());
                }
                try {
                    Files.move(temporary, absolutePath, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, absolutePath, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException | RuntimeException | Error failure) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException | SecurityException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
                throw failure;
            }
        } catch (USchemaLoadException e) {
            throw e;
        } catch (IOException e) {
            throw new USchemaLoadException("Failed to save U-Schema model to " + filePath, e);
        } catch (Exception e) {
            throw new USchemaLoadException("Failed to serialize U-Schema model to " + filePath, e);
        }
    }

    /**
     * Writes a {@link SchemaView}'s underlying U-Schema model as XMI to an {@link OutputStream}.
     *
     * @param schema       the schema view to serialize
     * @param outputStream destination stream
     * @throws NullPointerException if {@code schema} or {@code outputStream} is null
     * @throws USchemaLoadException if serialization fails
     */
    public static void write(SchemaView schema, OutputStream outputStream) {
        write(schema, outputStream, DEFAULT_RESOURCE_NAME);
    }

    /**
     * Writes a {@link SchemaView}'s underlying U-Schema model as XMI to an {@link OutputStream}
     * using the given virtual resource name.
     *
     * @param schema       the schema view to serialize
     * @param outputStream destination stream
     * @param resourceName virtual resource name (defaults to {@code model.xmi} if null/blank)
     * @throws NullPointerException if {@code schema} or {@code outputStream} is null
     * @throws USchemaLoadException if serialization fails
     */
    public static void write(SchemaView schema, OutputStream outputStream, String resourceName) {
        Objects.requireNonNull(schema, "schema must not be null");
        write(schema.unwrap(), outputStream, resourceName);
    }

    /**
     * Writes an EMF {@link USchema} model as XMI to an {@link OutputStream}.
     *
     * @param schema       the U-Schema model to serialize
     * @param outputStream destination stream
     * @throws NullPointerException if {@code schema} or {@code outputStream} is null
     * @throws USchemaLoadException if serialization fails
     */
    public static void write(USchema schema, OutputStream outputStream) {
        write(schema, outputStream, DEFAULT_RESOURCE_NAME);
    }

    /**
     * Writes an EMF {@link USchema} model as XMI to an {@link OutputStream}
     * using the given virtual resource name.
     *
     * @param schema       the U-Schema model to serialize
     * @param outputStream destination stream
     * @param resourceName virtual resource name (defaults to {@code model.xmi} if null/blank)
     * @throws NullPointerException if {@code schema} or {@code outputStream} is null
     * @throws USchemaLoadException if serialization fails
     */
    public static void write(USchema schema, OutputStream outputStream, String resourceName) {
        Objects.requireNonNull(schema, "schema must not be null");
        Objects.requireNonNull(outputStream, "outputStream must not be null");

        String effectiveName = (resourceName == null || resourceName.isBlank()) ? DEFAULT_RESOURCE_NAME : resourceName;
        if (!USchemaLoader.hasSchemaExtension(effectiveName)) {
            effectiveName = effectiveName + "." + XMI_EXTENSION;
        }

        try {
            ResourceSet resourceSet = newResourceSet();
            Resource resource = resourceSet.createResource(URI.createFileURI(effectiveName));
            if (resource == null) {
                throw new USchemaLoadException("Failed to create XMI resource for stream: " + effectiveName);
            }
            resource.getContents().add(EcoreUtil.copy(schema));
            resource.save(outputStream, createSaveOptions(resourceSet));
        } catch (USchemaLoadException e) {
            throw e;
        } catch (IOException e) {
            throw new USchemaLoadException("Failed to write U-Schema stream: " + effectiveName, e);
        } catch (Exception e) {
            throw new USchemaLoadException("Failed to serialize U-Schema stream: " + effectiveName, e);
        }
    }

    private static ResourceSet newResourceSet() {
        ResourceSet resourceSet = new ResourceSetImpl();
        Resource.Factory xmiFactory = new XMIResourceFactoryImpl();
        Resource.Factory.Registry registry = new ResourceFactoryRegistryImpl() {
            @Override
            public Resource.Factory getFactory(URI uri, String contentType) {
                if (uri != null && USchemaLoader.isSupportedExtension(uri.fileExtension())) {
                    return xmiFactory;
                }
                return super.getFactory(uri, contentType);
            }

            @Override
            protected Resource.Factory delegatedGetFactory(URI uri, String contentType) {
                return Resource.Factory.Registry.INSTANCE.getFactory(uri, contentType);
            }
        };
        registry.getExtensionToFactoryMap().put(XMI_EXTENSION, xmiFactory);
        registry.getExtensionToFactoryMap().put(USCHEMA_EXTENSION, xmiFactory);
        resourceSet.setResourceFactoryRegistry(registry);

        resourceSet.getPackageRegistry().put(USchemaPackage.eNS_URI, USchemaPackage.eINSTANCE);
        return resourceSet;
    }

    private static Map<Object, Object> createSaveOptions(ResourceSet resourceSet) {
        ExtendedMetaData extendedMetaData = new BasicExtendedMetaData(resourceSet.getPackageRegistry());
        Map<Object, Object> options = new HashMap<>();
        options.put(XMLResource.OPTION_ENCODING, UTF_8);
        options.put(XMLResource.OPTION_EXTENDED_META_DATA, extendedMetaData);
        return options;
    }
}

package es.um.uschema.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.TreeIterator;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.InternalEObject;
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
 * Entry point for loading U-Schema models ({@code .xmi} / {@code .uschema}) into read-only
 * {@link SchemaView} instances without interacting with EMF directly.
 */
public final class USchemaLoader {

    private static final String XMI_EXTENSION = "xmi";
    private static final String USCHEMA_EXTENSION = "uschema";

    private USchemaLoader() {
    }

    /**
     * Loads a U-Schema model from a file on disk ({@code .xmi} or {@code .uschema}).
     * <p>
     * Only single-root resources containing one {@link USchema} element are supported;
     * resources with multiple root elements are rejected with {@link USchemaLoadException}.
     *
     * @param filePath path to the U-Schema file
     * @return a read-only {@link SchemaView} for the loaded schema
     * @throws USchemaLoadException if the file does not exist, cannot be parsed, or does not contain
     *                              exactly one {@link USchema} root element
     */
    public static SchemaView load(Path filePath) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        if (!Files.isRegularFile(filePath)) {
            throw new USchemaLoadException("U-Schema file does not exist: " + filePath);
        }

        ResourceSet resourceSet = newResourceSet();
        try {
            Resource resource = resourceSet.getResource(URI.createFileURI(filePath.toAbsolutePath().toString()), true);
            return extractSchema(resource, filePath.toString());
        } catch (USchemaLoadException e) {
            throw e;
        } catch (Exception e) {
            throw new USchemaLoadException("Failed to load U-Schema model from " + filePath, e);
        }
    }

    /**
     * Loads a U-Schema model from an {@link InputStream} (for example, a classpath resource).
     * <p>
     * Only single-root resources containing one {@link USchema} element are supported;
     * resources with multiple root elements are rejected with {@link USchemaLoadException}.
     *
     * @param inputStream stream containing XMI content
     * @param resourceName virtual resource name ending in {@code .xmi} or {@code .uschema}
     * @return a read-only {@link SchemaView} for the loaded schema
     * @throws USchemaLoadException if the stream cannot be read/parsed or does not contain
     *                              exactly one {@link USchema} root element
     */
    public static SchemaView load(InputStream inputStream, String resourceName) {
        Objects.requireNonNull(inputStream, "inputStream must not be null");
        String effectiveName = (resourceName == null || resourceName.isBlank()) ? "model.xmi" : resourceName;
        if (!hasSchemaExtension(effectiveName)) {
            effectiveName = effectiveName + ".xmi";
        }

        ResourceSet resourceSet = newResourceSet();
        Resource resource = resourceSet.createResource(URI.createFileURI(effectiveName));
        try {
            resource.load(inputStream, resourceSet.getLoadOptions());
            return extractSchema(resource, effectiveName);
        } catch (IOException e) {
            throw new USchemaLoadException("Failed to read U-Schema stream: " + effectiveName, e);
        } catch (USchemaLoadException e) {
            throw e;
        } catch (Exception e) {
            throw new USchemaLoadException("Failed to parse U-Schema stream: " + effectiveName, e);
        }
    }

    /**
     * Wraps an already loaded or in-memory EMF {@link USchema} instance.
     */
    public static SchemaView from(USchema schema) {
        return new SchemaView(schema);
    }

    static boolean hasSchemaExtension(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith("." + XMI_EXTENSION) || lower.endsWith("." + USCHEMA_EXTENSION);
    }

    static boolean isSupportedExtension(String extension) {
        if (extension == null) {
            return false;
        }
        String lower = extension.toLowerCase(Locale.ROOT);
        return XMI_EXTENSION.equals(lower) || USCHEMA_EXTENSION.equals(lower);
    }

    private static ResourceSet newResourceSet() {
        ResourceSet resourceSet = new ResourceSetImpl();
        Resource.Factory xmiFactory = new XMIResourceFactoryImpl();
        Resource.Factory.Registry registry = new ResourceFactoryRegistryImpl() {
            @Override
            public Resource.Factory getFactory(URI uri, String contentType) {
                if (uri != null && isSupportedExtension(uri.fileExtension())) {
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
        ExtendedMetaData extendedMetaData = new BasicExtendedMetaData(resourceSet.getPackageRegistry());
        resourceSet.getLoadOptions().put(XMLResource.OPTION_EXTENDED_META_DATA, extendedMetaData);
        resourceSet.getLoadOptions().put(XMLResource.OPTION_DEFER_IDREF_RESOLUTION, Boolean.TRUE);
        return resourceSet;
    }

    private static SchemaView extractSchema(Resource resource, String sourceDescription) {
        if (resource == null) {
            throw new USchemaLoadException("U-Schema resource is empty: " + sourceDescription);
        }
        validateResourceErrors(resource, sourceDescription);
        if (resource.getContents().isEmpty()) {
            throw new USchemaLoadException("U-Schema resource is empty: " + sourceDescription);
        }
        if (resource.getContents().size() > 1) {
            throw new USchemaLoadException(
                    "U-Schema resource must contain a single root element (" + sourceDescription
                            + "), found " + resource.getContents().size());
        }
        EObject root = resource.getContents().getFirst();
        if (!(root instanceof USchema schema)) {
            throw new USchemaLoadException(
                    "Root element in " + sourceDescription + " is not a USchema (found "
                            + root.eClass().getName() + ")");
        }
        if (resource.getResourceSet() != null) {
            EcoreUtil.resolveAll(resource.getResourceSet());
        } else {
            EcoreUtil.resolveAll(resource);
        }
        validateResourceErrors(resource, sourceDescription);
        validateNoUnresolvedProxies(schema, sourceDescription);
        return new SchemaView(schema);
    }

    private static void validateResourceErrors(Resource resource, String sourceDescription) {
        if (!resource.getErrors().isEmpty()) {
            String details = resource.getErrors().stream()
                    .map(USchemaLoader::formatDiagnostic)
                    .collect(Collectors.joining("; "));
            throw new USchemaLoadException(
                    "U-Schema resource contains load errors (" + sourceDescription + "): " + details);
        }
    }

    private static String formatDiagnostic(Resource.Diagnostic diagnostic) {
        StringBuilder sb = new StringBuilder();
        if (diagnostic.getLine() > 0) {
            sb.append("line ").append(diagnostic.getLine());
            if (diagnostic.getColumn() > 0) {
                sb.append(':').append(diagnostic.getColumn());
            }
            sb.append(": ");
        }
        sb.append(diagnostic.getMessage());
        return sb.toString();
    }

    private static void validateNoUnresolvedProxies(USchema schema, String sourceDescription) {
        List<String> unresolved = new ArrayList<>();
        checkObjectAndCrossReferences(schema, unresolved);
        TreeIterator<EObject> it = schema.eAllContents();
        while (it.hasNext()) {
            checkObjectAndCrossReferences(it.next(), unresolved);
        }
        if (!unresolved.isEmpty()) {
            throw new USchemaLoadException(
                    "U-Schema model contains unresolved proxy references (" + sourceDescription + "): "
                            + String.join("; ", unresolved));
        }
    }

    private static void checkObjectAndCrossReferences(EObject obj, List<String> unresolved) {
        if (obj.eIsProxy()) {
            unresolved.add(describeElement(obj) + " -> " + proxyUriOf(obj));
        }
        for (EObject target : obj.eCrossReferences()) {
            if (target.eIsProxy()) {
                unresolved.add(describeElement(obj) + " -> " + proxyUriOf(target));
            }
        }
    }

    private static String describeElement(EObject obj) {
        String typeName = obj.eClass().getName();
        EStructuralFeature nameFeature = obj.eClass().getEStructuralFeature("name");
        if (nameFeature != null && obj.eGet(nameFeature) instanceof String name && !name.isBlank()) {
            return typeName + " '" + name + "'";
        }
        return typeName;
    }

    private static URI proxyUriOf(EObject proxy) {
        if (proxy instanceof InternalEObject internal && internal.eProxyURI() != null) {
            return internal.eProxyURI();
        }
        return EcoreUtil.getURI(proxy);
    }
}

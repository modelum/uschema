package es.um.uschema.api;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.Feature;
import es.um.uschema.USchema.Key;
import es.um.uschema.USchema.PrimitiveType;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.USchema;

/** Checks the editor's model directly, before creating any views or writing files. */
final class ModelValidator {
    private ModelValidator() {}

    static List<String> validate(USchema schema) {
        List<String> errors = new ArrayList<>();
        if (missing(schema.getName())) {
            errors.add("Schema: missing name");
        }
        checkTypes(schema.getEntities(), errors);
        checkTypes(schema.getRelationships(), errors);

        // Check all required links, including nested collection types and cross-references.
        for (var it = schema.eAllContents(); it.hasNext();) {
            var object = it.next();
            for (var link : object.eClass().getEAllReferences()) {
                if (link.isRequired() && !object.eIsSet(link)) {
                    errors.add(location(object) + ": missing " + link.getName());
                }
            }
            for (var target : object.eCrossReferences()) {
                // A resolved object from a different XMI resource is a valid external link.
                if (target.eIsProxy() || (target.eResource() == null && !EcoreUtil.isAncestor(schema, target))) {
                    errors.add(location(object) + ": broken link to " + target.eClass().getName());
                }
            }
            if (object instanceof PrimitiveType primitive && missing(primitive.getName())) {
                errors.add(location(object) + ": missing primitive type name");
            }
        }
        return List.copyOf(errors);
    }

    private static void checkTypes(List<? extends SchemaType> types, List<String> errors) {
        Set<String> names = new HashSet<>();
        for (var type : types) {
            if (missing(type.getName())) {
                errors.add(location(type) + ": missing name");
            } else if (!names.add(type.getName().toLowerCase(Locale.ROOT))) {
                errors.add(location(type) + ": ambiguous type name");
            }
            for (var variation : type.getVariations()) {
                Set<String> features = new HashSet<>();
                for (Feature feature : variation.getFeatures()) {
                    String name = feature.getName();
                    if (missing(name)) {
                        if (!(feature instanceof Key)) {
                            errors.add(location(feature) + ": missing name");
                        }
                    } else if (!features.add(name)) {
                        errors.add(location(feature) + ": ambiguous feature name");
                    }
                    if (feature instanceof Reference ref) {
                        checkBounds(ref, ref.getLowerBound(), ref.getUpperBound(), errors);
                    } else if (feature instanceof Aggregate aggregate) {
                        checkBounds(aggregate, aggregate.getLowerBound(), aggregate.getUpperBound(), errors);
                    }
                }
            }
        }
    }

    private static void checkBounds(Feature feature, int lower, int upper, List<String> errors) {
        if (lower < 0 || (upper != -1 && upper < lower)) {
            errors.add(location(feature) + ": invalid cardinality " + lower + ".." + upper);
        }
    }

    private static boolean missing(String name) {
        return name == null || name.isBlank();
    }

    private static String location(EObject object) {
        String name = switch (object) {
            case Feature feature -> feature.getName();
            case SchemaType type -> type.getName();
            default -> null;
        };
        return object.eClass().getName() + (missing(name) ? "" : " '" + name + "'")
                + " at " + EcoreUtil.getURI(object).fragment();
    }
}

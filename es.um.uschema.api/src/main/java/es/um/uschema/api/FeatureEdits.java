package es.um.uschema.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.eclipse.emf.ecore.util.EcoreUtil;

import es.um.uschema.USchema.Aggregate;
import es.um.uschema.USchema.Attribute;
import es.um.uschema.USchema.Feature;
import es.um.uschema.USchema.Key;
import es.um.uschema.USchema.Reference;
import es.um.uschema.USchema.SchemaType;
import es.um.uschema.USchema.StructuralVariation;
import es.um.uschema.USchema.USchema;
import es.um.uschema.USchema.USchemaFactory;

/** Local feature edits on a live editor selection. */
final class FeatureEdits {
    private static final USchemaFactory FACTORY = USchemaFactory.eINSTANCE;
    private final SchemaType source;
    private final USchema schema;
    private final List<StructuralVariation> selection;

    FeatureEdits(SchemaType source, List<StructuralVariation> selection) {
        this.source = source;
        this.schema = (USchema) source.eContainer();
        this.selection = selection;
    }

    // Resolve every link before applying any mutation: even populating a detached
    // key or reference changes the inverse links on its attributes in EMF.
    private <T extends Feature> void edit(String name, Class<T> kind, Supplier<T> create,
            BiFunction<StructuralVariation, T, Runnable> prepare) {
        NameLookup.requireNonBlank(name, "feature");
        List<Runnable> changes = new ArrayList<>();
        if (create != null) {
            for (var variation : selection) {
                if (variation.getFeatures().stream().anyMatch(f -> name.equals(f.getName()))) {
                    throw new IllegalArgumentException("Feature already exists: " + name);
                }
                var feature = create.get();
                feature.setName(name);
                changes.add(() -> variation.getFeatures().add(feature));
                changes.add(prepare.apply(variation, feature));
            }
        } else {
            for (var match : NameLookup.selectInVariations(
                    selection, StructuralVariation::getFeatures, Feature::getName, name, "feature")) {
                if (!kind.isInstance(match.match())) {
                    throw new IllegalArgumentException("Expected " + kind.getSimpleName() + ": " + name);
                }
                changes.add(prepare.apply(match.variation(), kind.cast(match.match())));
            }
        }
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("No matching variation for " + name);
        }
        changes.forEach(Runnable::run);
    }

    void key(String name, boolean add, String[] names) {
        if (names.length == 0) {
            throw new IllegalArgumentException("A key requires at least one attribute");
        }
        if (add && (name == null || name.isBlank())) {
            List<Runnable> changes = new ArrayList<>();
            for (var variation : selection) {
                var key = FACTORY.createKey();
                var attributes = attributes(variation, names);
                for (var attribute : attributes) {
                    if (attribute.getKey() != null) {
                        throw new IllegalStateException("Attribute already belongs to a key: " + attribute.getName());
                    }
                }
                changes.add(() -> variation.getFeatures().add(key));
                changes.add(() -> replace(key.getAttributes(), attributes));
            }
            if (changes.isEmpty()) {
                throw new IllegalArgumentException("No matching variation for unnamed key");
            }
            changes.forEach(Runnable::run);
            return;
        }
        edit(name, Key.class, add ? FACTORY::createKey : null, (variation, key) -> {
            var attributes = attributes(variation, names);
            for (var attribute : attributes) {
                if (attribute.getKey() != null && attribute.getKey() != key) {
                    throw new IllegalStateException("Attribute already belongs to a key: " + attribute.getName());
                }
            }
            return () -> replace(key.getAttributes(), attributes);
        });
    }

    void reference(String name, boolean add, String target, int lower, int upper) {
        checkBounds(lower, upper);
        var destination = type(schema.getEntities(), target);
        edit(name, Reference.class, add ? FACTORY::createReference : null, (_, ref) -> {
            if (!add && ref.getRefsTo() != destination &&
                    (ref.getOpposite() != null || !incomingOpposites(ref).isEmpty())) {
                throw new IllegalStateException("Clear the opposite before changing the target of " + name);
            }
            return () -> {
                ref.setRefsTo(destination);
                ref.setLowerBound(lower);
                ref.setUpperBound(upper);
            };
        });
    }

    void backingAttributes(String name, String[] names) {
        edit(name, Reference.class, null, (variation, ref) -> {
            var attributes = attributes(variation, names);
            return () -> replace(ref.getAttributes(), attributes);
        });
    }

    void featuredBy(String name, String[] names) {
        var targets = Arrays.stream(names).map(n -> type(schema.getRelationships(), n))
                .flatMap(t -> variations(t).stream()).distinct().toList();
        edit(name, Reference.class, null, (_, ref) -> () -> replace(ref.getIsFeaturedBy(), targets));
    }

    void opposite(String name, String oppositeName) {
        var reverseBindings = new java.util.IdentityHashMap<Reference, Reference>();
        edit(name, Reference.class, null, (_, ref) -> {
            var incoming = incomingOpposites(ref);
            if (oppositeName == null) {
                return () -> {
                    incoming.forEach(other -> other.setOpposite(null));
                    ref.setOpposite(null);
                };
            }
            var target = ref.getRefsTo();
            if (target == null || target.eContainer() != schema) {
                throw new IllegalArgumentException("Expected a local reference target: " + name);
            }
            var opposites = NameLookup.selectInVariations(target.getVariations(),
                    v -> v.getFeatures().stream().filter(Reference.class::isInstance)
                            .map(Reference.class::cast).filter(r -> r.getRefsTo() == source).toList(),
                    Reference::getName, oppositeName, "opposite reference")
                    .stream().map(match -> match.match()).toList();
            if (incoming.stream().anyMatch(other -> !opposites.contains(other))) {
                throw new IllegalStateException("Conflicting opposite for " + name);
            }
            for (var opposite : opposites) {
                if (incomingOpposites(opposite).stream().anyMatch(other ->
                        ownerType(other) != source || !ref.getName().equals(other.getName()))
                        || (opposite.getOpposite() != null
                            && (ownerType(opposite.getOpposite()) != source
                                || !ref.getName().equals(opposite.getOpposite().getName())))) {
                    throw new IllegalStateException("Conflicting opposite for " + name);
                }
            }
            if (opposites.size() == 1) {
                return () -> ref.setOpposite(opposites.getFirst());
            }

            // EMF stores only one outgoing opposite. Point each repeated declaration
            // back to the unique source and let the view infer the shared inverse.
            for (var opposite : opposites) {
                if (reverseBindings.put(opposite, ref) != null) {
                    throw new IllegalArgumentException("Ambiguous many-to-many opposite: " + name);
                }
                if (opposite.getOpposite() != null && opposite.getOpposite() != ref) {
                    throw new IllegalStateException("Conflicting opposite for " + name);
                }
            }
            return () -> {
                ref.setOpposite(null);
                opposites.forEach(other -> other.setOpposite(ref));
            };
        });
    }
    private static SchemaType ownerType(Reference ref) {
        return (SchemaType) ref.eContainer().eContainer();
    }

    private List<Reference> incomingOpposites(Reference ref) {
        List<Reference> incoming = new ArrayList<>();
        for (var it = schema.eAllContents(); it.hasNext();) {
            if (it.next() instanceof Reference other && other.getOpposite() == ref) {
                incoming.add(other);
            }
        }
        return incoming;
    }

    void aggregate(String name, boolean add, String target, int lower, int upper) {
        var bounds = new Cardinality(lower, upper);
        aggregate(name, add, bounds, bounds.isOptional(),
                variations(type(schema.getEntities(), target)));
    }

    void aggregate(String name, boolean add, Cardinality bounds, boolean optional, VariationRef[] destinations) {
        var targets = Arrays.stream(destinations).map(d -> {
            var entity = type(schema.getEntities(), d.schemaTypeName());
            return unique(entity.getVariations().stream().filter(v -> v.getVariationId() == d.variationId())
                    .toList(), d.format());
        }).distinct().toList();
        aggregate(name, add, bounds, optional, targets);
    }

    private void aggregate(String name, boolean add, Cardinality bounds, boolean optional,
            List<StructuralVariation> targets) {
        checkBounds(bounds.lowerBound(), bounds.upperBound());
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("An aggregate requires a target");
        }
        edit(name, Aggregate.class, add ? FACTORY::createAggregate : null, (_, aggr) -> () -> {
            replace(aggr.getAggregates(), targets);
            aggr.setLowerBound(bounds.lowerBound());
            aggr.setUpperBound(bounds.upperBound());
            aggr.setOptional(optional);
        });
    }

    void removeKey(String name) {
        remove(name, Key.class);
    }

    void removeReference(String name) {
        remove(name, Reference.class);
    }

    void removeAggregate(String name) {
        remove(name, Aggregate.class);
    }

    private <T extends Feature> void remove(String name, Class<T> kind) {
        edit(name, kind, null, (_, feature) -> () -> EcoreUtil.delete(feature));
    }

    private static List<Attribute> attributes(StructuralVariation variation, String[] names) {
        var variationAttributes = variation.getFeatures().stream()
                .filter(Attribute.class::isInstance).map(Attribute.class::cast).toList();
        var attributes = Arrays.stream(names)
                .map(name -> NameLookup.require(variationAttributes, Attribute::getName, name, "attribute"))
                .toList();
        if (attributes.stream().distinct().count() != attributes.size()) {
            throw new IllegalArgumentException("Repeated attribute");
        }
        return attributes;
    }

    private static <T extends SchemaType> T type(List<T> types, String name) {
        return NameLookup.require(types, SchemaType::getName, name, "type");
    }

    private static List<StructuralVariation> variations(SchemaType type) {
        if (type.getVariations().isEmpty()) {
            throw new IllegalArgumentException("Target has no variations: " + type.getName());
        }
        return type.getVariations();
    }

    private static <T> T unique(List<T> matches, String name) {
        if (matches.size() != 1) {
            throw new IllegalArgumentException("Expected one match for " + name + ", found " + matches.size());
        }
        return matches.getFirst();
    }

    private static <T> void replace(List<T> current, List<T> updated) {
        current.clear();
        current.addAll(updated);
    }

    private static void checkBounds(int lower, int upper) {
        if (lower < 0 || (upper != -1 && upper < lower)) {
            throw new IllegalArgumentException("Invalid cardinality: " + lower + ".." + upper);
        }
    }
}

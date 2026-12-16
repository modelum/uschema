package es.um.uschema.api;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import es.um.uschema.USchema.SchemaType;

/** Inheritance changes are resolved and checked before any links are modified. */
final class EntityInheritance {
    private EntityInheritance() {}

    static <T extends SchemaType> void add(SchemaType child, List<T> candidates, String name, String kind) {
        var parent = resolve(candidates, name, kind);
        if (!child.getParents().contains(parent)) {
            checkCycle(child, Set.of(parent));
            child.getParents().add(parent);
        }
    }

    static <T extends SchemaType> void replace(SchemaType child, List<T> candidates, String[] names, String kind) {
        var parents = new LinkedHashSet<T>();
        for (String name : names) {
            parents.add(resolve(candidates, name, kind));
        }
        checkCycle(child, parents);
        child.getParents().clear();
        child.getParents().addAll(parents);
    }

    static <T extends SchemaType> void remove(SchemaType child, List<T> candidates, String name, String kind) {
        child.getParents().remove(resolve(candidates, name, kind));
    }

    private static <T extends SchemaType> T resolve(List<T> candidates, String name, String kind) {
        return NameLookup.require(candidates, SchemaType::getName, name, "parent " + kind);
    }

    private static void checkCycle(SchemaType child, Set<? extends SchemaType> parents) {
        var pending = new ArrayDeque<SchemaType>(parents);
        var visited = new HashSet<SchemaType>();
        while (!pending.isEmpty()) {
            var current = pending.removeFirst();
            if (current == child) {
                throw new IllegalArgumentException("Inheritance cycle involving " + child.getName());
            }
            if (visited.add(current)) {
                pending.addAll(current.getParents());
            }
        }
    }
}

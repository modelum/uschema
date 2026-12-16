import es.um.uschema.api.*;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.IntStream;

class ViewCost {
    private static volatile Object sink;

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("linked")) {
            for (int size : new int[]{20, 200}) linked(size);
            return;
        }
        for (int size : new int[]{20, 200}) {
            var editor = USchemaEditor.create("Shop");
            for (int i = 0; i < size; i++) {
                var entity = editor.addEntity("Item" + i).addAttribute("id", "Long");
                if (i % 2 == 0) entity.addAttribute("price", "Double");
            }
            var view = editor.snapshot();
            var model = view.unwrap();
            var expected = IntStream.range(0, size).filter(i -> i % 2 == 0)
                    .mapToObj(i -> "Item" + i).toList();
            var live = editor.entitiesWithAttribute("price").stream().map(e -> e.getName()).toList();
            var reused = view.entitiesWithAttribute("price").stream().map(EntityView::getName).toList();
            if (!live.equals(expected) || !reused.equals(expected)) {
                throw new AssertionError("Unexpected search results");
            }

            System.out.println("Entities: " + size);
            int iterations = 6000 / size;
            measure("Rebuild view", iterations, () -> USchemaLoader.from(model));
            measure("Snapshot", iterations, editor::snapshot);
            measure("Editor query", iterations, () -> editor.entitiesWithAttribute("price"));
            measure("Reused view query", iterations * 20, () -> view.entitiesWithAttribute("price"));
        }
    }

    private static void linked(int size) {
        var editor = USchemaEditor.create("Catalog");
        for (int i = 0; i < size; i++) {
            var entity = editor.addEntity("Item" + i);
            entity.addVariation(2).addAttribute("note", "String", true);
            if (i % 5 == 0) {
                entity.addAttribute("code", "Long").addKey("pk", "code");
            } else {
                entity.addParent("Item" + (i - 1));
            }
        }
        for (int i = 0; i < size; i++) {
            editor.entity("Item" + i).addReference("next", "Item" + ((i + 1) % size), 0, 1);
        }
        var errors = editor.validate();
        if (!errors.isEmpty()) throw new AssertionError(errors);
        var view = editor.snapshot();
        var expected = IntStream.range(0, size).mapToObj(i -> "Item" + i).toList();
        if (!editor.entitiesWithEffectiveAttribute("code").stream().map(e -> e.getName()).toList().equals(expected)
                || !view.entitiesWithEffectiveAttribute("code").stream().map(EntityView::getName).toList().equals(expected)
                || !editor.entitiesWithReference("next").stream().map(e -> e.getName()).toList().equals(expected)
                || !view.entitiesWithReference("next").stream().map(EntityView::getName).toList().equals(expected)) {
            throw new AssertionError("Unexpected linked search results");
        }

        System.out.println("Linked entities: " + size);
        int iterations = 2000 / size;
        var model = view.unwrap();
        measure("Rebuild view", iterations, () -> USchemaLoader.from(model));
        measure("Snapshot", iterations, editor::snapshot);
        measure("Editor effective", iterations, () -> editor.entitiesWithEffectiveAttribute("code"));
        measure("Reused effective", iterations * 4, () -> view.entitiesWithEffectiveAttribute("code"));
        measure("Editor reference", iterations, () -> editor.entitiesWithReference("next"));
        measure("Reused reference", iterations * 4, () -> view.entitiesWithReference("next"));
    }

    private static void measure(String label, int iterations, Supplier<?> action) {
        long[] samples = new long[7];
        for (int round = -12; round < samples.length; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < iterations; i++) sink = action.get();
            if (round >= 0) samples[round] = System.nanoTime() - start;
        }
        Arrays.sort(samples);
        System.out.printf(Locale.ROOT, "%s: %.2f us/op%n", label,
                samples[samples.length / 2] / (1000.0 * iterations));
    }
}

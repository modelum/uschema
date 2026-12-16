package es.um.uschema.api.examples;

import java.nio.file.Path;

import es.um.uschema.api.USchemaEditor;
import es.um.uschema.api.USchemaEditor.EntityEditor;
import es.um.uschema.api.USchemaLoader;

/** Find declarations, rename them together and check inheritance after reloading. */
public final class FeatureSearchExample {
    private FeatureSearchExample() {}

    public static void main(String[] args) {
        Path source = Path.of("examples/schemas/tienda.xmi");
        Path destination = Path.of(args.length == 0 ? "target/ejemplos/busqueda/tienda.xmi" : args[0]);
        ExamplePaths.checkCopy(source, destination);

        var editor = USchemaEditor.open(source);
        var local = editor.entitiesWithAttribute("nombre");
        var effective = editor.entitiesWithEffectiveAttribute("nombre");
        System.out.println("Declaran nombre: " + local.stream().map(EntityEditor::getName).toList());
        System.out.println("Incluyendo herencia: " + effective.stream().map(EntityEditor::getName).toList());

        // Rename only declarations. ClienteVIP inherits the change from Cliente.
        editor.batch(e -> local.forEach(entity -> entity.renameAttribute("nombre", "denominacion")));
        editor.save(destination);

        var copy = USchemaLoader.load(destination);
        var vip = copy.findEntity("ClienteVIP").orElseThrow();
        System.out.println("ClienteVIP hereda denominacion: "
                + (vip.findAttribute("denominacion").isEmpty()
                && vip.findEffectiveAttribute("denominacion").isPresent()));
        System.out.println(destination.toAbsolutePath());
    }
}

package es.um.uschema.api.examples;

import java.nio.file.Path;
import java.util.List;

import es.um.uschema.api.AttributeView;
import es.um.uschema.api.USchemaEditor;

/**
 * Quick-start runnable example of {@link USchemaEditor}:
 * open, edit, query live views, validate, and save.
 * Run from the {@code es.um.uschema.api} module directory.
 */
public final class SchemaEditorExample {
    private SchemaEditorExample() {}

    public static void main(String[] args) {
        Path destination = Path.of(args.length == 0 ? "target/ejemplos/editor/tienda-editada.xmi" : args[0]);
        editCopy(Path.of("examples/schemas/tienda.xmi"), destination);
    }

    static void editCopy(Path source, Path destination) {
        ExamplePaths.checkCopy(source, destination);
        var editor = USchemaEditor.open(source);
        var cliente = editor.findEntity("Cliente").orElseThrow();
        var vip = editor.findEntity("ClienteVIP").orElseThrow();

        editor.batch(e -> cliente
                .addAttribute("telefono", "String", true)
                .renameAttribute("nombre", "nombreCompleto")
                .removeAttribute("email"));

        // Live queries immediately reflect edits, including inherited features on subtypes
        System.out.println("Cliente.telefono: " + cliente.findAttribute("telefono").orElseThrow());
        System.out.println("ClienteVIP efectivos: " + vip.effectiveAttributes().stream()
                .map(AttributeView::name)
                .toList());

        List<String> issues = editor.validate();
        System.out.println("Validacion: " + (issues.isEmpty() ? "OK" : issues));

        editor.save(destination);
        System.out.println(destination.toAbsolutePath());
    }
}

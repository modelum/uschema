package es.um.uschema.api.examples;

import java.io.IOException;
import java.nio.file.Path;

import es.um.uschema.api.USchemaEditor;

/** Run from the module directory, optionally passing a destination for the edited copy. */
public final class AdvancedEditingExample {
    private AdvancedEditingExample() {}

    public static void main(String[] args) throws IOException {
        Path source = Path.of("examples/schemas/tienda.xmi");
        Path destination = Path.of(args.length == 0 ? "target/ejemplos/avanzado/tienda-avanzada.xmi" : args[0]);
        ExamplePaths.checkCopy(source, destination);
        var editor = USchemaEditor.open(source);
        var pedido = editor.findEntity("Pedido").orElseThrow();

        // Order IDs are now local to each store. Apply both rules to every order variation.
        pedido.addAttribute("tiendaId", "String")
                .setKey("pk_pedido", "tiendaId", "id")
                .setReference("productos", "Producto", 1, 50);

        // Only the first variation has a shipping address. Allow pickup instead of shipping.
        pedido.variation(1).setAggregate("direccionEnvio", "Direccion", 0, 1);
        pedido.variation(2).setCount(850);

        // Insert an intermediate parent while retaining the attributes inherited from Cliente.
        editor.addEntity("ClienteSocio").addParent("Cliente").addAttribute("socioDesde", "Date");
        var vip = editor.findEntity("ClienteVIP").orElseThrow();
        vip.setParents("ClienteSocio");

        editor.save(destination);
        System.out.println("ClienteVIP.socioDesde = " + vip.findEffectiveAttribute("socioDesde").orElseThrow());
        System.out.println(destination.toAbsolutePath());
    }
}

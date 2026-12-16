package es.um.uschema.api.examples;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class ExamplePaths {
    private ExamplePaths() {}

    // SchemaRepository requires unique schema names within a directory.
    static void checkCopy(Path source, Path destination) {
        try {
            if (equivalent(source, destination)) {
                throw new IllegalArgumentException("Elige un destino distinto del archivo original.");
            }
            Path parent = destination.toAbsolutePath().getParent();
            if (parent == null || equivalent(source.toAbsolutePath().getParent(), parent)) {
                throw new IllegalArgumentException("Guarda la copia en otro directorio para evitar esquemas duplicados.");
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("No se pudieron comprobar las rutas de la copia.", ex);
        }
    }

    private static boolean equivalent(Path first, Path second) throws IOException {
        return first.toAbsolutePath().normalize().equals(second.toAbsolutePath().normalize())
                || (Files.exists(first) && Files.exists(second) && Files.isSameFile(first, second));
    }
}

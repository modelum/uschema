package es.um.uschema.api.examples;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

class ConsoleExamplesTest {
    @Test
    void rejectsOriginalAndEquivalentPaths(@TempDir Path temp) throws IOException {
        Path source = temp.resolve("tienda.xmi");
        Files.copy(Path.of("examples/schemas/tienda.xmi"), source);
        byte[] before = Files.readAllBytes(source);
        assertThrows(IllegalArgumentException.class, () -> SchemaEditorExample.editCopy(source, source));
        assertThrows(IllegalArgumentException.class,
                () -> SchemaEditorExample.editCopy(source, temp.resolve("./tienda.xmi")));
        assertArrayEquals(before, Files.readAllBytes(source));
    }

    @Test
    void missingStoreIdentifiesSchemaAndDirectory(@TempDir Path temp) {
        var error = assertThrows(IllegalArgumentException.class,
                () -> QueryApiExamples.main(new String[] { temp.toString() }));
        assertTrue(error.getMessage().contains("Tienda"));
        assertTrue(error.getMessage().contains(temp.toAbsolutePath().toString()));
    }

    @Test
    @ResourceLock(Resources.SYSTEM_OUT)
    void queryExampleReportsStoreAndSocialGraph() {
        var buffer = new ByteArrayOutputStream();
        PrintStream original = System.out;
        try (var capture = new PrintStream(buffer, true, UTF_8)) {
            System.setOut(capture);
            QueryApiExamples.main(new String[0]);
        } finally {
            System.setOut(original);
        }
        String report = buffer.toString(UTF_8);
        assertTrue(report.contains("pk_pedido: [id]"));
        assertTrue(report.contains("[Cliente, ClienteVIP]"));
        assertTrue(report.contains("SIGUE: atributos="));
    }
}

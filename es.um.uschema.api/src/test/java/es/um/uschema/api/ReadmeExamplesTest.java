package es.um.uschema.api;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReadmeExamplesTest {
    private static final Pattern JAVA = Pattern.compile("(?ms)^```java\\R(.*?)^```\\s*$");

    private static void assertSchemas(Path target, String directory, String... names) {
        var repository = SchemaRepository.fromDirectory(target.resolve(directory));
        assertEquals(java.util.List.of(names), repository.getSchemaNames(), directory);
    }

    @Test
    void runReadmeExamples(@TempDir Path temp) throws Exception {
        Path schemas = Files.createDirectories(temp.resolve("examples/schemas"));
        for (String file : new String[] {"tienda.xmi", "red_social.xmi"}) {
            Files.copy(Path.of("examples/schemas", file), schemas.resolve(file));
        }
        Path target = Files.createDirectory(temp.resolve("target"));
        StringBuilder source = new StringBuilder("""
                import java.nio.file.Path;
                import es.um.uschema.api.*;
                import es.um.uschema.api.examples.*;
                class ReadmeExamples {
                    public static void main(String[] args) throws Exception {
                        System.out.println("Español: áéíóú ñ");
                """);

        // Consecutive snippets in the same section can share local variables.
        int count = 0;
        for (String section : Files.readString(Path.of("README.md")).split("(?m)^## ")) {
            var snippets = JAVA.matcher(section);
            source.append("{\n");
            while (snippets.find()) {
                source.append(snippets.group(1)).append('\n');
                count++;
            }
            source.append("}\n");
        }
        assertTrue(count >= 10, "Expected all Java examples in README.md");
        source.append("""
                    for (int i = 0; i < 2; i++) {
                        SchemaEditorExample.main(new String[0]);
                        AdvancedEditingExample.main(new String[0]);
                        ModelEditingExamples.main(new String[]{"examples/schemas", "target/ejemplos/modelos"});
                        PeliculasExamples.main(new String[]{"target/ejemplos/peliculas/peliculas.xmi"});
                        MusicaExamples.main(new String[]{"target/ejemplos/musica"});
                    }
                """);
        Files.writeString(temp.resolve("ReadmeExamples.java"), source.append("}}"));

        // The JDK source launcher compiles and executes with paths relative to the copy.
        Path log = temp.resolve("java.log");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process process = new ProcessBuilder(java, "-ea", "-Dstdout.encoding=UTF-8",
                "-Dstderr.encoding=UTF-8", "--class-path",
                System.getProperty("java.class.path"), "ReadmeExamples.java")
                .directory(temp.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
            fail("README examples timed out");
        }
        String output = Files.readString(log, StandardCharsets.UTF_8);
        assertEquals(0, process.exitValue(), output);
        assertTrue(output.contains("Español: áéíóú ñ"), output);

        assertSchemas(target, "tutorial", "Tienda");
        assertSchemas(target, "tutorial/atributos", "Tienda");
        assertSchemas(target, "tutorial/creacion", "Tienda");
        assertSchemas(target, "tutorial/modelos", "Biblioteca", "Tienda");
        assertSchemas(target, "tutorial/relaciones", "Comercio", "RedSocial");
        assertSchemas(target, "ejemplos/editor", "Tienda");
        assertSchemas(target, "ejemplos/avanzado", "Tienda");
        assertSchemas(target, "ejemplos/modelos", "Biblioteca", "Tienda");
        assertSchemas(target, "ejemplos/peliculas", "Peliculas");
        assertSchemas(target, "ejemplos/musica", "Musica");
        assertSchemas(target, "ejemplos/musica/evolucion", "Musica");

        var edited = USchemaLoader.load(target.resolve("tutorial/atributos/tienda-editada.xmi"));
        assertTrue(edited.findEntity("Cliente").orElseThrow().findAttribute("telefono").isPresent());
        var pedido = edited.findEntity("Pedido").orElseThrow();
        assertTrue(pedido.findVariation(2).orElseThrow().getAttributes().stream()
                .anyMatch(a -> a.name().equals("observaciones")));
        assertTrue(USchemaLoader.load(target.resolve("tutorial/modelos/tienda_modificada.xmi")).findEntity("Cupon").isPresent());
        assertTrue(USchemaLoader.load(target.resolve("tutorial/relaciones/red-social-editada.xmi"))
                .findRelationshipType("Follows").isPresent());
    }
}

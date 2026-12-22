package sciens.cyrodracs.graphql;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * Writes the GraphQL schema (exactly as the backend serves it) to a file, for
 * the generated API reference in cyrodracs_docs. Runs only when the system
 * property {@code schema.snapshot} names the target file:
 * {@code ../cyrodracs_docs/build.sh schema} does that. No Spring context and
 * no application needed: the schema is the framework's own. The check that
 * it names no class of the application's model package (S3b) runs in an
 * application: the demo repo cyrodracs_demo ({@code SchemaFrameworkOnlyTest};
 * separation phases S4c1, E4; moved from photracs in playground phase D6a).
 */
class SchemaSnapshotTest {

    @Test
    void writeSchemaSnapshot() throws Exception {
        String target = System.getProperty("schema.snapshot");
        assumeTrue(target != null && !target.isBlank(), "schema.snapshot not set");
        GraphQLSchemaConfig config = new GraphQLSchemaConfig();
        String sdl = config.graphqlSchemaSDL(config.javaSchemaGenerator());
        assertTrue(sdl.contains("type Query"), "SDL has no Query type");
        Path out = Path.of(target);
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, sdl.strip() + "\n", StandardCharsets.UTF_8);
    }
}

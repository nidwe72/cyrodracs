package sciens.cyrodracs;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Boundary between framework and application (separation phase S2a2, main
 * code strict since S3b). Since S4c1 the application is its own Maven
 * project on the installed framework jar (since E4 the photracs repo), so the compiler
 * already keeps framework code from using application classes; this plain
 * file scan (no Spring) also catches names in comments and strings. A file
 * "names" a package when its text contains the name anywhere.
 *
 * <ul>
 *   <li>The framework's sources hold no application folder: the
 *       application's code lies in the photracs repo ({@code src/}).</li>
 *   <li>Main code: no file may name the application's model package, the
 *       application's namespace {@value #APP_ROOT} or the model package
 *       before S4b2.</li>
 *   <li>Test code: no file may name the application's model package or the
 *       old one (the framework's Spring tests, which run on the
 *       application's data, live in the photracs repo ({@code src/test/}) until the
 *       playground topic; decision FT).</li>
 * </ul>
 */
class FrameworkBoundaryTest {

    /** The application's namespace: its boot class and its model package lie below it. */
    private static final String APP_ROOT = "photracs";

    /**
     * The application's model package (setting {@code cyrodracs.app.model-package}),
     * spelled in two parts so this file does not name it itself.
     */
    private static final String APP_PACKAGE = APP_ROOT + ".model";

    /** The model package before S4b2, spelled in two parts like {@link #APP_PACKAGE}. */
    private static final String OLD_APP_PACKAGE = "sciens.cyrodracs" + ".camera";

    @Test
    void theFrameworkSourcesHoldNoApplicationFolder() {
        for (String root : List.of("src/main/java", "src/test/java")) {
            assertFalse(Files.exists(Path.of(root, APP_ROOT)), "Application code belongs in the photracs repo ("
                    + root + "), not in the framework's " + root);
        }
    }

    @Test
    void frameworkMainCodeNeverNamesTheApp() throws IOException {
        for (String name : List.of(APP_PACKAGE, APP_ROOT, OLD_APP_PACKAGE)) {
            Set<String> naming = filesNaming(Path.of("src/main/java"), name);
            assertTrue(naming.isEmpty(), "Framework main code must not name " + name
                    + " (use EntityTypeRegistry or the setting cyrodracs.app.model-package,"
                    + " or move the code into the app): " + naming);
        }
    }

    @Test
    void frameworkTestCodeNeverNamesTheAppPackage() throws IOException {
        for (String name : List.of(APP_PACKAGE, OLD_APP_PACKAGE)) {
            Set<String> naming = filesNaming(Path.of("src/test/java"), name);
            assertTrue(naming.isEmpty(), "Framework unit tests must not name " + name
                    + " (a test that needs application classes or data belongs in the photracs repo, src/test): "
                    + naming);
        }
    }

    /** Java files below {@code root} whose text contains {@code name}. */
    private static Set<String> filesNaming(Path root, String name) throws IOException {
        assertTrue(Files.isDirectory(root), "Source folder missing: " + root.toAbsolutePath());
        Set<String> result = new TreeSet<>();
        try (Stream<Path> files = Files.walk(root)) {
            List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();
            assertTrue(!javaFiles.isEmpty(), "No Java files below " + root.toAbsolutePath());
            for (Path file : javaFiles) {
                if (Files.readString(file).contains(name)) {
                    result.add(root.relativize(file).toString().replace('\\', '/'));
                }
            }
        }
        return result;
    }
}

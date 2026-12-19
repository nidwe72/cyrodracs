package sciens.cyrodracs;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Boundary ratchet between framework and application (separation phase
 * S2a2, main code strict since S3b): framework code must not get new
 * references to the application's model package. A plain file scan, no Spring: a file "names" the package
 * when its text contains the package name anywhere (imports, fully
 * qualified names, comments, strings).
 *
 * <ul>
 *   <li>Main code outside the app package: no file may name it (strict
 *       since S3b; the allow-list of S2a2 emptied in S2c and S3a and is
 *       gone).</li>
 *   <li>Test code outside the app package: at most {@link #TEST_FILE_LIMIT}
 *       files may name it (counted when S2a2 started; lower the limit when
 *       files stop naming the package, never raise it).</li>
 * </ul>
 */
class FrameworkBoundaryTest {

    /**
     * The application's model package (setting {@code cyrodracs.app.model-package}),
     * spelled in two parts so this file does not name it itself.
     */
    private static final String APP_PACKAGE = "sciens.cyrodracs" + ".camera";

    /**
     * Framework test files naming the app package, counted at the start of
     * S2a2 (2026-12-18): 15 in appconfig/ (with service/ and value/),
     * StoredExpressionsCompileTest, 3 from the lens track.
     */
    private static final int TEST_FILE_LIMIT = 19;

    @Test
    void frameworkMainCodeNeverNamesTheAppPackage() throws IOException {
        Set<String> naming = filesNamingAppPackage(Path.of("src/main/java"));
        assertTrue(naming.isEmpty(), "Framework main code must not name " + APP_PACKAGE
                + " (use EntityTypeRegistry or the setting cyrodracs.app.model-package,"
                + " or move the code into the app): " + naming);
    }

    @Test
    void frameworkTestFilesNamingTheAppPackageDoNotGrow() throws IOException {
        Set<String> naming = filesNamingAppPackage(Path.of("src/test/java"));
        assertTrue(naming.size() <= TEST_FILE_LIMIT, naming.size() + " framework test files name "
                + APP_PACKAGE + ", the limit is " + TEST_FILE_LIMIT
                + ": put a new app test under the app package instead: " + naming);
    }

    /** Files below {@code root} but outside the app package whose text names the app package. */
    private static Set<String> filesNamingAppPackage(Path root) throws IOException {
        assertTrue(Files.isDirectory(root), "Source folder missing: " + root.toAbsolutePath());
        Path appDir = root.resolve(APP_PACKAGE.replace('.', '/'));
        Set<String> result = new TreeSet<>();
        try (Stream<Path> files = Files.walk(root)) {
            List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.startsWith(appDir))
                    .toList();
            assertTrue(!javaFiles.isEmpty(), "No Java files below " + root.toAbsolutePath());
            for (Path file : javaFiles) {
                if (Files.readString(file).contains(APP_PACKAGE)) {
                    result.add(root.relativize(file).toString().replace('\\', '/'));
                }
            }
        }
        return result;
    }
}

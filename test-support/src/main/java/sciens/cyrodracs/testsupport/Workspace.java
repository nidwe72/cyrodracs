package sciens.cyrodracs.testsupport;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The workspace folder that holds the repos side by side (the framework
 * repos {@code cyrodracs}, {@code cyrodracs_frontend}, {@code cyrodracs_docs},
 * the applications' repos) and {@code cyrodracs_db}; tests address the other
 * repos from here by their fixed folder names (separation phases S4c0, E2;
 * guide {@code dev/howtos.md}, "Find the workspace from a script or test").
 * Part of the artifact {@code cyrodracs-test-support} since playground phase
 * D2b (model v5 4.5).
 *
 * <p>Rule: the environment variable {@code CYRODRACS_WORKSPACE}, if set;
 * else the first folder at or above the working directory that holds
 * {@code cyrodracs_db/}. So a test finds the workspace however deep its
 * project lies (a repo root, a module of a reactor, or a sub-folder).
 */
public final class Workspace {

    public static final String ENV = "CYRODRACS_WORKSPACE";

    private Workspace() {
    }

    /** The workspace of this test run; fails with a clear message when there is none. */
    public static Path root() {
        return root(System.getenv(ENV), Path.of("").toAbsolutePath());
    }

    /** A path inside the workspace, e.g. {@code resolve("cyrodracs_db")}. */
    public static Path resolve(String relative) {
        return root().resolve(relative);
    }

    static Path root(String env, Path start) {
        if (env != null && !env.isBlank()) {
            return Path.of(env).toAbsolutePath().normalize();
        }
        for (Path d = start; d != null; d = d.getParent()) {
            if (Files.isDirectory(d.resolve("cyrodracs_db"))) {
                return d;
            }
        }
        throw new IllegalStateException("Workspace not found: no cyrodracs_db/ at or above " + start
                + " (set " + ENV + ")");
    }
}

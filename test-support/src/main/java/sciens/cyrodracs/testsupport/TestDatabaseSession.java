package sciens.cyrodracs.testsupport;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Gives every test run of an application a fresh test database (testing.md
 * T6), generic since playground phase D2b (model v5 4.5): no app default,
 * the application names its inputs by system properties (its surefire
 * configuration):
 *
 * <ul>
 *   <li>{@code test.db.source}: a database file to copy (photracs: its
 *       UI-test snapshot), <b>or</b></li>
 *   <li>{@code test.db.build}: a command that builds the database; the
 *       token {@code {db}} stands for the target file (the demo:
 *       {@code db/demo-db.sh build {db}}). Split at blanks, run in the
 *       working directory of the test JVM; a relative program path is
 *       resolved against it;</li>
 *   <li>{@code test.config.sql} (optional): a script applied to the new
 *       database afterwards; a line {@code SELECT 'test-config rows', <want>, <got>}
 *       in it is checked (want = got).</li>
 * </ul>
 *
 * <p>Runs once per JUnit launcher session, before any Spring context starts:
 * makes the database in a temporary folder and points the tests at it
 * through the system properties {@code app.default-db.url} and
 * {@code app.bootstrap.path} (a file that does not exist yet, so the backend
 * creates the bootstrap database for the copy). The source is never written.
 * The temporary folder is deleted when the JVM exits (separation phase S0b).
 *
 * <p>An application registers this listener in its own
 * {@code src/test/resources/META-INF/services/org.junit.platform.launcher.LauncherSessionListener};
 * the artifact registers nothing.
 */
public class TestDatabaseSession implements LauncherSessionListener {

    public static final String SOURCE_PROPERTY = "test.db.source";
    public static final String BUILD_PROPERTY = "test.db.build";
    public static final String CONFIG_SQL_PROPERTY = "test.config.sql";
    public static final String DB_URL_PROPERTY = "app.default-db.url";
    public static final String BOOTSTRAP_PROPERTY = "app.bootstrap.path";
    /** Stands for the target database file in the {@code test.db.build} command. */
    public static final String DB_TOKEN = "{db}";
    static final String DB_FILE = "appConfig.db";
    static final long BUILD_TIMEOUT_MINUTES = 10;
    private static final String CHECK_LABEL = "test-config rows";

    private static boolean prepared;

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        prepare();
    }

    /** Makes the test database once per JVM and sets the two backend properties. */
    public static synchronized void prepare() {
        if (prepared) return;
        try {
            Path dir = Files.createTempDirectory("cyrodracs-test-db");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteRecursively(dir)));
            Path db = createDatabase(dir, System.getProperty(SOURCE_PROPERTY),
                    System.getProperty(BUILD_PROPERTY), System.getProperty(CONFIG_SQL_PROPERTY));
            System.setProperty(DB_URL_PROPERTY, "jdbc:sqlite:" + db);
            System.setProperty(BOOTSTRAP_PROPERTY, dir.resolve("bootstrap.db").toString());
            prepared = true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Makes {@code dir/appConfig.db} from exactly one of {@code source} (copy)
     * and {@code build} (command), then applies {@code configSql} if given.
     */
    static Path createDatabase(Path dir, String source, String build, String configSql) throws IOException {
        boolean hasSource = source != null && !source.isBlank();
        boolean hasBuild = build != null && !build.isBlank();
        if (hasSource == hasBuild) {
            throw new IllegalStateException(hasSource
                    ? "set only one of " + SOURCE_PROPERTY + " and " + BUILD_PROPERTY
                    : "no test database: set " + SOURCE_PROPERTY + " (a database file to copy) or "
                    + BUILD_PROPERTY + " (a command that builds it, " + DB_TOKEN + " = the target file)");
        }
        Path sql = null;
        if (configSql != null && !configSql.isBlank()) {
            sql = Path.of(configSql).toAbsolutePath();
            if (!Files.isRegularFile(sql)) {
                throw new IllegalStateException("test configuration not found: " + sql);
            }
        }
        Path db = dir.resolve(DB_FILE);
        if (hasSource) {
            Path from = Path.of(source).toAbsolutePath();
            if (!Files.isRegularFile(from)) {
                throw new IllegalStateException("test database not found: " + from);
            }
            Files.copy(from, db, StandardCopyOption.REPLACE_EXISTING);
        } else {
            runBuild(build, db, dir);
        }
        if (sql != null) {
            applySql(db, Files.readString(sql));
        }
        return db;
    }

    /** Runs the build command with {@code {db}} replaced; fails with its output when it fails. */
    static void runBuild(String command, Path db, Path dir) throws IOException {
        List<String> args = new ArrayList<>(Arrays.asList(command.strip().split("\\s+")));
        args.replaceAll(a -> a.replace(DB_TOKEN, db.toString()));
        String program = args.get(0);
        if (program.contains("/") && !Path.of(program).isAbsolute()) {
            args.set(0, Path.of(program).toAbsolutePath().toString());
        }
        Path log = dir.resolve("build.log");
        Process p = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            if (!p.waitFor(BUILD_TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
                p.destroyForcibly();
                throw new IllegalStateException(BUILD_PROPERTY + " timed out after " + BUILD_TIMEOUT_MINUTES
                        + " min: " + command);
            }
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IllegalStateException(BUILD_PROPERTY + " interrupted: " + command, e);
        }
        String output = Files.readString(log).strip();
        if (p.exitValue() != 0) {
            throw new IllegalStateException(BUILD_PROPERTY + " failed (exit " + p.exitValue() + "): " + command
                    + (output.isEmpty() ? "" : "\n" + output));
        }
        if (!Files.isRegularFile(db) || Files.size(db) == 0) {
            throw new IllegalStateException(BUILD_PROPERTY + " made no database at " + db + ": " + command
                    + (output.isEmpty() ? "" : "\n" + output));
        }
    }

    /** Deletes the temporary folder and everything in it; best effort at JVM exit. */
    static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // still open or already gone: nothing more to do at shutdown
                }
            });
        } catch (IOException ignored) {
            // folder vanished meanwhile
        }
    }

    /** Applies the script statement by statement and checks its row-count line. */
    static void applySql(Path db, String script) {
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement st = conn.createStatement()) {
            for (String sql : statements(script)) {
                if (sql.regionMatches(true, 0, "SELECT", 0, 6)) {
                    try (ResultSet rs = st.executeQuery(sql)) {
                        if (rs.next() && CHECK_LABEL.equals(rs.getString(1))) {
                            int want = rs.getInt(2);
                            int got = rs.getInt(3);
                            if (want != got) {
                                throw new IllegalStateException("test-config.sql: expected " + want
                                        + " rows, inserted " + got + " (unknown type code?)");
                            }
                        }
                    }
                } else {
                    st.execute(sql);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("test-config.sql failed: " + e.getMessage(), e);
        }
    }

    /** Splits on ';' at line end; drops '--' comment lines. Enough for a test-config.sql. */
    static List<String> statements(String script) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : script.split("\n")) {
            if (line.strip().startsWith("--")) continue;
            current.append(line).append('\n');
            if (line.strip().endsWith(";")) {
                String sql = current.toString().strip();
                result.add(sql.substring(0, sql.length() - 1));
                current.setLength(0);
            }
        }
        if (!current.toString().isBlank()) result.add(current.toString().strip());
        return result;
    }
}

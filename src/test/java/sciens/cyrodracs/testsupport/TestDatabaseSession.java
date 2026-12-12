package sciens.cyrodracs.testsupport;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.io.IOException;
import java.io.InputStream;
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
import java.util.List;
import java.util.Properties;

/**
 * Gives every test run a fresh copy of the test database (testing.md T6).
 *
 * <p>Runs once per JUnit launcher session, before any Spring context
 * starts: copies the database named by {@code app.default-db.url} in
 * {@code src/test/resources/application.properties} into a temporary
 * folder, applies the shared test configuration
 * ({@code photracs_tests_ui/snapshot/test-config.sql}, the same file the
 * UI tests use) and points the tests at the copy through system
 * properties. The committed test database is never written. The
 * bootstrap database path points to a file that does not exist yet, so
 * the backend creates it for the copy.
 *
 * <p>System properties {@code test.db.source} and {@code test.config.sql}
 * override the two input files.
 */
public class TestDatabaseSession implements LauncherSessionListener {

    static final String DB_URL_PROPERTY = "app.default-db.url";
    static final String BOOTSTRAP_PROPERTY = "app.bootstrap.path";
    private static final String CHECK_LABEL = "test-config rows";

    private static boolean prepared;

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        prepare();
    }

    static synchronized void prepare() {
        if (prepared) return;
        try {
            Path source = Path.of(System.getProperty("test.db.source", sourceFromApplicationProperties()));
            Path sql = Path.of(System.getProperty("test.config.sql",
                    Path.of(System.getProperty("user.dir"))
                            .resolve("../photracs_tests_ui/snapshot/test-config.sql").normalize().toString()));
            if (!Files.isRegularFile(source)) {
                throw new IllegalStateException("test database not found: " + source);
            }
            if (!Files.isRegularFile(sql)) {
                throw new IllegalStateException("test configuration not found: " + sql);
            }
            Path dir = Files.createTempDirectory("cyrodracs-test-db");
            Path copy = dir.resolve("appConfig.db");
            Files.copy(source, copy, StandardCopyOption.REPLACE_EXISTING);
            applySql(copy, Files.readString(sql));
            System.setProperty(DB_URL_PROPERTY, "jdbc:sqlite:" + copy);
            System.setProperty(BOOTSTRAP_PROPERTY, dir.resolve("bootstrap.db").toString());
            prepared = true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sourceFromApplicationProperties() throws IOException {
        Properties props = new Properties();
        try (InputStream in = TestDatabaseSession.class.getResourceAsStream("/application.properties")) {
            if (in == null) throw new IllegalStateException("no test application.properties");
            props.load(in);
        }
        String url = props.getProperty(DB_URL_PROPERTY);
        if (url == null || !url.startsWith("jdbc:sqlite:")) {
            throw new IllegalStateException(DB_URL_PROPERTY + " must be a jdbc:sqlite: URL, is " + url);
        }
        return url.substring("jdbc:sqlite:".length());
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

    /** Splits on ';' at line end; drops '--' comment lines. Enough for test-config.sql. */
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

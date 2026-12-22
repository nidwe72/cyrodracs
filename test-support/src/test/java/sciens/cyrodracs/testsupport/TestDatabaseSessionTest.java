package sciens.cyrodracs.testsupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The generic part of the test database session (playground model v5 4.5):
 * copy or build, the optional test configuration with its row-count check,
 * the clear errors. Each application tests its own inputs (photracs: its
 * snapshot, the demo: its dump build).
 */
class TestDatabaseSessionTest {

    private static Path sourceDb(Path dir) throws Exception {
        Path db = dir.resolve("source.db");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE a (id INTEGER PRIMARY KEY, name TEXT)");
            st.execute("INSERT INTO a VALUES (1, 'seed')");
        }
        return db;
    }

    private static int rows(Path db) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             ResultSet rs = c.createStatement().executeQuery("SELECT count(*) FROM a")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static Path configSql(Path dir, int want) throws Exception {
        return Files.writeString(dir.resolve("test-config.sql"), """
                -- test rows
                INSERT INTO a VALUES
                (100000, 'test');
                SELECT 'test-config rows', %d, changes();
                """.formatted(want));
    }

    @Test
    void copiesTheSourceAndAppliesTheConfiguration(@TempDir Path tmp) throws Exception {
        Path source = sourceDb(tmp);
        Path dir = Files.createDirectories(tmp.resolve("run"));
        Path db = TestDatabaseSession.createDatabase(dir, source.toString(), null,
                configSql(tmp, 1).toString());
        assertEquals(dir.resolve("appConfig.db"), db);
        assertEquals(2, rows(db), "seed row + test row");
        assertEquals(1, rows(source), "the source is never written");
    }

    @Test
    void buildsTheDatabaseWithTheCommand(@TempDir Path tmp) throws Exception {
        Path source = sourceDb(tmp);
        Path script = Files.writeString(tmp.resolve("build-db.sh"),
                "#!/bin/sh\n[ \"$1\" = build ] || exit 2\necho building \"$2\"\ncp '" + source + "' \"$2\"\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        Path dir = Files.createDirectories(tmp.resolve("run"));
        Path db = TestDatabaseSession.createDatabase(dir, " ", script + " build {db}", null);
        assertEquals(1, rows(db), "built, no configuration applied");
        assertTrue(Files.readString(dir.resolve("build.log")).contains("building " + db));
    }

    @Test
    void aFailingBuildShowsItsOutput(@TempDir Path tmp) throws Exception {
        Path script = Files.writeString(tmp.resolve("fail.sh"), "#!/bin/sh\necho dump broken >&2\nexit 3\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(tmp, null, script + " build {db}", null));
        assertTrue(e.getMessage().contains("exit 3") && e.getMessage().contains("dump broken"), e.getMessage());
    }

    @Test
    void aBuildWithoutADatabaseFails(@TempDir Path tmp) throws Exception {
        Path script = Files.writeString(tmp.resolve("noop.sh"), "#!/bin/sh\nexit 0\n");
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(tmp, null, script + " {db}", null));
        assertTrue(e.getMessage().contains("made no database"), e.getMessage());
    }

    @Test
    void exactlyOneInputIsNeeded(@TempDir Path tmp) throws Exception {
        IllegalStateException none = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(tmp, null, "", null));
        assertTrue(none.getMessage().contains("test.db.source") && none.getMessage().contains("test.db.build"),
                none.getMessage());
        IllegalStateException both = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(tmp, "x.db", "build {db}", null));
        assertTrue(both.getMessage().contains("only one"), both.getMessage());
    }

    @Test
    void missingFilesAreClearErrors(@TempDir Path tmp) throws Exception {
        Path source = sourceDb(tmp);
        IllegalStateException db = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(tmp, tmp.resolve("none.db").toString(), null, null));
        assertTrue(db.getMessage().startsWith("test database not found"), db.getMessage());
        IllegalStateException sql = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(tmp, source.toString(), null,
                        tmp.resolve("none.sql").toString()));
        assertTrue(sql.getMessage().startsWith("test configuration not found"), sql.getMessage());
    }

    @Test
    void theRowCountCheckCatchesMissingRows(@TempDir Path tmp) throws Exception {
        Path source = sourceDb(tmp);
        Path dir = Files.createDirectories(tmp.resolve("run"));
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> TestDatabaseSession.createDatabase(dir, source.toString(), null,
                        configSql(tmp, 2).toString()));
        assertTrue(e.getMessage().contains("expected 2 rows, inserted 1"), e.getMessage());
    }

    @Test
    void splitsTheScriptIntoStatements() {
        var statements = TestDatabaseSession.statements("""
                -- comment
                DELETE FROM a WHERE id >= 1;
                INSERT INTO a VALUES
                (1, 'x');
                SELECT 'test-config rows', 1, 1;
                """);
        assertEquals(3, statements.size());
        assertEquals("INSERT INTO a VALUES\n(1, 'x')", statements.get(1));
    }
}

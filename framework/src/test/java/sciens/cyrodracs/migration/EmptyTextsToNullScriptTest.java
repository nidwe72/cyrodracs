package sciens.cyrodracs.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The script V0070 (renderables.md RN3.3, phase 1a-5) on a small temporary
 * database: empty texts of the entity data become NULL, texts of blanks, the
 * configuration and non-texts stay; a NOT NULL column with an empty text
 * stops the script without writing; a dry run writes nothing.
 */
class EmptyTextsToNullScriptTest {

    private static final Path SCRIPT = Path.of("src/main/resources/db/migrations/V0070__empty_texts_to_null.py");

    @TempDir
    Path dir;

    private String url;

    private void create(String... extra) throws SQLException {
        url = "jdbc:sqlite:" + dir.resolve("t.db");
        try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE db_migration (version TEXT, name TEXT, sha256 TEXT, applied_at TEXT)");
            s.execute("INSERT INTO db_migration VALUES ('V0069', 'renderer_types_and_position', 'x', 'now')");
            s.execute("CREATE TABLE app_config_object (id INTEGER PRIMARY KEY, code varchar(255) NOT NULL,"
                    + " enum_value varchar(255))");
            s.execute("INSERT INTO app_config_object VALUES (1, ', ', ''), (2, 'x', NULL)");
            s.execute("CREATE TABLE contact (id INTEGER PRIMARY KEY, name varchar(255), note TEXT,"
                    + " score INTEGER, data BLOB)");
            s.execute("INSERT INTO contact VALUES (1, '', '   ', NULL, X''), (2, 'Ann', '', 0, NULL),"
                    + " (3, 'Bob', NULL, NULL, NULL)");
            for (String sql : extra) s.execute(sql);
        }
    }

    private Result run(String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("python3", SCRIPT.toString(), dir.resolve("t.db").toString()));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(1, TimeUnit.MINUTES));
        return new Result(p.exitValue(), out);
    }

    private record Result(int exit, String out) {}

    private String values(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement();
             ResultSet r = s.executeQuery(sql)) {
            List<String> rows = new ArrayList<>();
            while (r.next()) {
                List<String> cols = new ArrayList<>();
                for (int i = 1; i <= r.getMetaData().getColumnCount(); i++) {
                    Object v = r.getObject(i);
                    cols.add(v == null ? "NULL" : v instanceof byte[] b ? "blob" + b.length : "'" + v + "'");
                }
                rows.add(String.join(" ", cols));
            }
            return String.join(" | ", rows);
        }
    }

    @Test
    void emptyTextsOfTheEntityDataBecomeNull() throws Exception {
        create();
        Result r = run();
        assertEquals(0, r.exit(), r.out());
        assertTrue(r.out().contains("contact.name: 1 empty texts -> NULL (row ids 1)"), r.out());
        assertTrue(r.out().contains("contact.note: 1 empty texts -> NULL (row ids 2)"), r.out());
        assertEquals("NULL '   ' NULL blob0 | 'Ann' NULL '0' NULL | 'Bob' NULL NULL NULL",
                values("SELECT name, note, score, data FROM contact ORDER BY id"));
        // configuration is not entity data (RN3.3): untouched
        assertEquals("', ' '' | 'x' NULL", values("SELECT code, enum_value FROM app_config_object ORDER BY id"));
        assertEquals("'V0069' | 'V0070'", values("SELECT version FROM db_migration ORDER BY version"));
    }

    @Test
    void aDryRunWritesNothing() throws Exception {
        create();
        Result r = run("--dry-run");
        assertEquals(0, r.exit(), r.out());
        assertTrue(r.out().contains("DRY RUN"), r.out());
        assertEquals("'' | 'Ann' | 'Bob'", values("SELECT name FROM contact ORDER BY id"));
        assertEquals("'V0069'", values("SELECT version FROM db_migration"));
    }

    @Test
    void anEmptyTextInANotNullColumnStopsTheScript() throws Exception {
        create("CREATE TABLE app_user (id INTEGER PRIMARY KEY, username varchar(255) NOT NULL)",
                "INSERT INTO app_user VALUES (1, '')");
        Result r = run();
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("app_user.username (1)"), r.out());
        assertEquals("'' | 'Ann' | 'Bob'", values("SELECT name FROM contact ORDER BY id"));
        assertEquals("'V0069'", values("SELECT version FROM db_migration"));
    }

    @Test
    void itNeedsItsPredecessorAndRunsOnce() throws Exception {
        create("DELETE FROM db_migration");
        Result r = run();
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("needs 0069"), r.out());
        try (Connection c = DriverManager.getConnection(url); Statement s = c.createStatement()) {
            s.execute("INSERT INTO db_migration VALUES ('V0069', 'r', 'x', 'now')");
        }
        assertEquals(0, run().exit());
        Result again = run();
        assertEquals(2, again.exit(), again.out());
        assertTrue(again.out().contains("already in the ledger"), again.out());
    }
}

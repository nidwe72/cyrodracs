package sciens.cyrodracs.migration;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.testsupport.TestDatabaseSession;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The test database (a copy of the UI-test snapshot) has every migration
 * script applied, unchanged (framework phase A0b). Fails when a script was
 * added but not applied to the snapshot, or edited after it was applied.
 */
class MigrationsAppliedTest {

    @Test
    void theSnapshotLedgerMatchesTheScripts() throws Exception {
        TestDatabaseSession.prepare();
        try (Connection c = DriverManager.getConnection(System.getProperty("app.default-db.url"))) {
            List<String> problems = MigrationLedger.problems(c);
            assertEquals(List.of(), problems, "apply the scripts to the snapshot: tools/apply-migrations.sh");
        }
    }

    @Test
    void scriptsAreFoundWithTheirChecksum() {
        var scripts = MigrationLedger.scripts();
        assertFalse(scripts.isEmpty());
        assertTrue(scripts.containsKey("V0000"));
        assertEquals(64, scripts.get("V0000").sha256().length());
    }

    @Test
    void onlyWellFormedNamesCount() {
        assertTrue(MigrationLedger.FILE.matcher("V0012__add_lens_tables.sql").matches());
        assertTrue(MigrationLedger.FILE.matcher("V0013__lenses_data.py").matches());
        assertFalse(MigrationLedger.FILE.matcher("V12__x.sql").matches());
        assertFalse(MigrationLedger.FILE.matcher("V0012_x.sql").matches());
    }
}

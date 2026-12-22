package sciens.cyrodracs.testsupport;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The workspace locator (separation phase S4c0; in test-support since playground D2b). */
class WorkspaceTest {

    @Test
    void walksUpToTheFolderHoldingCyrodracsDb(@TempDir Path tmp) throws Exception {
        Files.createDirectories(tmp.resolve("cyrodracs_db"));
        Path deep = Files.createDirectories(tmp.resolve("app/sub"));
        assertEquals(tmp, Workspace.root(null, deep));
        assertEquals(tmp, Workspace.root(" ", tmp));
    }

    @Test
    void environmentVariableWins(@TempDir Path tmp) {
        assertEquals(tmp.resolve("ws"), Workspace.root(tmp.resolve("ws").toString(), Path.of("/")));
    }

    @Test
    void noWorkspaceIsAClearError(@TempDir Path tmp) {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> Workspace.root(null, tmp));
        assertTrue(e.getMessage().contains("CYRODRACS_WORKSPACE"), e.getMessage());
    }

    @Test
    void thisRunFindsTheFrameworkRepoFromItsModule() {
        // the module folder cyrodracs/test-support lies two levels below the workspace
        assertTrue(Files.isDirectory(Workspace.resolve("cyrodracs/test-support")));
        assertTrue(Files.isDirectory(Workspace.resolve("cyrodracs_db")));
    }
}

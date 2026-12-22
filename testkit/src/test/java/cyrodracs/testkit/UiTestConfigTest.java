package cyrodracs.testkit;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The run settings (testing.md T5): defaults when run.sh passes nothing, and the passed values. */
class UiTestConfigTest {

    @Test
    void defaultsAndOverrides() {
        String[] keys = {"app.url", "artifacts.dir", "ui.slowmo", "ui.timeout.ms"};
        String[] saved = new String[keys.length];
        for (int i = 0; i < keys.length; i++) saved[i] = System.clearProperty(keys[i]);
        try {
            assertEquals("http://localhost:8282", UiTestConfig.appUrl());
            assertEquals(Path.of("artifacts/manual"), UiTestConfig.artifactsDir());
            assertEquals(0, UiTestConfig.watchDelayMs());
            assertEquals(15000.0, UiTestConfig.timeoutMs());

            System.setProperty("app.url", "http://localhost:8292");
            System.setProperty("artifacts.dir", "/tmp/a");
            System.setProperty("ui.slowmo", "250");
            System.setProperty("ui.timeout.ms", "30000");
            assertEquals("http://localhost:8292", UiTestConfig.appUrl());
            assertEquals(Path.of("/tmp/a"), UiTestConfig.artifactsDir());
            assertEquals(250, UiTestConfig.watchDelayMs());
            assertEquals(30000.0, UiTestConfig.timeoutMs());
        } finally {
            for (int i = 0; i < keys.length; i++) {
                if (saved[i] == null) System.clearProperty(keys[i]);
                else System.setProperty(keys[i], saved[i]);
            }
        }
    }
}

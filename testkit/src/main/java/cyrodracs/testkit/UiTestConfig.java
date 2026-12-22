package cyrodracs.testkit;

import java.nio.file.Path;

/** Settings of a UI-test run, passed by run.sh as system properties (testing.md T5). */
public final class UiTestConfig {
    private UiTestConfig() {}

    /** URL of the Flutter web build under test. */
    public static String appUrl() {
        return System.getProperty("app.url", "http://localhost:8282");
    }

    /** Base URL of the backend the web build talks to. */
    public static String backendUrl() {
        return System.getProperty("backend.url", "http://localhost:8181");
    }

    /** Folder for the artifacts of failed tests. */
    public static Path artifactsDir() {
        return Path.of(System.getProperty("artifacts.dir", "artifacts/manual"));
    }

    /**
     * Pause after each helper step, in ms, so a person can follow a headed
     * run ({@code run.sh --headed}). Not Playwright's slowMo: that also
     * delays the second click of a double tap beyond Flutter's limit.
     */
    public static int watchDelayMs() {
        return Integer.parseInt(System.getProperty("ui.slowmo", "0"));
    }

    /** Default timeout for Playwright actions and waits, in ms. */
    public static double timeoutMs() {
        return Double.parseDouble(System.getProperty("ui.timeout.ms", "15000"));
    }
}

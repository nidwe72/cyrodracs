package cyrodracs.testkit;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * JUnit 5 extension behind {@link UiTest}.
 *
 * <p>Tracing runs for the whole class; each test records one trace chunk.
 * The chunk is saved only when the test failed. This is decided in
 * {@code afterTestExecution}, which runs while the page is still open
 * (a {@code TestWatcher} would run too late; testing.md T8).
 *
 * <p>A Playwright timeout that ends a test gets what the screen showed and
 * the last server error added to its message ({@link ScreenReport},
 * testing.md T8.2).
 */
public class UiTestExtension implements BeforeAllCallback, AfterAllCallback,
        BeforeEachCallback, AfterTestExecutionCallback, ParameterResolver, TestExecutionExceptionHandler {

    private static final ExtensionContext.Namespace NS =
            ExtensionContext.Namespace.create(UiTestExtension.class);

    /** Test-ID attribute Flutter writes for {@code Semantics(identifier: ...)} (testing.md T4). */
    public static final String TEST_ID_ATTRIBUTE = "flt-semantics-identifier";

    private record Session(Playwright playwright, Browser browser, BrowserContext context, Page page,
                           ScreenReport report) {}

    @Override
    public void beforeAll(ExtensionContext ctx) {
        Playwright playwright = Playwright.create();
        playwright.selectors().setTestIdAttribute(TEST_ID_ATTRIBUTE);
        Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                .setChannel("chrome")
                .setHeadless(!Boolean.getBoolean("ui.headed")));
        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setViewportSize(1600, 1000));
        context.setDefaultTimeout(UiTestConfig.timeoutMs());
        context.tracing().start(new Tracing.StartOptions()
                .setScreenshots(true).setSnapshots(true).setSources(false));
        Page page = context.newPage();
        ScreenReport report = new ScreenReport();
        report.watch(page);
        ctx.getStore(NS).put(Session.class, new Session(playwright, browser, context, page, report));
    }

    @Override
    public void beforeEach(ExtensionContext ctx) {
        session(ctx).context().tracing().startChunk(
                new Tracing.StartChunkOptions().setTitle(testName(ctx)));
    }

    @Override
    public void afterTestExecution(ExtensionContext ctx) throws Exception {
        Session s = session(ctx);
        if (ctx.getExecutionException().isEmpty()
                || ctx.getExecutionException().get() instanceof org.opentest4j.TestAbortedException) {
            s.context().tracing().stopChunk(); // passed or skipped (assumption): discard
            return;
        }
        Path dir = UiTestConfig.artifactsDir().resolve(testName(ctx));
        Files.createDirectories(dir);
        try {
            s.page().screenshot(new Page.ScreenshotOptions().setPath(dir.resolve("screenshot.png")));
        } finally {
            s.context().tracing().stopChunk(new Tracing.StopChunkOptions().setPath(dir.resolve("trace.zip")));
        }
    }

    /**
     * A Playwright timeout (a wait of the test kit or of the test) is
     * thrown again with the screen and the last server error in its
     * message, the original as its cause; other failures pass unchanged.
     */
    @Override
    public void handleTestExecutionException(ExtensionContext ctx, Throwable thrown) throws Throwable {
        if (!(thrown instanceof com.microsoft.playwright.TimeoutError)) throw thrown;
        Session s = ctx.getStore(NS).get(Session.class, Session.class);
        if (s == null) throw thrown;
        AssertionError more = new AssertionError(message(thrown.getMessage()) + s.report().describe(s.page()), thrown);
        more.setStackTrace(thrown.getStackTrace());
        throw more;
    }

    /**
     * Playwright's message without its wrapper and its stack in the
     * Playwright driver: "Timeout 15000ms exceeded." and the call log (what
     * it waited for), at most 1500 characters.
     */
    static String message(String message) {
        if (message == null || message.isBlank()) return "timeout";
        StringBuilder out = new StringBuilder();
        for (String line : message.strip().split("\n")) {
            String l = line.strip();
            if (l.isEmpty() || l.equals("Error {") || l.equals("}") || l.startsWith("name='")
                    || l.startsWith("stack='") || l.startsWith("at ")) continue;
            if (l.startsWith("message='")) l = l.substring("message='".length());
            if (l.startsWith("- ")) l = "  " + l.replaceFirst("^[-\\s]+", "");
            if (out.length() > 0) out.append('\n');
            out.append(l.startsWith("  ") ? l : (out.length() > 0 ? "  " : "") + l);
        }
        String m = out.length() == 0 ? message.strip() : out.toString();
        return m.length() > 1500 ? m.substring(0, 1497) + "..." : m;
    }

    @Override
    public void afterAll(ExtensionContext ctx) {
        Session s = ctx.getStore(NS).remove(Session.class, Session.class);
        if (s == null) return;
        try {
            s.context().close();
            s.browser().close();
        } finally {
            s.playwright().close();
        }
    }

    @Override
    public boolean supportsParameter(ParameterContext p, ExtensionContext ctx) {
        return p.getParameter().getType() == Page.class;
    }

    @Override
    public Object resolveParameter(ParameterContext p, ExtensionContext ctx) {
        return session(ctx).page();
    }

    private static Session session(ExtensionContext ctx) {
        // Stored on the class-level context; method-level contexts look it up through the parent.
        Session s = ctx.getStore(NS).get(Session.class, Session.class);
        if (s == null) throw new IllegalStateException("UiTestExtension: no browser session (beforeAll not run?)");
        return s;
    }

    private static String testName(ExtensionContext ctx) {
        String cls = ctx.getRequiredTestClass().getSimpleName();
        String name = ctx.getTestMethod().map(m -> cls + "." + m.getName()).orElse(cls);
        // A parameterized test's invocations share the method: add the
        // invocation's number (as in the surefire report, which run.sh
        // matches) and display name, e.g. WalkThroughTest.createReopenDelete[5_contacts]
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("#(\\d+)\\]$").matcher(ctx.getUniqueId());
        if (ctx.getTestMethod().isPresent() && m.find()) {
            name += "[" + m.group(1) + "_" + ctx.getDisplayName().replaceAll("[^\\w.-]+", "_") + "]";
        }
        return name;
    }
}

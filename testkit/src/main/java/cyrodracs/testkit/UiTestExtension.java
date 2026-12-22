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

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * JUnit 5 extension behind {@link UiTest}.
 *
 * <p>Tracing runs for the whole class; each test records one trace chunk.
 * The chunk is saved only when the test failed. This is decided in
 * {@code afterTestExecution}, which runs while the page is still open
 * (a {@code TestWatcher} would run too late; testing.md T8).
 */
public class UiTestExtension implements BeforeAllCallback, AfterAllCallback,
        BeforeEachCallback, AfterTestExecutionCallback, ParameterResolver {

    private static final ExtensionContext.Namespace NS =
            ExtensionContext.Namespace.create(UiTestExtension.class);

    /** Test-ID attribute Flutter writes for {@code Semantics(identifier: ...)} (testing.md T4). */
    public static final String TEST_ID_ATTRIBUTE = "flt-semantics-identifier";

    private record Session(Playwright playwright, Browser browser, BrowserContext context, Page page) {}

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
        ctx.getStore(NS).put(Session.class, new Session(playwright, browser, context, page));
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

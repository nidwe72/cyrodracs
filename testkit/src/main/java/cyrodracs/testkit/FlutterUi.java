package cyrodracs.testkit;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Helpers for a Flutter web app with semantics switched on
 * ({@code --dart-define=E2E=true}). Behaviour behind each helper:
 * testing.md T4.3.
 */
public final class FlutterUi {
    private FlutterUi() {}

    /** Opens the app and waits until Flutter has built its semantics tree. */
    public static void open(Page page) {
        page.navigate(UiTestConfig.appUrl());
        page.locator("flt-semantics").first()
                .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
    }

    /**
     * Wanted time between the two taps of a double tap: Flutter's
     * double-tap recognizer ignores a second tap less than
     * {@code kDoubleTapMinTime} (40 ms) after the first, and the second must
     * come before {@code kDoubleTapTimeout} (300 ms); as short as the first
     * rule allows, since on a busy machine the clicks themselves take time
     * (a Flutter timing rule, kept as a pause).
     */
    static final int DOUBLE_TAP_GAP_MS = 60;
    /**
     * Pause before a new attempt of a double tap: longer than Flutter's
     * {@code kDoubleTapTimeout} (300 ms), after which it has forgotten the
     * first tap of the failed attempt and the next tap is a first one (a
     * Flutter timing rule, kept as a pause).
     */
    static final int DOUBLE_TAP_RESET_MS = 400;
    /**
     * Longest time between the taps, from the first pointer up to the
     * second pointer down as the browser stamped them, that still counts as
     * a double tap here: Flutter's limit {@code kDoubleTapTimeout} is 300
     * ms, with a margin.
     */
    static final int DOUBLE_TAP_LIMIT_MS = 250;
    /** How long a double tap may take to show an effect before it is repeated (TK6). */
    static final int DOUBLE_TAP_REACTION_MS = 5000;

    /**
     * Before a double tap: records the browser's time stamps of the pointer
     * events and whether the semantics tree changes (nodes come or go,
     * labels or IDs change) from now on.
     */
    private static final String WATCH_TAPS = "() => { const w = window.__tkTaps = {downs: [], ups: [], changed: false};"
            + " const down = e => w.downs.push(e.timeStamp), up = e => w.ups.push(e.timeStamp);"
            + " window.addEventListener('pointerdown', down, true); window.addEventListener('pointerup', up, true);"
            + " w.stop = () => { window.removeEventListener('pointerdown', down, true);"
            + "   window.removeEventListener('pointerup', up, true); };"
            + " const host = document.querySelector('flt-semantics-host') || document.body;"
            + " w.observer = new MutationObserver(() => { w.changed = true; });"
            + " w.observer.observe(host, {subtree: true, childList: true, characterData: true,"
            + "   attributeFilter: ['aria-label', 'flt-semantics-identifier', 'aria-selected', 'aria-expanded']}); }";

    /**
     * Double-taps an element. Playwright's {@code dblclick()} does not work:
     * the two clicks come within a few ms, and Flutter's double-tap
     * recognizer ignores a second tap less than 40 ms after the first.
     * Both taps are mouse clicks on the element's centre, read once: a
     * locator click finds the element again and waits for navigations, and
     * on a busy page (right after going back from a form) the two locator
     * clicks came more than 300 ms apart, two single taps that open nothing
     * (BF1c). The gap is read from the browser's own time stamps of the
     * pointer events (on a busy machine the time measured in the test
     * differs from what Flutter sees, TK6), and the double tap must show an
     * effect: a GraphQL request or a change of the semantics tree (a list,
     * a page or a dialog opens; a menu node does nothing on a single tap).
     * A pair without an effect is repeated after Flutter has forgotten the
     * first tap, at most three times; the gap (taps less than 40 ms or more
     * than {@value #DOUBLE_TAP_LIMIT_MS} ms apart) only explains a miss in the message. testing.md T4.3, T8.1.
     */
    public static void doubleTap(Page page, Locator target) {
        doubleTap(page, target, null);
    }

    /**
     * Double-taps an element (see {@link #doubleTap(Page, Locator)}); with
     * an {@code operation}, the only effect that counts is a GraphQL request
     * of that operation (e.g. {@code ViewData} when a menu node opens a
     * list): a list still being built changes the semantics tree by itself.
     */
    static void doubleTap(Page page, Locator target, String operation) {
        target.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        showClick(page, target);
        int[] requests = {0};
        java.util.function.Consumer<com.microsoft.playwright.Request> count = r -> {
            if (!r.url().endsWith("/graphql")) return;
            String body = r.postData();
            if (operation == null || (body != null && (body.contains("query " + operation)
                    || body.contains("mutation " + operation)))) requests[0]++;
        };
        page.onRequest(count);
        String why = "";
        java.util.function.BooleanSupplier reacted = () -> requests[0] > 0 || (operation == null
                && Boolean.TRUE.equals(page.evaluate("() => !!window.__tkTaps && window.__tkTaps.changed")));
        try {
            for (int attempt = 1; attempt <= 3; attempt++) {
                if (attempt > 1) {
                    page.waitForTimeout(DOUBLE_TAP_RESET_MS);
                    // a late effect of the last pair (a slow machine): no new pair, the target may be covered now
                    if (reacted.getAsBoolean()) break;
                }
                var box = target.boundingBox();
                if (box == null) throw new AssertionError("double tap: " + target + " has no box on the screen");
                double x = box.x + box.width / 2;
                double y = box.y + box.height / 2;
                page.evaluate(WATCH_TAPS);
                requests[0] = 0;
                page.mouse().click(x, y);
                page.waitForTimeout(DOUBLE_TAP_GAP_MS);
                page.mouse().click(x, y);
                // The effect decides, not the gap: Flutter's own timing on a busy
                // machine is not known here; the gap is for the message
                double gap = tapGap(page);
                try {
                    page.waitForCondition(reacted, new Page.WaitForConditionOptions().setTimeout(DOUBLE_TAP_REACTION_MS));
                    why = "";
                    break;
                } catch (com.microsoft.playwright.TimeoutError none) {
                    why = "nothing happened within " + DOUBLE_TAP_REACTION_MS + " ms, the taps "
                            + (gap == Double.MAX_VALUE ? "did not both reach the page" : Math.round(gap) + " ms apart"
                            + (gap < 40 || gap > DOUBLE_TAP_LIMIT_MS ? " (outside 40.." + DOUBLE_TAP_LIMIT_MS + " ms)" : ""));
                }
            }
        } finally {
            page.offRequest(count);
            try {
                page.evaluate("() => { const w = window.__tkTaps; if (w) { w.stop(); w.observer.disconnect(); } }");
            } catch (RuntimeException ignored) {
                // the page is gone (a reload)
            }
        }
        if (why.isEmpty()) {
            watchPause(page);
            return;
        }
        throw new AssertionError("double tap: 3 attempts, the last: " + why + ", on " + target);
    }

    /** The gap of the last double tap: first pointer up to second pointer down, by the browser's time stamps. */
    @SuppressWarnings("unchecked")
    private static double tapGap(Page page) {
        java.util.Map<String, Object> t = (java.util.Map<String, Object>) page.evaluate(
                "() => ({downs: window.__tkTaps.downs, ups: window.__tkTaps.ups})");
        List<Number> downs = (List<Number>) t.get("downs");
        List<Number> ups = (List<Number>) t.get("ups");
        if (downs.size() < 2 || ups.isEmpty()) return Double.MAX_VALUE; // a tap did not reach the page
        return downs.get(1).doubleValue() - ups.get(0).doubleValue();
    }

    /** In a headed run: pause so a person can follow (see UiTestConfig.watchDelayMs). */
    public static void watchPause(Page page) {
        int ms = UiTestConfig.watchDelayMs();
        if (ms > 0) page.waitForTimeout(ms);
    }

    /** In a headed run: a red dot where the next click lands (Playwright moves no real cursor). */
    public static void showClick(Page page, Locator target) {
        if (UiTestConfig.watchDelayMs() <= 0) return;
        try {
            var box = target.boundingBox();
            if (box == null) return;
            page.evaluate("([x, y]) => { const d = document.createElement('div');"
                    + "d.style.cssText = `position:fixed;left:${x-9}px;top:${y-9}px;width:18px;height:18px;"
                    + "border-radius:50%;background:rgba(220,0,0,.6);z-index:2147483647;pointer-events:none`;"
                    + "document.body.appendChild(d); setTimeout(() => d.remove(), 1200); }",
                    java.util.List.of(box.x + box.width / 2, box.y + box.height / 2));
        } catch (RuntimeException ignored) {
            // only a visual aid
        }
    }

    /**
     * Runs {@code action} and waits for the GraphQL response of the named
     * query or mutation (e.g. {@code ViewData}, the query of an entity list;
     * {@code SaveFormData}, the mutation that saves a form), then for the
     * frames that draw the answer. Returns the response body, e.g. to read
     * the id of a saved record.
     */
    public static String waitForGraphQl(Page page, String operationName, Runnable action) {
        String query = "query " + operationName;
        String mutation = "mutation " + operationName;
        com.microsoft.playwright.Response response = page.waitForResponse(
                r -> {
                    if (!r.url().endsWith("/graphql")) return false;
                    String body = r.request().postData();
                    return body != null && (body.contains(query) || body.contains(mutation));
                },
                action);
        // The app draws the answer in the next animation frames; reading
        // the screen right after the response could still see the old one.
        nextFrames(page);
        watchPause(page);
        return response.text();
    }

    /**
     * The state of a form's "checking" marker (widgetLibrary.md WG10.5,
     * testing.md T4.2): {@code [checks ended, checking 1/0]}, or null when
     * the marker is not in the page (the form is not open, or a menu or a
     * dialog on top hides it). Of several, the last in the page.
     */
    private static final String CHECK_STATE = "f => { const p = 'form.' + f + '.check';"
            + " const els = Array.from(document.querySelectorAll('[flt-semantics-identifier^=\"' + p + '\"]'))"
            + "   .map(e => e.getAttribute('flt-semantics-identifier'))"
            + "   .filter(i => i === p + 'ing' || /^\\d+$/.test(i.slice((p + 'ed.').length)) && i.startsWith(p + 'ed.'));"
            + " if (els.length === 0) return null; const i = els[els.length - 1];"
            + " return i === p + 'ing' ? [-1, 1] : [parseInt(i.slice((p + 'ed.').length), 10), 0]; }";

    /**
     * Waits until no form of the page shows its "checking" marker
     * (widgetLibrary.md WG10.5): no check, evaluation, load or save of a
     * form is in flight. Frames first, so a call started just before is
     * drawn; frames after, so its answer is drawn; again while a follow-up
     * call checks.
     */
    public static void waitForNoChecks(Page page) {
        String busy = "() => document.querySelector('[flt-semantics-identifier^=\"form.\"][flt-semantics-identifier$=\".checking\"]') !== null";
        nextFrames(page);
        for (int i = 0; i < 20; i++) {
            page.waitForFunction("() => !(" + busy + ")()");
            nextFrames(page);
            if (!Boolean.TRUE.equals(page.evaluate(busy))) return;
        }
    }

    /**
     * Runs {@code action} and waits for the checks it causes in form
     * {@code form} to end, by the form's "checking" marker
     * (widgetLibrary.md WG10.5) instead of GraphQL operation names: until
     * the marker shows more ended checks than before the action and no
     * check in flight; then the frames that draw the answer, and again
     * while a follow-up call checks. A form that is not open before the
     * action (a form being opened) is waited for until it is open and its
     * first evaluation has answered. With {@code orGone}, the form leaving
     * the page ends the wait too (a saved form closes).
     */
    public static void waitForChecks(Page page, String form, boolean orGone, Runnable action) {
        int before = checksEnded(page, form);
        action.run();
        waitForChecked(page, form, before, orGone);
    }

    /**
     * Waits until form {@code form} is open and its "checking" marker
     * shows no check in flight (widgetLibrary.md WG10.5): for a form just
     * opened, until its first evaluation has answered.
     */
    public static void waitForFormChecked(Page page, String form) {
        waitForChecked(page, form, -1, false);
    }

    private static void waitForChecked(Page page, String form, int before, boolean orGone) {
        String formId = TestIds.form(form);
        page.waitForFunction("([f, before, orGone, formId]) => {"
                + " const s = (" + CHECK_STATE + ")(f);"
                + " if (s === null) return orGone && !document.querySelector('[flt-semantics-identifier=\"' + formId + '\"]');"
                + " return s[1] === 0 && s[0] > before; }",
                List.of(form, before, orGone, formId));
        nextFrames(page);
        for (int i = 0; i < 20; i++) {
            Object s = page.evaluate(CHECK_STATE, form);
            if (!(s instanceof List<?> l) || ((Number) l.get(1)).intValue() == 0) break;
            page.waitForFunction("f => { const s = (" + CHECK_STATE + ")(f); return s === null || s[1] === 0; }", form);
            nextFrames(page);
        }
        watchPause(page);
    }

    /**
     * How many checks of form {@code form} have ended (its marker); -1 when
     * it checks now or its marker is not in the page.
     */
    static int checksEnded(Page page, String form) {
        Object s = page.evaluate(CHECK_STATE, form);
        if (!(s instanceof List<?> l)) return -1;
        return ((Number) l.get(0)).intValue();
    }

    /**
     * Visible text of an element: its text content, or else its aria-label.
     * Grid cells carry their text twice (cell + tooltip); the first line is
     * returned.
     */
    public static String text(Locator element) {
        String t = element.textContent();
        if (t == null || t.isBlank()) {
            t = element.getAttribute("aria-label");
        }
        if (t == null) return "";
        return t.strip().lines().findFirst().orElse("").strip();
    }

    /**
     * Clicks an element. Forced, because Flutter marks semantics nodes
     * without a tap handler with {@code pointer-events: none} although the
     * widget underneath reacts (testing.md T4.3).
     */
    /**
     * Scrolls the page's Flutter view with the mouse wheel (over {@code anchor})
     * until {@code element} lies inside the window with a margin. Flutter
     * clips a semantics node to the window: a node cut by the window's lower
     * edge reports only its visible strip, and a click there misses the
     * widget (the delete icon of a new table row at the end of a long form).
     */
    public static void scrollIntoWindow(Locator element, Locator anchor) {
        Page page = element.page();
        element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        var size = page.viewportSize();
        if (size == null) return;
        double margin = 60;
        for (int i = 0; i < 20; i++) {
            var box = element.boundingBox();
            if (box == null) return;
            boolean below = box.y + box.height > size.height - margin;
            boolean above = box.y < margin + 100; // the app bar and the breadcrumb sit on top
            if (!below && !above) return;
            var at = anchor.boundingBox();
            double x = at != null ? at.x + at.width / 2 : size.width / 2.0;
            page.mouse().move(x, size.height / 2.0);
            wheel(page, below ? 150 : -150);
        }
    }

    /**
     * Turns the mouse wheel and waits for the frames that draw the scrolled
     * view: Flutter moves a scroll view on the wheel event itself (no
     * animation) and builds and lays out what comes into the window in its
     * next frame, so the frames after the event show the new position
     * (TK6: frames, not a fixed pause, so a busy machine only makes it
     * slower).
     */
    static void wheel(Page page, double dy) {
        page.mouse().wheel(0, dy);
        nextFrames(page);
    }

    /**
     * Scrolls the navigation tree with the mouse wheel (over the node) until
     * a menu node near its end lies inside the window: in a long menu the
     * views at the end of the tree reach below the window's lower edge, and
     * a tap on a clipped node misses.
     * Nodes already inside the window are left alone; a node scrolled away
     * at the top is brought back the same way.
     */
    /**
     * The menu node of a view. Flutter builds the menu list only near the
     * window, so a node far below is not in the page until the menu is
     * scrolled down to it; in a long menu a node at the top is gone once the
     * menu was scrolled to its end, so the search goes down first and then
     * up.
     */
    public static Locator menuNode(Page page, String view) {
        Locator node = page.getByTestId(TestIds.menu(view));
        var size = page.viewportSize();
        for (int i = 0; i < 40 && node.count() == 0 && size != null; i++) {
            page.mouse().move(100, size.height / 2.0);
            wheel(page, i < 20 ? 300 : -300);
        }
        node.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return node;
    }

    public static void scrollMenuIntoWindow(Locator node) {
        Page page = node.page();
        var size = page.viewportSize();
        if (size == null) return;
        double margin = 40;
        for (int i = 0; i < 20; i++) {
            var box = node.boundingBox();
            if (box == null) return;
            boolean below = box.y + box.height > size.height - margin;
            boolean above = box.y < 110; // under the app bar and the tabs
            if (!below && !above) return;
            page.mouse().move(box.x + Math.min(box.width / 2, 60), size.height / 2.0);
            wheel(page, below ? 150 : -150);
        }
    }

    public static void click(Locator element) {
        showClick(element.page(), element);
        element.click(new Locator.ClickOptions().setForce(true));
        watchPause(element.page());
    }

    /**
     * Types into a text input inside {@code element} (e.g. a column filter)
     * and waits for the GraphQL operation the change triggers.
     */
    public static void typeInto(Page page, Locator element, String text, String operation) {
        focusInput(page, element);
        waitForGraphQl(page, operation, () -> replaceText(page, text));
    }

    /** Clicks the text input inside {@code element} so Flutter starts editing it. */
    public static void focusInput(Page page, Locator element) {
        Locator input = element.locator("input, textarea").first();
        input.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        com.microsoft.playwright.ElementHandle target = input.elementHandle();
        focusMoved(page, target, () -> click(input));
    }

    /**
     * Runs {@code click} (a click into a text input) and waits until the
     * keyboard focus is in a text input: the clicked one, or another than
     * before (Flutter can move the focus to its own editing element), at
     * most 2 s; then for the frames in which Flutter starts editing (its
     * focus change and the text connection follow the tap in its next
     * frame). Without that, keys typed at once could still reach the field
     * that had the focus before. {@code target} may be null (a text box
     * that is not in the semantics tree, e.g. in the time dialog).
     */
    static void focusMoved(Page page, com.microsoft.playwright.ElementHandle target, Runnable click) {
        page.evaluate("() => { window.__tkFocusBefore = document.activeElement; }");
        click.run();
        try {
            page.waitForFunction("t => { const a = document.activeElement;"
                    + " if (!a || (a.tagName !== 'INPUT' && a.tagName !== 'TEXTAREA')) return false;"
                    + " return a === t || a !== window.__tkFocusBefore; }",
                    target, new Page.WaitForFunctionOptions().setTimeout(2000));
        } catch (com.microsoft.playwright.TimeoutError ignored) {
            // the caller's next wait reports what the screen shows
        }
        nextFrames(page);
    }

    /**
     * Replaces the text of the focused Flutter text field by typing, like a
     * user: select all, then type (or delete). {@code fill()} on the
     * semantics input is not reliable: after a screen change Flutter
     * receives keystrokes through another editing element (testing.md T4.3).
     */
    public static void replaceText(Page page, String text) {
        page.keyboard().press("ControlOrMeta+A");
        if (text.isEmpty()) {
            page.keyboard().press("Backspace");
        } else {
            page.keyboard().type(text);
        }
    }

    /**
     * Text anywhere on the page: as text content or inside an aria-label,
     * where Flutter puts texts it merges into a parent node (testing.md T4.2).
     */
    public static Locator textOnPage(Page page, String text) {
        return page.getByText(text)
                .or(page.locator("flt-semantics[aria-label*=\"" + text.replace("\"", "\\\"") + "\"]"))
                .first();
    }

    /**
     * The middle parts of all test IDs on the page that start with
     * {@code prefix} and end with {@code suffix}, in page order, without
     * duplicates. E.g. prefix "grid.contacts.row.", suffix ".name" gives the
     * primary keys of the rendered rows.
     */
    @SuppressWarnings("unchecked")
    public static List<String> idsMatching(Page page, String prefix, String suffix) {
        Object ids = page.evaluate("([p, s]) => [...new Set(Array.from(document.querySelectorAll('[flt-semantics-identifier]'))"
                + ".map(e => e.getAttribute('flt-semantics-identifier'))"
                + ".filter(i => i.startsWith(p) && i.endsWith(s))"
                + ".map(i => i.slice(p.length, i.length - s.length)))]",
                List.of(prefix, suffix));
        return (List<String>) ids;
    }

    /** All test IDs currently in the page (for diagnostics). */
    @SuppressWarnings("unchecked")
    public static List<String> allIds(Page page) {
        return (List<String>) page.evaluate("() => Array.from(document.querySelectorAll('[flt-semantics-identifier]'))"
                + ".map(e => e.getAttribute('flt-semantics-identifier'))");
    }

    /**
     * A grid cell found by its text. A cell's text appears twice in the
     * semantics tree (cell text + tooltip, testing.md T4.3), so this matches
     * "text text" and not, e.g., a menu node with the same name. Until the
     * cells have test IDs (T9.6).
     */
    public static Locator gridCellByText(Page page, String text) {
        String q = jsRegexQuote(text);
        return page.getByText(Pattern.compile("^" + q + "\\s+" + q + "$")).first();
    }

    /**
     * Escapes regex characters for a pattern Playwright evaluates in the
     * browser. {@code Pattern.quote} does not work there: its {@code \Q...\E}
     * syntax is Java-only.
     */
    public static String jsRegexQuote(String s) {
        return s.replaceAll("[.*+?^${}()|\\[\\]\\\\/-]", "\\\\$0");
    }

    /**
     * Runs {@code action} and waits for a GraphQL request whose body
     * contains {@code fragment} (for unnamed operations, e.g. "appConfig {").
     */
    public static void waitForGraphQlContaining(Page page, String fragment, Runnable action) {
        page.waitForResponse(
                r -> r.url().endsWith("/graphql")
                        && r.request().postData() != null
                        && r.request().postData().contains(fragment),
                action);
    }

    /**
     * Opens an entity list from the navigation tree by its label and waits
     * for its data. Until the menu nodes have test IDs (testing.md T9.6) the
     * node is found by its text.
     */
    public static void openListByLabel(Page page, String label) {
        Locator node = page.getByText(label, new Page.GetByTextOptions().setExact(true)).first();
        waitForGraphQl(page, "ViewData", () -> doubleTap(page, node, "ViewData"));
    }

    /** The text input that has the keyboard focus: its test ID (nearest), text and cursor. */
    public record FocusedInput(String testId, String value, int selectionStart, int selectionEnd) {}

    /**
     * The focused text input, or null when no text input has the focus.
     * {@code testId} is the test ID of the nearest element around it.
     */
    @SuppressWarnings("unchecked")
    public static FocusedInput focusedInput(Page page) {
        Object o = page.evaluate("() => { const a = document.activeElement;"
                + " if (!a || (a.tagName !== 'INPUT' && a.tagName !== 'TEXTAREA')) return null;"
                + " const host = a.closest('[flt-semantics-identifier]');"
                + " return {id: host ? host.getAttribute('flt-semantics-identifier') : null,"
                + " value: a.value, start: a.selectionStart, end: a.selectionEnd}; }");
        if (o == null) return null;
        java.util.Map<String, Object> m = (java.util.Map<String, Object>) o;
        return new FocusedInput((String) m.get("id"), (String) m.get("value"),
                ((Number) m.get("start")).intValue(), ((Number) m.get("end")).intValue());
    }

    /**
     * Waits until the frames after a data change are drawn, then up to 2 s
     * until the input with test ID {@code id} has the focus; returns what
     * is focused then (maybe something else, for the caller's message).
     */
    public static FocusedInput waitForFocusedInput(Page page, String id) {
        nextFrames(page);
        try {
            page.waitForFunction("id => { const a = document.activeElement;"
                    + " return !!a && a.tagName === 'INPUT' && !!a.closest('[flt-semantics-identifier=\"' + id + '\"]'); }",
                    id, new Page.WaitForFunctionOptions().setTimeout(2000));
        } catch (com.microsoft.playwright.TimeoutError ignored) {
            // the caller reports what has the focus instead
        }
        return focusedInput(page);
    }

    /**
     * Waits until the browser has drawn three more frames: Flutter builds in
     * animation frames, and the grid shows new rows one frame after it is
     * built.
     */
    public static void nextFrames(Page page) {
        page.evaluate("() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame("
                + "() => requestAnimationFrame(() => r(true)))))");
    }
}

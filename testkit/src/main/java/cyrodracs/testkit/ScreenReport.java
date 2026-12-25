package cyrodracs.testkit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Response;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a timed-out wait could not see (testing.md T8.2, TK6): the screen at
 * that moment (the open form, the lists and tables, a dialog, the first
 * texts outside the menu) and the last server error the page received (a GraphQL answer
 * with {@code errors}, an HTTP error status or a request that failed), plus
 * the GraphQL requests still waiting for their answer. {@link UiTestExtension}
 * adds it to the message of a Playwright timeout. Cheap: the page's GraphQL
 * traffic is only remembered (the last {@value #KEEP} answers); bodies are
 * read and the screen is looked at only when a test failed.
 */
final class ScreenReport {
    /** How many GraphQL answers are remembered. */
    static final int KEEP = 30;
    /** How many texts of the screen the report lists. */
    static final int TEXTS = 15;

    private final Deque<Response> responses = new ArrayDeque<>();
    private final Deque<String> failures = new ArrayDeque<>();
    private final Set<Request> pending = new LinkedHashSet<>();

    /** Starts remembering the page's GraphQL traffic. */
    void watch(Page page) {
        page.onRequest(r -> { if (graphQl(r)) synchronized (this) { pending.add(r); } });
        page.onRequestFinished(r -> { synchronized (this) { pending.remove(r); } });
        page.onRequestFailed(r -> {
            synchronized (this) {
                pending.remove(r);
                if (!graphQl(r)) return;
                failures.addLast(operation(r.postData()) + ": request failed (" + r.failure() + ")");
                while (failures.size() > 5) failures.removeFirst();
            }
        });
        // answers from before a reload have no body any more
        page.onFrameNavigated(f -> {
            if (f.parentFrame() == null) synchronized (this) { responses.clear(); pending.clear(); }
        });
        page.onResponse(r -> {
            if (!graphQl(r.request())) return;
            synchronized (this) {
                responses.addLast(r);
                while (responses.size() > KEEP) responses.removeFirst();
            }
        });
    }

    private static boolean graphQl(Request r) {
        return r.url().endsWith("/graphql");
    }

    /** The report for a timeout's message; never fails (a part it cannot read is left out). */
    String describe(Page page) {
        StringBuilder out = new StringBuilder();
        try {
            out.append("\n  screen: ").append(screen(page));
        } catch (RuntimeException e) {
            out.append("\n  screen: (not readable: ").append(e.getMessage()).append(')');
        }
        List<String> open;
        synchronized (this) {
            open = pending.stream().map(r -> operation(r.postData())).toList();
        }
        if (!open.isEmpty()) out.append("\n  open GraphQL requests: ").append(String.join(", ", open));
        String error = lastServerError();
        out.append("\n  last server error: ").append(error == null ? "none seen" : error);
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static String screen(Page page) {
        Map<String, Object> s = (Map<String, Object>) page.evaluate("() => {"
                + " const ids = Array.from(document.querySelectorAll('[flt-semantics-identifier]'))"
                + "   .map(e => e.getAttribute('flt-semantics-identifier'));"
                + " const texts = [];"
                + " for (const e of document.querySelectorAll('flt-semantics')) {"
                + "   if (e.closest('[flt-semantics-identifier^=\"menu.\"]')) continue;"
                + "   let t = e.getAttribute('aria-label') || '';"
                + "   if (!t) for (const n of e.childNodes) if (n.nodeType === 3) t += n.textContent;"
                + "   t = t.trim().split('\\n')[0].trim();"
                + "   if (t && !texts.includes(t)) texts.push(t);"
                + " }"
                + " return {ids, texts}; }");
        return summary((List<String>) s.get("ids"), (List<String>) s.get("texts"));
    }

    /** The screen in one line, from its test IDs and texts (in page order). */
    static String summary(List<String> ids, List<String> texts) {
        List<String> parts = new ArrayList<>();
        List<String> forms = ids.stream().filter(i -> i.startsWith("form.") && i.indexOf('.', 5) < 0)
                .map(i -> i.substring(5)).distinct().toList();
        parts.add(forms.isEmpty() ? "no form open" : "form " + String.join(", ", forms));
        // an entity list by its total, a list or table with rows by its cells
        List<String> grids = ids.stream().map(i -> {
                    if (!i.startsWith("grid.")) return null;
                    int row = i.indexOf(".row.");
                    if (row > 0) return i.substring(5, row);
                    return i.endsWith(".total") ? i.substring(5, i.length() - 6) : null;
                }).filter(java.util.Objects::nonNull).distinct().toList();
        if (!grids.isEmpty()) parts.add("lists/tables " + String.join(", ", grids));
        if (ids.contains(TestIds.DIALOG_CONFIRM) || ids.contains(TestIds.DIALOG_CLOSE)) parts.add("a dialog is open");
        List<String> path = ids.stream().filter(i -> i.startsWith("path.")).distinct().toList();
        if (!path.isEmpty()) parts.add(path.size() + " breadcrumb steps");
        List<String> shown = texts.stream().limit(TEXTS)
                .map(t -> t.length() > 60 ? t.substring(0, 57) + "..." : t).toList();
        parts.add("texts [" + String.join(" | ", shown) + (texts.size() > TEXTS ? " | ..." : "") + "]");
        return String.join("; ", parts);
    }

    /** The newest server error among the remembered answers and failed requests, null when none. */
    private String lastServerError() {
        List<Response> newestFirst;
        String failure;
        synchronized (this) {
            newestFirst = new ArrayList<>(responses);
            failure = failures.peekLast();
        }
        java.util.Collections.reverse(newestFirst);
        for (Response r : newestFirst) {
            String body;
            try {
                body = r.text();
            } catch (RuntimeException e) {
                body = null; // the body is gone (a reload)
            }
            String error = serverError(operation(r.request().postData()), r.status(), body);
            if (error != null) return error;
        }
        return failure;
    }

    /**
     * The error in one GraphQL answer, null when it has none: an HTTP error
     * status, else the first message of its {@code errors}.
     */
    static String serverError(String operation, int status, String body) {
        if (status >= 400) {
            return operation + ": HTTP " + status + (body == null ? "" : " " + shorten(body));
        }
        if (body == null || !body.contains("\"errors\"")) return null;
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            JsonElement errors = json.get("errors");
            if (errors == null || !errors.isJsonArray() || errors.getAsJsonArray().isEmpty()) return null;
            JsonElement first = errors.getAsJsonArray().get(0);
            JsonElement message = first.isJsonObject() ? first.getAsJsonObject().get("message") : null;
            return operation + ": " + shorten(message == null || message.isJsonNull() ? first.toString() : message.getAsString());
        } catch (RuntimeException e) {
            return operation + ": " + shorten(body);
        }
    }

    private static final Pattern OPERATION = Pattern.compile("\\b(query|mutation)\\s+(\\w+)");

    /** The operation's name from a GraphQL request body ("query ViewData" gives ViewData). */
    static String operation(String body) {
        if (body == null) return "(no body)";
        Matcher m = OPERATION.matcher(body);
        if (m.find()) return m.group(2);
        return "unnamed " + shorten(body.replaceAll("\\s+", " "));
    }

    private static String shorten(String s) {
        return s.length() > 200 ? s.substring(0, 197) + "..." : s;
    }
}

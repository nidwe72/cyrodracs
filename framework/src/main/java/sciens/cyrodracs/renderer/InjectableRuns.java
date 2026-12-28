package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.InjectableBaseClass;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.renderer.format.Formats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The coordinator of one render call (renderables.md RN6.4, parley P39 A;
 * phase 1b-5): it hands the runs of Java pieces ({@link Injectable}) and of
 * expression rules on pieces to the {@link RendererPool}, one at a time, under
 * the call's {@link RenderBudget}, each on the row's isolated copy
 * ({@link IsolatedCopies}), and keeps every outcome per node and record, so
 * the collect phase and the fill phase see the same result and nothing runs
 * twice. Lives in the request thread.
 *
 * <p>A returned list is checked in the request thread before it is used:
 * framework kinds only (an {@link IPiece} of the package
 * {@code sciens.cyrodracs.renderer}, not an {@link Injectable}, nested pieces
 * too) and within the output cap ({@code max-pieces}, {@code max-chars}).
 */
final class InjectableRuns {

    private static final String RENDERER_PACKAGE = IPiece.class.getPackageName();

    /** What a run gave: pieces, or a rule's answer, or a failure (a word for the error piece and a log message). */
    record Outcome(List<IPiece> pieces, Boolean holds, String shown, String message) {
        boolean ok() { return shown == null; }

        static Outcome failed(String shown, String message) {
            return new Outcome(null, null, shown, message);
        }
    }

    private final InjectableSupport support;
    private final RenderBudget budget;
    private final RenderContext context;
    private final Formats formats;
    private final IsolatedCopies copies = new IsolatedCopies();
    private final Map<Object, Map<Object, Outcome>> outcomes = new IdentityHashMap<>();
    private final Map<Object, Set<Object>> skipped = new IdentityHashMap<>();
    private int runs;

    InjectableRuns(InjectableSupport support, RenderContext context, Locale locale, Currency currency) {
        this.support = support;
        this.budget = support.pool().newBudget();
        this.context = context;
        this.formats = new Formats(locale, currency);
    }

    /** The call's budget (a caller cancels it when the request is dropped). */
    RenderBudget budget() {
        return budget;
    }

    /** Runs handed to the pool so far. */
    int runs() {
        return runs;
    }

    /** A collect round loaded more: the next copies follow what is loaded now. */
    void copiesStale() {
        copies.clear();
    }

    /** The outcome of a node for a record, or null when it has not run. */
    Outcome known(Object node, Object record) {
        Map<Object, Outcome> byRecord = outcomes.get(node);
        return byRecord == null ? null : byRecord.get(record);
    }

    /** The collect phase decided not to run this node for this record (hidden, or its rule could not be read). */
    void skip(Object node, Object record) {
        skipped.computeIfAbsent(node, n -> Collections.newSetFromMap(new IdentityHashMap<>())).add(record);
    }

    boolean isSkipped(Object node, Object record) {
        Set<Object> s = skipped.get(node);
        return s != null && s.contains(record);
    }

    private void store(Object node, Object record, Outcome outcome) {
        outcomes.computeIfAbsent(node, n -> new IdentityHashMap<>()).put(record, outcome);
    }

    /** The pieces of a Java piece for a record (run once per node and record). */
    Outcome pieces(Injectable node, EntityRenderer renderer, Object record, Object row) {
        Outcome known = known(node, record);
        if (known != null) return known;
        Outcome outcome = runPieces(node, renderer, record, row);
        store(node, record, outcome);
        return outcome;
    }

    /** The answer of an expression rule for a record (run once per rule and record). */
    Outcome rule(VisibilityRule rule, EntityRenderer renderer, IPiece piece, Object record, Object row) {
        Outcome known = known(rule, record);
        if (known != null) return known;
        Outcome outcome = runRule(rule, renderer, piece, record, row);
        store(rule, record, outcome);
        return outcome;
    }

    private Outcome runPieces(Injectable node, EntityRenderer renderer, Object record, Object row) {
        String code = node.getExpressionRef();
        String what = "Java piece '" + node.getCode() + "' (expression '" + code + "') of renderer '"
                + renderer.getCode() + "'";
        Prepared prepared = prepare(code, InjectableBaseClass.RENDERER, what);
        if (prepared.failure != null) return prepared.failure;
        Object copy = copies.copy(row, record);
        runs++;
        RendererPool.Run<List<IRenderer>> run = support.pool().run(what,
                () -> support.injectables().runPieces(prepared.compiled, code, copy, context, formats), budget);
        if (!run.ok()) return failed(code, run.shown(), run.message(), expressionFault(run.shown()));
        List<IPiece> pieces = new ArrayList<>();
        int[] count = {0, 0};
        for (Object returned : run.value()) {
            String refusal = refusal(returned, count);
            if (refusal != null) return failed(code, "returns what it may not", what + " " + refusal, true);
            pieces.add((IPiece) returned);
        }
        if (count[0] > support.pool().settings().maxPieces()) {
            return failed(code, "too many pieces", what + " returned " + count[0] + " pieces; the cap is "
                    + support.pool().settings().maxPieces(), true);
        }
        if (count[1] > support.pool().settings().maxChars()) {
            return failed(code, "too many words", what + " returned " + count[1] + " characters of words; the cap is "
                    + support.pool().settings().maxChars(), true);
        }
        return new Outcome(List.copyOf(pieces), null, null, null);
    }

    private Outcome runRule(VisibilityRule rule, EntityRenderer renderer, IPiece piece, Object record, Object row) {
        String code = rule.getExpressionRef();
        String what = "visibility rule '" + rule.getCode() + "' (expression '" + code + "') of "
                + RenderService.kindOf(piece) + " '" + piece.getCode() + "' in renderer '" + renderer.getCode() + "'";
        Prepared prepared = prepare(code, InjectableBaseClass.BOOLEAN_VALUE, what);
        if (prepared.failure != null) return prepared.failure;
        Object copy = copies.copy(row, record);
        runs++;
        RendererPool.Run<Boolean> run = support.pool().run(what,
                () -> support.injectables().runRule(prepared.compiled, code, copy), budget);
        if (!run.ok()) return failed(code, run.shown(), run.message(), expressionFault(run.shown()));
        if (run.value() == null) return failed(code, "rule gave no answer", what + " set no result", true);
        return new Outcome(null, run.value(), null, null);
    }

    /** Failures that are the expression's own (marked in the pool's health), not the pool's or the budget's. */
    private static boolean expressionFault(String shown) {
        return shown.equals("failed") || shown.startsWith("took longer");
    }

    private Outcome failed(String code, String shown, String message, boolean mark) {
        if (mark) support.pool().markFailure(code, message);
        return Outcome.failed(shown, message);
    }

    private record Prepared(Class<?> compiled, Outcome failure) {}

    /** Finds and compiles the expression in the request thread (cached), so compiling never counts against a run. */
    private Prepared prepare(String code, InjectableBaseClass expected, String what) {
        Expression expr = code == null || support.expressions() == null ? null : support.expressions().apply(code);
        if (expr == null) {
            return new Prepared(null, Outcome.failed("unknown expression", what + ": the expression '" + code
                    + "' is not known"));
        }
        if (expr.getBaseClass() != expected) {
            return new Prepared(null, failed(code, "wrong expression kind", what + ": the expression '" + code
                    + "' has the base class " + expr.getBaseClass() + ", not " + expected, true));
        }
        long start = System.nanoTime();
        try {
            return new Prepared(support.injectables().compile(expr), null);
        } catch (RuntimeException e) {
            return new Prepared(null, failed(code, "does not compile", what + ": " + e.getMessage(), true));
        } finally {
            budget.exclude(System.nanoTime() - start);
        }
    }

    /**
     * Why a returned object may not be used, or null (RN2.6, RN2.9): framework
     * kinds only, no Injectable; counts pieces and characters of words into
     * {@code count} (nested pieces of a Box, an OptionalGroup, an Each's empty slot, the slots of a Group or Alert).
     */
    private static String refusal(Object returned, int[] count) {
        if (returned == null) return "returned NULL";
        if (!(returned instanceof IPiece piece) || !returned.getClass().getPackageName().equals(RENDERER_PACKAGE)) {
            return "returned a " + returned.getClass().getName() + ", which is not a framework piece (an EntityRenderer,"
                    + " a layout or a class of its own cannot be returned)";
        }
        if (piece instanceof Injectable) return "returned an Injectable; a Java piece returns the pieces themselves";
        count[0]++;
        count[1] += words(piece);
        List<? extends IPiece> children = piece instanceof Box b ? b.getChildren()
                : piece instanceof OptionalGroup g ? g.getChildren()
                : piece instanceof Each e && e.getEmpty() != null ? e.getEmpty().getChildren() : null;
        if (children != null) {
            for (IPiece child : children) {
                String inner = refusal(child, count);
                if (inner != null) return inner;
            }
        }
        if (piece instanceof IComposite composite) {
            // a Group or Alert (phase R2A): the pieces of its slots, and slot layouts of the framework only
            for (Slot slot : composite.slots()) {
                if (slot.getLayout() != null && !slot.getLayout().getClass().getPackageName().equals(RENDERER_PACKAGE)) {
                    return "returned a layout of its own class";
                }
                if (slot.getChildren() == null) continue;
                for (IPiece child : slot.getChildren()) {
                    String inner = refusal(child, count);
                    if (inner != null) return inner;
                }
            }
        }
        if (piece instanceof Box b && b.getLayout() != null
                && !b.getLayout().getClass().getPackageName().equals(RENDERER_PACKAGE)) {
            return "returned a layout of its own class";
        }
        if (piece instanceof AbstractPiece a && a.getHints() != null
                && !a.getHints().getClass().getPackageName().equals(RENDERER_PACKAGE)) {
            return "returned hints of its own class";
        }
        return null;
    }

    private static int words(IPiece piece) {
        if (piece instanceof Literal l) return l.getValue() == null ? 0 : l.getValue().length();
        if (piece instanceof Text t) return t.getWords() == null ? 0 : t.getWords().length();
        if (piece instanceof DisplayPiece d) return d.getWords() == null ? 0 : d.getWords().length();
        return 0;
    }
}

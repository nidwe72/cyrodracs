package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.format.Format;
import sciens.cyrodracs.renderer.format.FormatOptions;
import sciens.cyrodracs.renderer.format.ValueFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Currency;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Renders a renderer tree for one record (renderables.md RN1, RN2.9, RN4,
 * RN7.2, RN8; step 1a, phase 1a-3): tree + record → {@link RenderResult}
 * (the {@link Filled} tree and its plain string).
 *
 * <ul>
 *   <li>Values are read by path through {@link PathValues} (a NULL on the
 *       way gives NULL; a name the record does not have throws, as
 *       {@code LabelRenderer} does for a typo) and formatted by
 *       {@link ValueFormatter} (RN2.7) in the reader's locale.</li>
 *   <li>Inline pieces (Text, Field, Range, Literal, OptionalGroup) join into
 *       one text run (RN2.1, RN2.9), also across an optional group. A block
 *       (from step 1b) ends the run: a display leaf (Badge, Chip, StatusDot,
 *       phase 1b-1) becomes a filled node with its tone and its words as one
 *       run; it is not drawn when its words are empty (RN2.8). A block that
 *       is not drawn leaves no trace. A Box (phase 1b-2) is a block with its
 *       own runs and its layout's settings ({@code layout}); Stretch and
 *       Spacing are spacer blocks; a block's {@link LayoutHints} travel as
 *       its value {@code hints}. The root carries its layout too (the
 *       default HBoxLayout when none is stored).</li>
 *   <li>A piece whose visibility rule (RN3.1, RN3.2) does not hold is left
 *       out: the path form, and since phase 1b-5 the expression form (a
 *       BOOLEAN_VALUE expression run in the {@link RendererPool} on the row's
 *       isolated copy; a failure gives an error piece in place of the piece).
 *       A rule with no way or both ways is not evaluated, and the piece
 *       shows; the checker reports such rules ({@link RendererChecks}).</li>
 *   <li>An {@link Injectable} (phase 1b-5, RN6) is spliced: the pieces its
 *       expression returns, run in the {@link RendererPool} under the
 *       watchdog on an isolated copy of the row ({@link IsolatedCopies}),
 *       stand in its place. A hidden Injectable does not run. A failure (an
 *       exception, an overrun, the budget, the exhausted pool, a refused
 *       return, a block inside an optional group) gives an error piece and a
 *       log line, never a failed render. Needs
 *       {@link #withInjectables(InjectableSupport)}.</li>
 *   <li>An optional group (RN2.3) disappears when none of its value pieces
 *       gives words (Field and Range: a non-empty text; a Text: at least one
 *       placeholder with words; a nested group: shown with a value). A group
 *       without value pieces is decided by its own rule alone.</li>
 *   <li>Context (RN4): {@link RenderContext#CELL} keeps one line (line breaks
 *       in a run become one blank); {@link RenderContext#PLAIN} and
 *       {@link RenderContext#PAGE} keep the text as the pieces give it.</li>
 *   <li>A {@link Ref} (phase 1b-3, RN2.4, RN2.9) is spliced: the target
 *       renderer's children, rendered for the record at the Ref's path, stand
 *       in its place (inline pieces join the outer run, blocks stay blocks;
 *       the target root's layout has no effect). A NULL reference gives
 *       nothing. Blocks from a Ref carry the record's entity type and id
 *       ({@link Filled.Origin}, server side only, RN8). The target renderer
 *       is found by its code through the lookup given with
 *       {@link #withRenderers(Function)}. Cycle guard (RN12): a chain deeper
 *       than {@link #MAX_REF_DEPTH}, or a (renderer, record) pair met again
 *       along the current Ref path, gives an error piece and a log line, as
 *       does a renderer the lookup does not know.</li>
 *   <li>An {@link Each} (phase 1b-4, RN2.4) is a block: its items (a reverse
 *       path's children from {@link RelatedChildren}, or a list path's
 *       collection) are drawn by the item renderer, its children spliced per
 *       item as in a Ref, under the same cycle guard; shown as chips (placed
 *       by the Each's layout) or as one text run joined with its separator;
 *       at most {@code max} items, then the more words ({@code +2 more}); no
 *       item drawn: the empty slot ({@link EachEmpty}) or nothing. Its plain
 *       string joins the items with the separator (RN7.2).</li>
 *   <li>A visibility rule on a reverse path holds when the parent has
 *       children ("has items", RN3.2), read from {@link RelatedChildren}; a
 *       reverse path whose children were not collected (a single
 *       {@link #render} without {@link #renderAll}) gives an error piece in
 *       place of the piece and a log line, never a query.</li>
 *   <li>Step 2a (phase R2A, RN14): a {@link GridLayout} makes every child a
 *       {@code cell} node (row, column, span; runs cut, a hidden child closes
 *       the gap, a Ref is one cell); a {@link Group} and an {@link Alert} send
 *       their slots in context page and melt in cell and plain (content
 *       only, an Alert keeps its tone); an Alert whose content draws nothing
 *       leaves no trace; a {@link Separator} tidies itself (start, end,
 *       doubled) and is dropped outside page.</li>
 * </ul>
 *
 * <p>Many records ({@link #renderAll}): the collect phase
 * ({@link RenderCollector}, RN6.4) loads what the Refs and dotted paths of
 * all records need, batched by type, before any record is filled; filling
 * then runs no query.
 *
 * <p><b>Trace</b> ({@link #withTrace(boolean)}, phase 1b-7, for the tree
 * editor's preview of 1b-6, P131 A): every part of the filled tree names the
 * pieces of the rendered renderer that gave it, as the value {@code pieces}
 * (their codes from the root down: {@code ["header", "since", "sinceYear"]}).
 * Text runs are then always sent as {@code run} nodes, one span per piece
 * ({@code {"text": "1920", "role": "caption", "pieces": ["header", "since",
 * "sinceYear"]}}); a block or slot node carries its own path (with its own
 * code), a {@code row} or {@code cell} node the path of the child it holds.
 * What a Ref, an Each's item or a Java piece brings is named by the Ref, the
 * Each or the Java piece (the target renderer's codes are not added, they
 * may repeat the outer ones). A piece that draws nothing for the record
 * appears in no {@code pieces} list. Without trace the tree is unchanged.
 *
 * <p>Used by the render query ({@code RenderQueryService}, GraphQL
 * {@code render} and {@code renderList}, phase 1b-7: the demo's renderer
 * playground, the editor's preview); the places keep their templates until
 * the switch (RN11, 1b-8). The Spring bean ({@code RenderServiceConfig}) has
 * the live configuration's renderers and expressions and the renderer pool.
 */
public final class RenderService {

    /** The app's default currency for money without a currency (RN2.7) until a setting exists. */
    public static final String DEFAULT_CURRENCY = "EUR";

    /** The Ref depth limit of the runtime cycle guard (renderables.md RN12): at most six nested Refs. */
    public static final int MAX_REF_DEPTH = 6;

    private static final Logger log = LoggerFactory.getLogger(RenderService.class);
    private static final Pattern LINE_BREAKS = Pattern.compile("\\R+");

    private final Currency defaultCurrency;
    private final Function<String, EntityRenderer> renderers;
    private final InjectableSupport injectables;
    /** Name the pieces behind every part of the tree (the editor's preview, phase 1b-7). */
    private final boolean trace;

    /** A service with {@link #DEFAULT_CURRENCY}. */
    public RenderService() {
        this(DEFAULT_CURRENCY);
    }

    /** A service with the app's default currency (ISO 4217 code). */
    public RenderService(String defaultCurrency) {
        this(Currency.getInstance(defaultCurrency), null, null, false);
    }

    private RenderService(Currency defaultCurrency, Function<String, EntityRenderer> renderers,
                          InjectableSupport injectables, boolean trace) {
        this.defaultCurrency = defaultCurrency;
        this.renderers = renderers;
        this.injectables = injectables;
        this.trace = trace;
    }

    /**
     * This service with a lookup of renderers by code, for the targets of
     * Refs (RN2.4): usually {@code config.getEntityRenderers()::get}. Without
     * one a Ref gives an error piece.
     */
    public RenderService withRenderers(Function<String, EntityRenderer> renderers) {
        return new RenderService(defaultCurrency, renderers, injectables, trace);
    }

    /**
     * This service with what Java pieces and expression rules need (phase
     * 1b-5): the renderer pool, the expression runner and the expressions by
     * code. Without it an {@link Injectable} and a rule in the expression
     * form give an error piece ("no renderer pool").
     */
    public RenderService withInjectables(InjectableSupport injectables) {
        return new RenderService(defaultCurrency, renderers, injectables, trace);
    }

    /**
     * This service with the trace on or off (phase 1b-7, see the class
     * comment): every part of the filled tree names the pieces that gave it
     * ({@code pieces}), for the tree editor's preview, which outlines the
     * selected piece (P131 A). The plain string is the same either way.
     */
    public RenderService withTrace(boolean trace) {
        return new RenderService(defaultCurrency, renderers, injectables, trace);
    }

    /** True when the trace is on ({@link #withTrace(boolean)}). */
    public boolean isTrace() {
        return trace;
    }

    /** A coordinator for one render call, or null without injectable support. */
    private InjectableRuns newRuns(RenderContext context, Locale locale) {
        return injectables == null ? null : new InjectableRuns(injectables, context, locale, defaultCurrency);
    }

    /** The lookup of Ref targets, or null. */
    public Function<String, EntityRenderer> renderers() {
        return renderers;
    }

    /**
     * Renders many records with one renderer in two phases (RN6.4): first the
     * collect phase loads, through the loader, what the Refs and dotted paths
     * of all records need (batched by entity type, see
     * {@link RenderCollector}); then every record is filled, without a query.
     *
     * @param loader the record loader ({@link JpaRecordLoader} in the
     *               backend; {@link RenderCollector.RecordLoader#IN_MEMORY}
     *               for records that are all in memory)
     * @return one result per record, in the records' order
     */
    public List<RenderResult> renderAll(EntityRenderer renderer, Collection<?> records, RenderContext context,
                                        Locale locale, RenderCollector.RecordLoader loader) {
        RenderContext ctx = context == null ? RenderContext.PLAIN : context;
        InjectableRuns runs = newRuns(ctx, locale);
        RenderCollector collector = new RenderCollector(renderers, loader, runs);
        collector.collect(renderer, records);
        List<RenderResult> out = new ArrayList<>(records.size());
        for (Object record : records) out.add(render(renderer, record, ctx, locale, collector.children(), runs));
        return out;
    }

    /** Renders in the JVM's default format locale (no reader locale exists before T1). */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context) {
        return render(renderer, record, context, Locale.getDefault(Locale.Category.FORMAT));
    }

    /**
     * Renders the renderer's tree for the record in the reader's locale,
     * without collected children: an Each or a rule on a reverse path gives an
     * error piece (use {@link #renderAll}, or the variant with
     * {@link RelatedChildren}).
     */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context, Locale locale) {
        return render(renderer, record, context, locale, null);
    }

    /**
     * Renders the renderer's tree for the record with the children of reverse
     * paths that a collect phase loaded ({@link RenderCollector#children()},
     * RN6.4); null: none collected.
     */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context, Locale locale,
                               RelatedChildren related) {
        RenderContext ctx = context == null ? RenderContext.PLAIN : context;
        return render(renderer, record, ctx, locale, related, newRuns(ctx, locale));
    }

    /**
     * Renders one piece of a form for its record (renderables.md RN10, RN15.4;
     * phase 3-6): the piece alone as the child of a renderer of the form's
     * entity type, coded as the piece, in context page, with the collect phase
     * of {@link #renderAll} (an Each, a dotted path). The piece's own
     * visibility rule is the form's to decide (the form evaluates it as it
     * evaluates its input fields' rules), so it is not run here; the rules of
     * the pieces inside it are.
     */
    public RenderResult renderFormPiece(IPiece piece, String entityType, Object record, Locale locale,
                                        RenderCollector.RecordLoader loader) {
        EntityRenderer renderer = new EntityRenderer();
        renderer.setCode(piece.getCode());
        renderer.setEntityType(entityType);
        renderer.setLayout(new VBoxLayout());
        renderer.getChildren().add(piece);
        InjectableRuns runs = newRuns(RenderContext.PAGE, locale);
        RenderCollector collector = new RenderCollector(renderers, loader, runs);
        collector.collect(renderer, List.of(record));
        return render(renderer, record, RenderContext.PAGE, locale, collector.children(), runs, piece);
    }

    /** One record of a call; {@code runs} is the call's coordinator of Java pieces and rules (null: none). */
    private RenderResult render(EntityRenderer renderer, Object record, RenderContext ctx, Locale locale,
                                RelatedChildren related, InjectableRuns runs) {
        return render(renderer, record, ctx, locale, related, runs, null);
    }

    /** As above; {@code ruleDecided}: a piece whose own rule the caller has decided (a form's piece), or null. */
    private RenderResult render(EntityRenderer renderer, Object record, RenderContext ctx, Locale locale,
                                RelatedChildren related, InjectableRuns runs, IPiece ruleDecided) {
        Pass pass = new Pass(renderer, record, ctx, new ValueFormatter(locale), 0,
                Set.of(visitKey(renderer, record)), related, record, runs, trace ? new Trace() : null);
        pass.decided = ruleDecided;
        List<Object> children = pass.children(renderer.getChildren(), renderer.layoutOrDefault());
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("layout", renderer.layoutOrDefault().toJson());
        Filled filled = new Filled("EntityRenderer", renderer.getCode(), values, children);
        String plain = filled.plain();
        filled = (Filled) fillAlt(filled, plain); // an Image's default alt text: the record's plain string (P99 A)
        return new RenderResult(plain, filled, ctx);
    }

    /** The kind name of a piece: its {@link ConfigKind} code (RN1.1: the same name in config, server and web). */
    static String kindOf(IPiece piece) {
        ConfigKind kind = piece.getClass().getAnnotation(ConfigKind.class);
        return kind != null ? kind.value() : piece.getClass().getSimpleName();
    }

    /** A list path's value as a list (a collection or an array); NULL and anything else: empty. */
    static List<?> asList(Object value) {
        if (value instanceof List<?> l) return l;
        if (value instanceof Collection<?> c) return new ArrayList<>(c);
        if (value != null && value.getClass().isArray()) {
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < java.lang.reflect.Array.getLength(value); i++) out.add(java.lang.reflect.Array.get(value, i));
            return out;
        }
        return List.of();
    }

    /** A reverse path whose children the fill phase needs but no collect phase loaded (RN6.4: no query while filling). */
    private static final class NotCollected extends RuntimeException {
        NotCollected(ReversePath path) {
            super("the children of the reverse path '" + path + "' were not collected (render many records with"
                    + " renderAll, which runs the collect phase)", null, false, false);
        }
    }

    /**
     * An expression rule (phase 1b-5) that could not give an answer: the piece
     * gives an error piece in its place (neither shown nor silently hidden).
     */
    private static final class RuleFailed extends RuntimeException {
        final String shown;

        RuleFailed(String message, String shown) {
            super(message, null, false, false);
            this.shown = shown;
        }
    }

    /** The key of the runtime cycle guard (RN12): the renderer and the record, by its id where it has one. */
    static String visitKey(EntityRenderer renderer, Object record) {
        return renderer.getCode() + "#" + RecordKeys.keyOf(record);
    }

    /**
     * The filled parts of a container being built: the finished parts (text
     * runs and blocks) and the open text run, and whether a value piece gave
     * words or a spliced piece gave something (for optional groups, P35 A).
     */
    private final class Sink {
        final List<Object> parts = new ArrayList<>();
        /** The open text run: spans of one resolved role each, neighbours of the same role merged (P84 A). */
        final List<Span> run = new ArrayList<>();
        boolean valueShown;
        final RenderContext ctx;
        /** The parts are inside an optional group: a block that a Java piece returns there is refused (P56 A). */
        final boolean inGroup;
        /** The role of word pieces without one of their own: the slot's default (RN14.7; phase R2B). */
        final TextRole slotRole;
        /** The call's trace (phase 1b-7), or null when it is off. */
        final Trace trace;

        Sink(RenderContext ctx, Trace trace) {
            this(ctx, false, TextRole.body, trace);
        }

        Sink(RenderContext ctx, boolean inGroup, TextRole slotRole, Trace trace) {
            this.ctx = ctx;
            this.inGroup = inGroup;
            this.slotRole = slotRole == null ? TextRole.body : slotRole;
            this.trace = trace;
        }

        /** An inner sink with this one's group flag and slot role (an optional group, a Ref's or Java piece's splice). */
        Sink inner(boolean group) {
            return new Sink(ctx, group || inGroup, slotRole, trace);
        }

        void text(String words, TextRole role) {
            text(words, role, trace == null ? null : trace.path());
        }

        /** Words in a role, given by the pieces {@code pieces} (the trace; null when it is off). */
        void text(String words, TextRole role, List<String> pieces) {
            if (words.isEmpty()) return;
            Span last = run.isEmpty() ? null : run.get(run.size() - 1);
            if (last == null || last.role != role || !Objects.equals(last.pieces, pieces)) {
                last = new Span(role, pieces);
                run.add(last);
            }
            last.text.append(words);
        }

        void value(String words, TextRole role) {
            text(words, role);
            if (!words.isEmpty()) valueShown = true;
        }

        boolean runIsEmpty() {
            return run.stream().allMatch(sp -> sp.text.isEmpty());
        }

        /** A block ends the open run (RN2.9). With the trace on it names its pieces, unless it already does. */
        void block(Filled block) {
            flushRun();
            parts.add(trace == null ? block : trace.mark(block));
        }

        /**
         * The open run as a part: a plain string when every span is body (as in
         * step 1a, no tree for a plain run), else a {@code run} node with its
         * spans (P84 A, RN8). In a cell each span is one line. With the trace
         * on always a {@code run} node, each span with its {@code pieces}.
         */
        private void flushRun() {
            List<Map<String, Object>> spans = new ArrayList<>();
            StringBuilder all = new StringBuilder();
            boolean roles = false;
            Span previous = null;
            for (Span sp : run) {
                String text = oneLineInCell(ctx, sp.text.toString());
                if (text.isEmpty()) continue;
                all.append(text);
                if (sp.role != TextRole.body) roles = true;
                if (previous != null && previous.role == sp.role && Objects.equals(previous.pieces, sp.pieces)
                        && !spans.isEmpty()) {
                    Map<String, Object> last = spans.get(spans.size() - 1);
                    last.put("text", last.get("text") + text);
                } else {
                    Map<String, Object> span = new LinkedHashMap<>();
                    span.put("text", text);
                    if (sp.role != TextRole.body) span.put("role", sp.role.name());
                    if (sp.pieces != null) span.put(Trace.KEY, sp.pieces);
                    spans.add(span);
                }
                previous = sp;
            }
            run.clear();
            if (all.isEmpty()) return;
            parts.add(roles || trace != null ? Filled.run(spans) : all.toString());
        }

        List<Object> finish() {
            flushRun();
            return parts;
        }

        /** The plain string of what this sink holds so far (its parts and its open run): an Image's default alt text (P99 A). */
        String plainSoFar() {
            List<Object> all = new ArrayList<>(parts);
            StringBuilder open = new StringBuilder();
            for (Span sp : run) open.append(sp.text);
            all.add(open.toString());
            return new Filled("scope", null, Map.of(), all).plain();
        }

        /**
         * Adds the parts of an inner sink as if they stood here: its text joins
         * this run, its blocks end it (an optional group that is shown, a Ref's
         * splice). Blocks get the origin when one is given (RN8). A run node of
         * the inner sink joins this run with its spans' roles.
         */
        void merge(Sink inner, Filled.Origin origin) {
            for (Object part : inner.parts) {
                if (part instanceof Filled f && f.isRun()) {
                    for (Object o : (List<?>) f.getValues().get("spans")) {
                        Map<?, ?> span = (Map<?, ?>) o;
                        Object role = span.get("role");
                        TextRole r = role == null ? TextRole.body : TextRole.valueOf((String) role);
                        if (trace != null && span.get(Trace.KEY) instanceof List<?> pieces) {
                            text((String) span.get("text"), r, pieces.stream().map(String::valueOf).toList());
                        } else {
                            text((String) span.get("text"), r);
                        }
                    }
                } else if (part instanceof Filled f) {
                    block(f.withOrigin(origin));
                } else {
                    text((String) part, TextRole.body);
                }
            }
            for (Span sp : inner.run) text(sp.text.toString(), sp.role, sp.pieces);
            if (inner.valueShown) valueShown = true;
        }
    }

    /** A piece of the open run in one resolved role (RN14.7; phase R2B), given by {@code pieces} (the trace, else null). */
    private static final class Span {
        final StringBuilder text = new StringBuilder();
        final TextRole role;
        final List<String> pieces;

        Span(TextRole role, List<String> pieces) {
            this.role = role;
            this.pieces = pieces;
        }
    }

    /**
     * The trace of one render call (phase 1b-7, see the class comment): the
     * codes of the rendered renderer's pieces from the root down to the piece
     * being filled. Only pieces of the rendered renderer count: inside a
     * Ref's target, an Each's item or what a Java piece returns the path
     * stays at the Ref, the Each or the Java piece ({@link #freeze()}).
     */
    static final class Trace {
        /** The value that names the pieces behind a part. */
        static final String KEY = "pieces";

        private final List<String> path = new ArrayList<>();
        private int frozen;

        /** The current path (a copy). */
        List<String> path() {
            return List.copyOf(path);
        }

        /** Enters a piece or slot of the rendered renderer; false when nothing was entered (frozen, no code). */
        boolean enter(String code) {
            if (frozen > 0 || code == null) return false;
            path.add(code);
            return true;
        }

        void leave(boolean entered) {
            if (entered) path.remove(path.size() - 1);
        }

        /** Inside a splice the path stays where it is. */
        void freeze() {
            frozen++;
        }

        void thaw() {
            frozen--;
        }

        /** The node with the current path as its {@code pieces}, unless it already names its pieces. */
        Filled mark(Filled node) {
            return node.getValues().containsKey(KEY) ? node : node.withValue(KEY, path());
        }

        /** The node with the given path. */
        static Filled mark(Filled node, List<String> pieces) {
            return node.withValue(KEY, pieces);
        }
    }

    /** The transport kind of a grid cell (RN8; phase R2A): not a configured kind, so lower case. */
    public static final String CELL_KIND = "cell";

    /** A child of a grid before it is placed: the parts of one cell. */
    private record GridItem(List<Object> parts, IPiece piece) {}

    /** The transport kind of a form row (RN8, RN14.3; phase R2B): not a configured kind, so lower case. */
    public static final String ROW_KIND = "row";

    /** A row of an Each shown as a table (phase 3-8): its cells, with the item's origin. */
    public static final String TABLE_ROW_KIND = "tableRow";

    /** A cell of an Each's table row (phase 3-8): what the column draws for the item ({@code column}: its code). */
    public static final String TABLE_CELL_KIND = "tableCell";

    /** A child of a FormLayout before tidying: its parts, its hints and whether it draws nothing. */
    private record FormItem(List<Object> parts, ILayoutHints hints, boolean empty, IPiece piece) {}

    /**
     * Applies {@code f} to every node of a part's tree, bottom-up (children
     * first); text runs stay as they are.
     */
    static Object mapTree(Object part, java.util.function.UnaryOperator<Filled> f) {
        if (!(part instanceof Filled node)) return part;
        if (node.getChildren().stream().anyMatch(c -> c instanceof Filled)) {
            List<Object> children = new ArrayList<>(node.getChildren().size());
            for (Object c : node.getChildren()) children.add(mapTree(c, f));
            node = node.withChildren(children);
        }
        return f.apply(node);
    }

    /**
     * Fills the alt text of the Images below a part that have none (Open
     * P99, built as A provisionally; phase R2B): the plain string of the
     * record they were drawn for. That string never holds such an Image
     * (an Image gives plain text only with its own alt text), so no loop.
     */
    static Object fillAlt(Object part, String plain) {
        return mapTree(part, n -> "Image".equals(n.getKind()) && !n.getValues().containsKey("alt")
                ? n.withValue("alt", plain) : n);
    }

    /** True for a filled Separator (RN14.5). */
    static boolean isSeparator(Object part) {
        return part instanceof Filled f && "Separator".equals(f.getKind());
    }

    /** A line break in a cell becomes one blank (RN4: a cell is one line). */
    private static String oneLineInCell(RenderContext ctx, String text) {
        return ctx == RenderContext.CELL ? LINE_BREAKS.matcher(text).replaceAll(" ") : text;
    }

    /**
     * One render call for one record: the renderer, the record, the context
     * and the formatter, and for the cycle guard (RN12) the Ref depth and the
     * (renderer, record) pairs visited along the current Ref path.
     */
    private final class Pass {
        final EntityRenderer renderer;
        final Object record;
        final RenderContext ctx;
        final ValueFormatter formatter;
        final int depth;
        final Set<String> visited;
        final RelatedChildren related;
        /** The row the call renders (for the isolated copy of Java pieces and rules, one per row, P51 A). */
        final Object row;
        /** The call's coordinator of Java pieces and expression rules; null: none. */
        final InjectableRuns runs;
        /** A piece whose rule a form row has just found to hold (so it is not run twice); null: none. */
        private IPiece shownAlready;
        /** A form's piece whose own rule the form has decided (phase 3-6, {@link #renderFormPiece}); null: none. */
        IPiece decided;
        /** The call's trace (phase 1b-7); null when it is off. */
        final Trace trace;

        Pass(EntityRenderer renderer, Object record, RenderContext ctx, ValueFormatter formatter, int depth,
             Set<String> visited, RelatedChildren related, Object row, InjectableRuns runs, Trace trace) {
            this.renderer = renderer;
            this.record = record;
            this.ctx = ctx;
            this.formatter = formatter;
            this.depth = depth;
            this.visited = visited;
            this.related = related;
            this.row = row;
            this.runs = runs;
            this.trace = trace;
        }

        /** Enters a piece or slot in the trace: only the rendered renderer's own (depth 0). */
        private boolean enter(String code) {
            return trace != null && depth == 0 && trace.enter(code);
        }

        private void leave(boolean entered) {
            if (entered) trace.leave(true);
        }

        /** A row or cell node holding the child {@code piece}: its path with the child's code (the trace). */
        private Filled markHolder(Filled holder, IPiece piece) {
            if (trace == null) return holder;
            boolean entered = enter(piece == null ? null : piece.getCode());
            try {
                return Trace.mark(holder, trace.path());
            } finally {
                leave(entered);
            }
        }

        /** The same pass one level deeper, for a Ref's target or an Each's item (RN12). */
        Pass deeper(EntityRenderer next, Object target, String key) {
            Set<String> path = new HashSet<>(visited);
            path.add(key);
            return new Pass(next, target, ctx, formatter, depth + 1, Set.copyOf(path), related, row, runs, trace);
        }

        /** The children of a reverse path for a record, as collected (RN6.4); never a query. */
        List<Object> childrenOf(ReversePath path, Object parent) {
            if (related == null || !related.has(path, parent)) throw new NotCollected(path);
            return related.get(path, parent);
        }

        /**
         * RN3.1: the path form, and since phase 1b-5 the expression form (a
         * BOOLEAN_VALUE expression run in the renderer pool on the row's
         * isolated copy; a failure throws {@link RuleFailed}, which gives an
         * error piece). A rule on a reverse path holds when the record has
         * children (RN3.2, "has items"; phase 1b-4). A rule with no way or
         * both ways is not evaluated (the piece shows; the checker reports it).
         */
        boolean visible(IPiece piece, Object on) {
            if (piece == shownAlready && on == record) return true; // a form row asked first (one run per rule)
            if (piece == decided && on == record) return true; // the form decided the rule (phase 3-6)
            if (!(piece instanceof AbstractPiece a) || a.getVisibilityRule() == null) return true;
            VisibilityRule rule = a.getVisibilityRule();
            if (rule.way() == VisibilityRule.Way.EXPRESSION) {
                if (runs == null) {
                    throw new RuleFailed("the expression rule '" + rule.getCode() + "' needs the renderer pool"
                            + " (RenderService.withInjectables)", "no renderer pool");
                }
                InjectableRuns.Outcome o = runs.rule(rule, renderer, piece, on, row);
                if (!o.ok()) throw new RuleFailed(o.message(), o.shown());
                return o.holds();
            }
            if (rule.way() != VisibilityRule.Way.PATH) return true;
            return pathRuleHolds(rule, on, related);
        }

        /**
         * The filled children of a container placed by {@code layout} (RN2.9):
         * neighbouring inline pieces join into one text run; a block ends the
         * run before it, and the inline pieces after it start a new one. A
         * block that is not drawn (hidden, empty words) leaves no trace: the run
         * goes on across it. A Ref is replaced by what it returns. Separators
         * tidy themselves afterwards (RN14.5). Under a {@link GridLayout} every
         * child is its own cell (phase R2A, RN14.3).
         */
        List<Object> children(List<? extends IPiece> pieces, ILayout layout) {
            return children(pieces, layout, TextRole.body);
        }

        /** As {@link #children(List, ILayout)} with the slot's default text role (RN14.7; phase R2B). */
        List<Object> children(List<? extends IPiece> pieces, ILayout layout, TextRole slotRole) {
            if (layout instanceof GridLayout grid) return grid(pieces, grid, slotRole);
            if (layout instanceof FormLayout) return form(pieces, slotRole);
            Sink sink = new Sink(ctx, false, slotRole, trace);
            addAll(pieces, sink);
            return tidy(sink.finish(), layout);
        }

        /**
         * A read-only FormLayout's rows (RN14.3, P78 A, P87 A, P88 A, P89 A;
         * phase R2B): every child is its own {@code row} node, so rows cut text
         * runs. A row follows only its visibility rule: a child hidden by its
         * rule gives no row. A child that draws nothing (no parts; or a value
         * piece, a Text with placeholders included, that gave no words) gives
         * an empty row: in context page {@code "empty": true} (the browser
         * draws "–"), in cell and plain no row (P89 A, duck 15). The child's
         * own empty look wins (an Each's empty slot is drawn). A Ref or an
         * Injectable is one row with everything it returns (P88 A). The row
         * carries the hint {@code label}, or {@code spanBothColumns} (no
         * label). Separators tidy among the rows and take the whole row. A row's
         * plain string is {@code label: value} (its value only without a
         * label); empty rows give nothing (RN7.2).
         */
        private List<Object> form(List<? extends IPiece> pieces, TextRole slotRole) {
            List<Object> items = new ArrayList<>();
            if (pieces != null) {
                for (IPiece piece : pieces) {
                    boolean shown = true;
                    boolean asked = false;
                    try {
                        shown = visible(piece, record);
                        asked = true;
                    } catch (NotCollected | RuleFailed e) {
                        // add() below asks again and gives the error piece in the row
                    }
                    if (!shown) continue; // the rule hides the row with its label (RN14.3)
                    Sink sink = new Sink(ctx, false, slotRole, trace);
                    shownAlready = asked ? piece : null;
                    try {
                        add(piece, sink);
                    } finally {
                        shownAlready = null;
                    }
                    List<Object> parts = sink.finish();
                    if (parts.size() == 1 && isSeparator(parts.get(0))) {
                        items.add(parts.get(0)); // tidied among the rows below
                        continue;
                    }
                    parts = tidy(parts, null);
                    boolean empty = parts.stream().allMatch(Filled::isSpacer)
                            || (isValuePiece(piece) && !sink.valueShown);
                    if (empty && ctx != RenderContext.PAGE) continue; // a cell and plain text drop empty rows
                    items.add(new FormItem(empty ? List.of() : parts,
                            piece instanceof AbstractPiece a ? a.getHints() : null, empty, piece));
                }
            }
            boolean[] keep = keep(items);
            List<Object> rows = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                if (!keep[i]) continue;
                Object item = items.get(i);
                Map<String, Object> values = new LinkedHashMap<>();
                if (isSeparator(item)) {
                    values.put("spanBothColumns", true);
                    Filled separator = ((Filled) item).withValue("direction", "horizontal");
                    Filled row = Filled.withOwnPlain(ROW_KIND, null, values, List.of(separator), "");
                    rows.add(trace == null ? row : Trace.mark(row, pieces(separator)));
                    continue;
                }
                FormItem row = (FormItem) item;
                boolean both = row.hints() != null && Boolean.TRUE.equals(row.hints().getSpanBothColumns());
                String label = both || row.hints() == null ? null : row.hints().getLabel();
                if (label != null && !label.isBlank()) values.put("label", label);
                else label = null;
                if (both) values.put("spanBothColumns", true);
                if (row.empty()) values.put("empty", true);
                String value = new Filled("value", null, Map.of(), row.parts()).plain();
                String plain = row.empty() || value.isEmpty() ? "" : label == null ? value : label + ": " + value;
                rows.add(markHolder(Filled.withOwnPlain(ROW_KIND, null, values, row.parts(), plain), row.piece()));
            }
            return rows;
        }

        /**
         * A grid's cells (RN14.3, P75 A, P88 A; phase R2A): every child is its
         * own cell, so cells cut text runs (a word piece, a Ref with all it
         * returns, an optional group: one cell each). A child that draws nothing
         * gives no cell and the next one moves up (no hole). Separators tidy
         * among the cells (RN14.5) and span a whole row. The cells fill the grid
         * row by row in position order; a span that does not fit into the rest
         * of the row starts a new row; a span wider than the grid is cut to its
         * columns (checker {@code GRID_SPAN_TOO_WIDE}). Each cell is a
         * {@code cell} node with {@code row}, {@code column} and {@code span}
         * (and the hint {@code alignment} when set).
         */
        private List<Object> grid(List<? extends IPiece> pieces, GridLayout grid, TextRole slotRole) {
            int columns = grid.columnsOrOne();
            List<Object> items = new ArrayList<>();
            List<ILayoutHints> hintsOf = new ArrayList<>();
            if (pieces != null) {
                for (IPiece piece : pieces) {
                    Sink sink = new Sink(ctx, false, slotRole, trace);
                    add(piece, sink);
                    List<Object> parts = sink.finish();
                    if (parts.size() == 1 && isSeparator(parts.get(0))) {
                        items.add(parts.get(0)); // tidied among the cells below
                    } else {
                        parts = tidy(parts, null); // separators a Ref brought into its cell
                        if (parts.isEmpty()) continue; // closes the gap (RN14.3)
                        items.add(new GridItem(parts, piece));
                    }
                    hintsOf.add(piece instanceof AbstractPiece a ? a.getHints() : null);
                }
            }
            // separators among the cells: as in any container (RN14.5); kept ones span the row
            boolean[] keep = keep(items);
            List<Object> cells = new ArrayList<>();
            int row = 0;
            int column = 0;
            for (int i = 0; i < items.size(); i++) {
                if (!keep[i]) continue;
                Object item = items.get(i);
                ILayoutHints hints = hintsOf.get(i);
                boolean separator = isSeparator(item);
                if (separator) item = ((Filled) item).withValue("direction", "horizontal");
                int span = separator ? columns
                        : hints == null || hints.getColumnSpan() == null || hints.getColumnSpan() < 1 ? 1
                        : Math.min(hints.getColumnSpan(), columns);
                if (column > 0 && column + span > columns) {
                    row++;
                    column = 0;
                }
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("row", row);
                values.put("column", column);
                values.put("span", span);
                if (!separator && hints != null && hints.getAlignment() != null) {
                    values.put("alignment", hints.getAlignment().name());
                }
                List<Object> parts = separator ? List.of(item) : ((GridItem) item).parts();
                Filled cell = new Filled(CELL_KIND, null, values, parts);
                if (trace != null) {
                    cell = separator ? Trace.mark(cell, pieces((Filled) item)) : markHolder(cell, ((GridItem) item).piece());
                }
                cells.add(cell);
                column += span;
                if (column >= columns) {
                    row++;
                    column = 0;
                }
            }
            return cells;
        }

        void addAll(List<? extends IPiece> pieces, Sink sink) {
            if (pieces == null) return;
            for (IPiece piece : pieces) add(piece, sink);
        }

        void add(IPiece piece, Sink sink) {
            boolean entered = enter(piece.getCode());
            try {
                addPiece(piece, sink);
            } catch (NotCollected e) {
                errorIn(sink, error(piece, e.getMessage(), "children not collected"));
            } catch (RuleFailed e) {
                errorIn(sink, error(piece, e.getMessage(), e.shown));
            } finally {
                leave(entered);
            }
        }

        /** The {@code pieces} a node names (the trace), else the current path. */
        private List<String> pieces(Filled node) {
            Object p = node.getValues().get(Trace.KEY);
            return p instanceof List<?> l ? l.stream().map(String::valueOf).toList() : trace.path();
        }

        private void addPiece(IPiece piece, Sink sink) {
            if (piece instanceof sciens.cyrodracs.form.IFormPiece) {
                return; // an input field or a table: a form draws it itself, a renderer never (phase 3-6)
            }
            if (piece instanceof Injectable injectable) {
                injectable(injectable, sink);
            } else if (piece instanceof Ref ref) {
                ref(ref, sink);
            } else if (piece instanceof IInlinePiece inline) {
                inline(inline, sink);
            } else if (piece instanceof IBlockPiece block) {
                Filled filled = block(block);
                if (filled != null) sink.block(filled);
            } else {
                throw unknown(piece);
            }
        }

        String oneLineInCell(String text) {
            return RenderService.oneLineInCell(ctx, text);
        }

        /**
         * A Ref (RN2.4, RN2.9, RN12): its rule on the outer record; the target
         * renderer's children for the record at the path, spliced here; NULL
         * gives nothing; a cycle, the depth limit or an unknown renderer give
         * an error piece and a log line.
         */
        private void ref(Ref ref, Sink sink) {
            if (!visible(ref, record)) return;
            Object target = ref.getPath() == null ? null : PathValues.valueAt(record, ref.getPath());
            if (target == null) return;
            EntityRenderer targetRenderer = renderers == null || ref.getRenderer() == null
                    ? null : renderers.apply(ref.getRenderer());
            if (targetRenderer == null) {
                errorIn(sink, error(ref, "the renderer '" + ref.getRenderer() + "' is not known",
                        "no renderer '" + ref.getRenderer() + "'"));
                return;
            }
            String key = visitKey(targetRenderer, target);
            Filled guard = guard(ref, targetRenderer, key);
            if (guard != null) {
                errorIn(sink, guard);
                return;
            }
            Pass inner = deeper(targetRenderer, target, key);
            Sink spliced = sink.inner(false);
            inner.addAll(targetRenderer.getChildren(), spliced);
            // an Image's default alt text is the plain string of the record it was drawn for (P99 A)
            String scope = spliced.plainSoFar();
            spliced.parts.replaceAll(p -> fillAlt(p, scope));
            // a Ref counts in an optional group by what it returns (P35 A): words of a value piece or a block
            if (!spliced.parts.isEmpty() && spliced.parts.stream().anyMatch(p -> p instanceof Filled)) {
                spliced.valueShown = true;
            }
            // P88 A, RN14.3: under a GridLayout a Ref is one cell holding its spliced result (grid() gives every
            // child its own sink, and the Ref's hints place that cell; phase R2A), under a FormLayout one row (R2B).
            // Box layouts have no cells, so here it splices into the surrounding run.
            sink.merge(spliced, new Filled.Origin(targetRenderer.getEntityType(), RecordKeys.idOf(target)));
        }

        /**
         * A Java piece (RN2.5, RN2.9, RN6; phase 1b-5): its rule on the record
         * first (a hidden Injectable does not run); then the pieces its
         * expression returned (run in the renderer pool on the row's isolated
         * copy, or taken from the collect phase) are rendered here, as if
         * configured in its place: inline pieces join the run, blocks end it.
         * Everything it returns counts as a value (P35 A); a block returned
         * inside an optional group gives an error piece (P56 A). A failed run
         * gives an error piece and a log line; so does a returned piece that
         * cannot be rendered.
         */
        private void injectable(Injectable injectable, Sink sink) {
            if (!visible(injectable, record)) return;
            if (runs == null) {
                errorIn(sink, error(injectable, "Java pieces need the renderer pool (RenderService.withInjectables)",
                        "no renderer pool"));
                return;
            }
            InjectableRuns.Outcome outcome = runs.pieces(injectable, renderer, record, row);
            if (!outcome.ok()) {
                errorIn(sink, error(injectable, outcome.message(), outcome.shown()));
                return;
            }
            Sink spliced = sink.inner(false);
            if (trace != null) trace.freeze(); // what it returns is named by the Java piece
            try {
                addAll(outcome.pieces(), spliced);
            } catch (RuntimeException e) {
                errorIn(sink, error(injectable, "the pieces it returned could not be rendered: " + e.getMessage(),
                        "could not render"));
                return;
            } finally {
                if (trace != null) trace.thaw();
            }
            if (sink.inGroup) {
                for (int i = 0; i < spliced.parts.size(); i++) {
                    if (spliced.parts.get(i) instanceof Filled f && !f.isError()) {
                        spliced.parts.set(i, error(injectable, "it returned the block " + f.getKind() + " '"
                                + f.getCode() + "' inside an optional group, which holds inline pieces only (P56 A)",
                                "block in an optional group"));
                    }
                }
            }
            // an icon from Java is decorative: no plain text (RN14.8, duck 15)
            spliced.parts.replaceAll(p -> mapTree(p, n -> "Icon".equals(n.getKind()) ? n.leftOutOfPlain() : n));
            // everything a Java piece returns counts as a value (P35 A)
            if (!spliced.parts.isEmpty() || !spliced.runIsEmpty()) spliced.valueShown = true;
            sink.merge(spliced, null);
        }

        /** The cycle guard (RN12) for a Ref's target or an Each's item: an error piece, or null when the way is free. */
        private Filled guard(IPiece piece, EntityRenderer next, String key) {
            if (depth + 1 > MAX_REF_DEPTH) {
                return error(piece, "the Ref depth limit (" + MAX_REF_DEPTH + ") is reached at renderer '"
                        + next.getCode() + "' for " + key, "Ref depth limit reached");
            }
            if (visited.contains(key)) {
                return error(piece, "Ref cycle: renderer '" + next.getCode()
                        + "' meets the same record again along this Ref path (" + key + ")", "Ref cycle");
            }
            return null;
        }

        /**
         * An Each (RN2.4, RN2.9, RN7.2; phase 1b-4): its items drawn by the item
         * renderer (its children spliced per item, under the cycle guard), as
         * chips or as one text run; at most max items, then the more words;
         * nothing drawn: the empty slot, else nothing (null).
         */
        private Filled each(Each each) {
            EntityRenderer itemRenderer = renderers == null || each.getRenderer() == null
                    ? null : renderers.apply(each.getRenderer());
            if (itemRenderer == null) {
                return error(each, "the item renderer '" + each.getRenderer() + "' is not known",
                        "no renderer '" + each.getRenderer() + "'");
            }
            ReversePath reverse = ReversePath.parse(each.getPath());
            List<?> items = reverse != null ? childrenOf(reverse, record)
                    : each.getPath() == null ? List.of() : asList(PathValues.valueAt(record, each.getPath()));
            items = sorted(items, itemRenderer);
            if (each.showAsOrDefault() == EachShowAs.table) return table(each, itemRenderer, items);
            String separator = each.separatorOrDefault();
            boolean asText = each.showAsOrDefault() == EachShowAs.text;
            int limit = each.getMax() == null || each.getMax() < 1 ? Integer.MAX_VALUE : each.getMax();
            List<Object> children = new ArrayList<>();
            List<String> plains = new ArrayList<>();
            int drawn = 0;
            int rest = 0;
            for (Object item : items) {
                if (item == null) continue;
                if (drawn >= limit) {
                    rest++;
                    continue;
                }
                String key = visitKey(itemRenderer, item);
                Filled guard = guard(each, itemRenderer, key);
                List<Object> parts;
                if (guard != null) {
                    parts = List.of(guard);
                } else {
                    Sink sink = new Sink(ctx, trace);
                    deeper(itemRenderer, item, key).addAll(itemRenderer.getChildren(), sink);
                    parts = sink.finish();
                }
                if (parts.isEmpty()) continue; // an item that draws nothing leaves no trace
                drawn++;
                Filled.Origin origin = new Filled.Origin(itemRenderer.getEntityType(), RecordKeys.idOf(item));
                String plain = new Filled("item", null, Map.of(), parts).plain();
                parts = parts.stream().map(p -> fillAlt(p, plain)).toList(); // an Image's default alt text (P99 A)
                if (!plain.isEmpty()) plains.add(plain);
                if (!asText) {
                    for (Object p : parts) children.add(p instanceof Filled f ? f.withOrigin(origin) : p);
                }
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("layout", each.layoutOrDefault().toJson());
            hints(each, values);
            if (drawn == 0) {
                Filled empty = emptySlot(each);
                if (empty == null) return null;
                return Filled.withOwnPlain(kindOf(each), each.getCode(), values, List.of(empty), empty.plain());
            }
            if (!asText) children = tidy(children, each.layoutOrDefault());
            String more = rest > 0 ? each.moreWordsFor(rest) : null;
            String plain = String.join(separator, plains) + (more == null ? "" : (plains.isEmpty() ? "" : " ") + more);
            if (asText) children.add(oneLineInCell(plain));
            else if (more != null) children.add(more);
            return Filled.withOwnPlain(kindOf(each), each.getCode(), values, children, oneLineInCell(plain));
        }

        /**
         * An Each shown as a read-only table (renderables.md RN2.8, P28 A, P41
         * A; phase 3-8): a {@code tableRow} per item that draws something (in
         * the item renderer's order, under the cycle guard, at most max), each
         * with a {@code tableCell} per column record (the item's value at the
         * column's key: drawn by the column's renderer when it names one, else
         * as a Field on the key), or one cell with the item renderer's drawing
         * when the Each has no columns. The node carries {@code showAs: table},
         * the {@code columns} (code and header: the stored header, else the
         * key) and {@code more} (the more words) when items were left out;
         * nothing drawn: the empty slot, else nothing. Its plain string joins
         * the rows with the separator (a row's cells with " · ") and ends with
         * the more words. No paging, no editing; in a list cell the row that
         * holds it grows (the browser).
         */
        private Filled table(Each each, EntityRenderer itemRenderer, List<?> items) {
            List<TableColumn> columns = each.getColumns() == null ? List.of() : each.getColumns();
            int limit = each.getMax() == null || each.getMax() < 1 ? Integer.MAX_VALUE : each.getMax();
            List<Object> rows = new ArrayList<>();
            List<String> plains = new ArrayList<>();
            int drawn = 0;
            int rest = 0;
            for (Object item : items) {
                if (item == null) continue;
                if (drawn >= limit) {
                    rest++;
                    continue;
                }
                String key = visitKey(itemRenderer, item);
                Filled guard = guard(each, itemRenderer, key);
                Pass inner = guard == null ? deeper(itemRenderer, item, key) : null;
                List<Object> cells = new ArrayList<>();
                boolean any = false;
                if (columns.isEmpty()) {
                    List<Object> parts = guard != null ? List.of(guard) : inner.drawn(itemRenderer.getChildren());
                    any = !parts.isEmpty();
                    cells.add(new Filled(TABLE_CELL_KIND, null, Map.of(), parts));
                } else {
                    for (TableColumn col : columns) {
                        List<Object> parts = guard != null ? List.of(guard) : inner.column(each, col);
                        if (!parts.isEmpty()) any = true;
                        Map<String, Object> values = new LinkedHashMap<>();
                        if (col.getCode() != null) values.put("column", col.getCode());
                        cells.add(new Filled(TABLE_CELL_KIND, null, values, parts));
                    }
                }
                if (!any) continue; // an item that draws nothing leaves no trace
                drawn++;
                Filled row = new Filled(TABLE_ROW_KIND, null, Map.of(), cells)
                        .withOrigin(new Filled.Origin(itemRenderer.getEntityType(), RecordKeys.idOf(item)));
                String plain = row.plain();
                if (!plain.isEmpty()) plains.add(plain);
                rows.add(row);
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("showAs", EachShowAs.table.name());
            List<Object> heads = new ArrayList<>();
            for (TableColumn col : columns) {
                Map<String, Object> head = new LinkedHashMap<>();
                if (col.getCode() != null) head.put("code", col.getCode());
                String header = col.getHeader() != null && !col.getHeader().isBlank() ? col.getHeader()
                        : col.getKey() != null ? col.getKey() : col.getCode();
                head.put("header", header == null ? "" : header);
                heads.add(head);
            }
            values.put("columns", heads);
            hints(each, values);
            if (drawn == 0) {
                Filled empty = emptySlot(each);
                if (empty == null) return null;
                return Filled.withOwnPlain(kindOf(each), each.getCode(), values, List.of(empty), empty.plain());
            }
            String more = rest > 0 ? each.moreWordsFor(rest) : null;
            if (more != null) values.put("more", more);
            String plain = String.join(each.separatorOrDefault(), plains)
                    + (more == null ? "" : (plains.isEmpty() ? "" : " ") + more);
            return Filled.withOwnPlain(kindOf(each), each.getCode(), values, rows, oneLineInCell(plain));
        }

        /** What {@code pieces} draw on this pass's record (an item renderer's children for one table cell). */
        List<Object> drawn(List<? extends IPiece> pieces) {
            Sink sink = new Sink(ctx, trace);
            addAll(pieces, sink);
            return sink.finish();
        }

        /**
         * One cell of an Each's table (phase 3-8) on this pass's record (the
         * item): with a column renderer the value at the column's key when it
         * is a record, else the item itself, drawn by that renderer (under the
         * cycle guard); without one a Field on the key.
         */
        List<Object> column(Each each, TableColumn col) {
            if (col.getEntityRendererRef() != null) {
                EntityRenderer r = renderers == null ? null : renderers.apply(col.getEntityRendererRef());
                if (r == null) {
                    return List.of(error(each, "the renderer '" + col.getEntityRendererRef() + "' of column '"
                            + col.getCode() + "' is not known", "no renderer '" + col.getEntityRendererRef() + "'"));
                }
                Object value = null;
                if (col.getKey() != null && !col.getKey().isBlank()) {
                    try {
                        value = PathValues.valueAt(record, col.getKey());
                    } catch (RuntimeException e) {
                        value = null;
                    }
                }
                Object target = value != null && RecordKeys.idOf(value) != null ? value : record;
                // the item drawn again by the item renderer: the same pass (no Ref cycle)
                if (target == record && r == renderer) return drawn(r.getChildren());
                String key = visitKey(r, target);
                Filled guard = guard(each, r, key);
                if (guard != null) return List.of(guard);
                return deeper(r, target, key).drawn(r.getChildren());
            }
            if (col.getKey() == null || col.getKey().isBlank()) return List.of();
            Field field = new Field();
            field.setCode(col.getCode());
            field.setPath(col.getKey());
            return drawn(List.of(field));
        }

        /** The Each's empty slot on the Each's own record (P34 A), or null when it has none or it draws nothing. */
        private Filled emptySlot(Each each) {
            EachEmpty slot = each.getEmpty();
            if (slot == null) return null;
            boolean entered = enter(slot.getCode());
            try {
                List<Object> children = children(slot.getChildren(), slot.layoutOrDefault());
                if (children.isEmpty() || children.stream().allMatch(Filled::isSpacer)) return null;
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("layout", slot.layoutOrDefault().toJson());
                Filled node = new Filled("EachEmpty", slot.getCode(), values, children);
                return trace == null ? node : Trace.mark(node, trace.path());
            } finally {
                leave(entered);
            }
        }

        /**
         * The items in the order of the item renderer's sort fields (RN7.1;
         * decided while building 1b-4), NULLs last, else as loaded (by id).
         */
        private List<?> sorted(List<?> items, EntityRenderer itemRenderer) {
            List<SortField> fields = itemRenderer.getSortFields();
            if (fields == null || fields.isEmpty() || items.size() < 2) return items;
            List<Object> out = new ArrayList<>(items);
            Comparator<Object> order = null;
            for (SortField f : fields) {
                if (f.getField() == null) continue;
                Comparator<Object> one = Comparator.comparing(item -> sortValue(item, f.getField()),
                        Comparator.nullsLast(RenderService::compareValues));
                if (f.getDirection() == SortDirection.DESC) {
                    one = Comparator.comparing(item -> sortValue(item, f.getField()),
                            Comparator.nullsLast(((Comparator<Object>) RenderService::compareValues).reversed()));
                }
                order = order == null ? one : order.thenComparing(one);
            }
            if (order != null) out.sort(order);
            return out;
        }

        private Object sortValue(Object item, String path) {
            try {
                return PathValues.valueAt(item, path);
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** An error piece counts as a value, so an optional group around it stays and the marker shows. */
        private void errorIn(Sink sink, Filled error) {
            sink.block(error);
            sink.valueShown = true;
        }

        /** An error piece in place of a piece (RN2.8, RN12) and a log line naming renderer, piece and record. */
        private Filled error(IPiece piece, String logMessage, String shown) {
            log.warn("Renderer '{}', {} '{}', record {}: {}", renderer.getCode(), kindOf(piece), piece.getCode(),
                    RecordKeys.keyOf(record), logMessage);
            return Filled.error(piece.getCode(), shown);
        }

        /** A block's filled node, or null when it is not drawn (RN2.8, RN3). */
        private Filled block(IBlockPiece piece) {
            if (!visible(piece, record)) return null;
            if (piece instanceof Each each) return each(each);
            if (piece instanceof DisplayPiece display) {
                String words = oneLineInCell(displayWords(display));
                if (words.isEmpty()) return null;
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("tone", display.toneOrNeutral().name());
                hints(piece, values);
                return new Filled(kindOf(piece), piece.getCode(), values, List.of(words),
                        display.getInPlain() != InPlain.leftOut);
            }
            if (piece instanceof Group group) return group(group);
            if (piece instanceof Alert alert) return alert(alert);
            if (piece instanceof Icon icon) return icon(icon);
            if (piece instanceof Image image) return image(image);
            if (piece instanceof Separator separator) {
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("spacing", (separator.getSpacing() == null ? SpacingSize.none : separator.getSpacing()).name());
                return new Filled(kindOf(piece), piece.getCode(), values, List.of());
            }
            if (piece instanceof Box box) {
                List<Object> children = children(box.getChildren(), box.layoutOrDefault());
                // a Box that holds nothing but spacers draws nothing (decided while building 1b-2)
                if (children.stream().allMatch(Filled::isSpacer)) return null;
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("layout", box.layoutOrDefault().toJson());
                hints(piece, values);
                return new Filled(kindOf(piece), piece.getCode(), values, children);
            }
            if (piece instanceof Stretch) {
                Map<String, Object> values = new LinkedHashMap<>();
                hints(piece, values);
                return new Filled(kindOf(piece), piece.getCode(), values, List.of());
            }
            if (piece instanceof Spacing spacing) {
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("size", (spacing.getSize() == null ? SpacingSize.medium : spacing.getSize()).name());
                hints(piece, values);
                return new Filled(kindOf(piece), piece.getCode(), values, List.of());
            }
            throw unknown(piece);
        }

        /**
         * An Icon (RN14.1, RN14.8; phase R2B): {@code icon}, {@code size},
         * {@code tone} and {@code alt} when set; a name outside the icon list
         * gives an error piece and a log line. Its plain string is its alt
         * text (none: decorative, nothing).
         */
        private Filled icon(Icon icon) {
            if (!IconNames.isKnown(icon.getIcon())) {
                return error(icon, "the icon '" + icon.getIcon() + "' is not in the framework's icon list",
                        "unknown icon '" + icon.getIcon() + "'");
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("icon", icon.getIcon());
            values.put("size", icon.sizeOrDefault().name());
            if (icon.getTone() != null) values.put("tone", icon.getTone().name());
            String alt = icon.getAlt() == null || icon.getAlt().isBlank() ? null : icon.getAlt();
            if (alt != null) values.put("alt", alt);
            hints(icon, values);
            return Filled.withOwnPlain(kindOf(icon), icon.getCode(), values, List.of(), alt == null ? "" : alt);
        }

        /**
         * An Image (RN14.6; phase R2B): the source's value through the URL
         * check ({@link ImageUrls}): an allowed URL is sent as {@code url}; a
         * refused one is not sent (the browser draws the placeholder) and gives
         * a log line naming renderer, piece and record; an empty source hides
         * the Image ({@code whenEmpty} hide) or keeps its space
         * ({@code "empty": true}). Its plain string is its alt text set by
         * hand, else nothing; the alt text without one is filled in later from
         * the record's plain string (Open P99, built as A provisionally).
         */
        private Filled image(Image image) {
            Object value = image.getSource() == null ? null : PathValues.valueAt(record, image.getSource());
            ImageUrls.Checked checked = ImageUrls.check(value);
            Map<String, Object> values = new LinkedHashMap<>();
            if (checked.empty()) {
                if (image.whenEmptyOrDefault() == ImageWhenEmpty.hide) return null;
                values.put("empty", true);
            } else if (checked.refused() != null) {
                log.warn("Renderer '{}', Image '{}', record {}: the URL is refused ({}); the placeholder is drawn",
                        renderer.getCode(), image.getCode(), RecordKeys.keyOf(record), checked.refused());
            } else {
                values.put("url", checked.url());
            }
            values.put("size", image.sizeOrDefault().name());
            values.put("shape", image.shapeOrDefault().name());
            values.put("fit", image.fitOrDefault().name());
            String alt = image.getAlt() == null || image.getAlt().isBlank() ? null : image.getAlt();
            if (alt != null) values.put("alt", alt);
            else if (checked.empty()) values.put("alt", ""); // an empty box says nothing
            hints(image, values);
            return Filled.withOwnPlain(kindOf(image), image.getCode(), values, List.of(), alt == null ? "" : alt);
        }

        /**
         * A slot of a composite (RN14.2; phase R2A): its children placed by its
         * layout (the slot's default when none is stored), or null when it is
         * not stored or draws nothing (spacers at most).
         */
        private Filled slot(Slot slot) {
            if (slot == null) return null;
            boolean entered = enter(slot.getCode());
            try {
                List<Object> children = children(slot.getChildren(), slot.layoutOrDefault(), slot.defaultRole());
                if (children.isEmpty() || children.stream().allMatch(Filled::isSpacer)) return null;
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("layout", slot.layoutOrDefault().toJson());
                Filled node = new Filled(slot.kind(), slot.getCode(), values, children);
                return trace == null ? node : Trace.mark(node, trace.path());
            } finally {
                leave(entered);
            }
        }

        /** True where Group and Alert melt (RN14.4, P77 A, P90 A): a cell and plain text. */
        private boolean melts() {
            return ctx != RenderContext.PAGE;
        }

        /**
         * A Group (RN14.1, RN14.4; phase R2A). Page: {@code frame},
         * {@code tone} (when set), {@code collapsible}, the title slot and the
         * content slot (a closed Group's content is filled too). It never hides
         * itself (P87 A): an empty Group still has its node. Cell and plain:
         * it melts, {@code "melted": true} and the content slot only; a melted
         * Group whose content draws nothing leaves no trace. Its plain string
         * is its content's in every context (RN7.2).
         */
        private Filled group(Group group) {
            Filled content = slot(group.getContent());
            Map<String, Object> values = new LinkedHashMap<>();
            List<Object> children = new ArrayList<>();
            if (melts()) {
                if (content == null) return null;
                values.put("melted", true);
            } else {
                values.put("frame", group.frameOrDefault().name());
                if (group.getTone() != null) values.put("tone", group.getTone().name());
                values.put("collapsible", group.collapsibleOrDefault().name());
                Filled title = slot(group.getTitle());
                if (title != null) children.add(title);
            }
            hints(group, values);
            if (content != null) children.add(content);
            return Filled.withOwnPlain(kindOf(group), group.getCode(), values, children,
                    content == null ? "" : content.plain());
        }

        /**
         * An Alert (RN14.1, RN14.4; phase R2A): nothing when its content draws
         * nothing (the optional group rule). Page: {@code tone}, the title slot
         * and the content slot. Cell and plain: {@code tone},
         * {@code "melted": true} and the content slot (the browser draws the
         * tone's icon before it). Its plain string is its content's.
         */
        private Filled alert(Alert alert) {
            Filled content = slot(alert.getContent());
            if (content == null) return null;
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("tone", alert.toneOrNeutral().name());
            List<Object> children = new ArrayList<>();
            if (melts()) {
                values.put("melted", true);
            } else {
                Filled title = slot(alert.getTitle());
                if (title != null) children.add(title);
            }
            hints(alert, values);
            children.add(content);
            return Filled.withOwnPlain(kindOf(alert), alert.getCode(), values, children, content.plain());
        }

        /**
         * Separators tidy themselves (RN14.5, P81 A; phase R2A), once visibility
         * and emptiness are known: one at the start or end of the container and
         * the second of two that meet are dropped (spacers do not count as
         * content between them); a kept one gets its {@code direction} from the
         * container's layout (vertical in an HBoxLayout, else horizontal). Not
         * drawn in a cell, and nothing in plain text: dropped in both contexts.
         */
        List<Object> tidy(List<Object> parts, ILayout layout) {
            if (parts.stream().noneMatch(RenderService::isSeparator)) return parts;
            String direction = layout instanceof HBoxLayout ? "vertical" : "horizontal";
            boolean[] keep = keep(parts);
            List<Object> out = new ArrayList<>(parts.size());
            for (int i = 0; i < parts.size(); i++) {
                if (!keep[i]) continue;
                Object part = parts.get(i);
                out.add(isSeparator(part) ? ((Filled) part).withValue("direction", direction) : part);
            }
            return out;
        }

        /**
         * Which parts stay (RN14.5): every part but separators at the start or
         * end, the second of two that meet (spacers between them do not count),
         * and every separator outside context page.
         */
        private boolean[] keep(List<Object> parts) {
            boolean[] keep = new boolean[parts.size()];
            boolean content = false;
            int pending = -1;
            for (int i = 0; i < parts.size(); i++) {
                Object part = parts.get(i);
                if (isSeparator(part)) {
                    if (ctx != RenderContext.PAGE || !content || pending >= 0) continue;
                    pending = i;
                    keep[i] = true;
                } else {
                    keep[i] = true;
                    if (!Filled.isSpacer(part)) {
                        content = true;
                        pending = -1;
                    }
                }
            }
            if (pending >= 0) keep[pending] = false;
            return keep;
        }

        /** A block's hints for its parent's layout, as the value {@code hints} (RN4, RN8); none: nothing sent. */
        private void hints(IPiece piece, Map<String, Object> values) {
            if (piece instanceof AbstractPiece a && a.getHints() != null) values.put("hints", LayoutHints.toJson(a.getHints()));
        }

        /** The words of a display leaf: its path's value formatted, else its fixed words with their placeholders (RN2.2). */
        private String displayWords(DisplayPiece display) {
            if (display.getPath() != null) {
                return formatter.format(PathValues.valueAt(record, display.getPath()), FormatOptions.of(display),
                        currency(display, record));
            }
            if (display.getWords() == null) return "";
            StringBuilder out = new StringBuilder();
            boolean placeholders = false;
            boolean anyValue = false;
            for (Text.Part part : Text.parse(display.getWords())) {
                if (part instanceof Text.Words words) {
                    out.append(words.text());
                } else {
                    placeholders = true;
                    String words = placeholder((Text.Placeholder) part);
                    out.append(words);
                    anyValue |= !words.isEmpty();
                }
            }
            // a Text whose placeholders are all empty draws nothing (RN14.3's list of pieces that draw nothing)
            return placeholders && !anyValue ? "" : out.toString();
        }

        private String placeholder(Text.Placeholder p) {
            Format format = p.format() == null ? Format.asIs : p.format();
            return formatter.format(PathValues.valueAt(record, p.path()), FormatOptions.of(format, p.pattern()),
                    defaultCurrency);
        }

        private void inline(IInlinePiece piece, Sink sink) {
            if (!visible(piece, record)) return;
            // the text role (RN14.7, P82 A): piece › slot › body
            TextRole role = piece instanceof IRolePiece r && r.getRole() != null ? r.getRole() : sink.slotRole;
            if (piece instanceof Literal literal) {
                if (literal.getValue() != null) sink.text(literal.getValue(), role);
            } else if (piece instanceof Range range) {
                sink.value(formatter.range(PathValues.valueAt(record, range.getPath()),
                        PathValues.valueAt(record, range.getToPath()), FormatOptions.of(range),
                        currency(range, record), range.getSeparator(), range.getOpenEndWord()), role);
            } else if (piece instanceof Field field) {
                sink.value(formatter.format(PathValues.valueAt(record, field.getPath()), FormatOptions.of(field),
                        currency(field, record)), role);
            } else if (piece instanceof Text text) {
                boolean anyValue = false;
                for (Text.Part part : text.parts()) {
                    if (part instanceof Text.Words words) {
                        sink.text(words.text(), role);
                    } else {
                        String words = placeholder((Text.Placeholder) part);
                        sink.text(words, role);
                        anyValue |= !words.isEmpty();
                    }
                }
                if (anyValue) sink.valueShown = true;
            } else if (piece instanceof OptionalGroup group) {
                Sink inner = sink.inner(true);
                addAll(group.getChildren(), inner);
                if (!group.hasValuePiece() || inner.valueShown) sink.merge(inner, null);
            } else {
                throw unknown(piece);
            }
        }

        /**
         * A value piece in a form row (RN14.3): a Field, a Range, a Text with
         * placeholders; when it gives no words the row is empty ("–").
         */
        private boolean isValuePiece(IPiece piece) {
            return piece instanceof FormattedPiece || (piece instanceof Text t && !t.placeholders().isEmpty());
        }

        private IllegalStateException unknown(IPiece piece) {
            return new IllegalStateException("Renderer '" + renderer.getCode() + "': the kind "
                    + piece.getClass().getSimpleName() + " cannot be rendered yet");
        }
    }

    /**
     * A rule in the path form on a record (RN3.1, RN3.2): set (or not set with
     * negate); a reverse path holds when the record has collected children.
     *
     * @throws NotCollected when a reverse path's children were not collected
     */
    static boolean pathRuleHolds(VisibilityRule rule, Object on, RelatedChildren related) {
        ReversePath reverse = ReversePath.parse(rule.getPath());
        if (reverse == null) return rule.pathHolds(on);
        if (related == null || !related.has(reverse, on)) throw new NotCollected(reverse);
        boolean set = !related.get(reverse, on).isEmpty();
        return Boolean.TRUE.equals(rule.getNegate()) != set;
    }

    /** Compares two sort values: comparable values of one class by their order, everything else by its text. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareValues(Object a, Object b) {
        if (a instanceof Comparable ca && b != null && a.getClass() == b.getClass()) return ca.compareTo(b);
        return String.valueOf(a).compareTo(String.valueOf(b));
    }

    /** money's currency: the value at currencyPath, else the piece's currency, else the app's default (RN2.7). */
    private Currency currency(IFormatted piece, Object record) {
        if (piece.getFormat() != Format.money) return defaultCurrency;
        if (piece.getCurrencyPath() != null) {
            Object value = PathValues.valueAt(record, piece.getCurrencyPath());
            if (value instanceof Currency c) return c;
            if (value != null) return Currency.getInstance(value.toString().trim());
        }
        if (piece.getCurrency() != null) return Currency.getInstance(piece.getCurrency().trim());
        return defaultCurrency;
    }
}

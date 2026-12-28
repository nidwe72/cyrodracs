package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.format.Format;
import sciens.cyrodracs.renderer.format.FormatOptions;
import sciens.cyrodracs.renderer.format.ValueFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 *   <li>A piece whose visibility rule (path form, RN3.1, RN3.2) does not hold
 *       is left out. Only the path form takes effect in step 1a; a rule
 *       without a path (no way, the expression form, both ways) is not
 *       evaluated, and the piece shows; the checker reports such rules
 *       ({@link RendererChecks}).</li>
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
 * </ul>
 *
 * <p>Many records ({@link #renderAll}): the collect phase
 * ({@link RenderCollector}, RN6.4) loads what the Refs and dotted paths of
 * all records need, batched by type, before any record is filled; filling
 * then runs no query.
 *
 * Not used by any place yet (RN11: every place keeps its template until the
 * switch after step 1b); the old = new gate and the editor's preview use it.
 * Not a Spring bean yet: callers make one.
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

    /** A service with {@link #DEFAULT_CURRENCY}. */
    public RenderService() {
        this(DEFAULT_CURRENCY);
    }

    /** A service with the app's default currency (ISO 4217 code). */
    public RenderService(String defaultCurrency) {
        this(Currency.getInstance(defaultCurrency), null);
    }

    private RenderService(Currency defaultCurrency, Function<String, EntityRenderer> renderers) {
        this.defaultCurrency = defaultCurrency;
        this.renderers = renderers;
    }

    /**
     * This service with a lookup of renderers by code, for the targets of
     * Refs (RN2.4): usually {@code config.getEntityRenderers()::get}. Without
     * one a Ref gives an error piece.
     */
    public RenderService withRenderers(Function<String, EntityRenderer> renderers) {
        return new RenderService(defaultCurrency, renderers);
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
        new RenderCollector(renderers, loader).collect(renderer, records);
        List<RenderResult> out = new ArrayList<>(records.size());
        for (Object record : records) out.add(render(renderer, record, context, locale));
        return out;
    }

    /** Renders in the JVM's default format locale (no reader locale exists before T1). */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context) {
        return render(renderer, record, context, Locale.getDefault(Locale.Category.FORMAT));
    }

    /** Renders the renderer's tree for the record in the reader's locale. */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context, Locale locale) {
        RenderContext ctx = context == null ? RenderContext.PLAIN : context;
        Pass pass = new Pass(renderer, record, ctx, new ValueFormatter(locale), 0,
                Set.of(visitKey(renderer, record)));
        List<Object> children = pass.children(renderer.getChildren());
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("layout", renderer.layoutOrDefault().toJson());
        Filled filled = new Filled("EntityRenderer", renderer.getCode(), values, children);
        return new RenderResult(filled.plain(), filled, ctx);
    }

    /** The kind name of a piece: its {@link ConfigKind} code (RN1.1: the same name in config, server and web). */
    static String kindOf(IPiece piece) {
        ConfigKind kind = piece.getClass().getAnnotation(ConfigKind.class);
        return kind != null ? kind.value() : piece.getClass().getSimpleName();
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
        StringBuilder run = new StringBuilder();
        boolean valueShown;
        final RenderContext ctx;

        Sink(RenderContext ctx) {
            this.ctx = ctx;
        }

        void text(String words) {
            run.append(words);
        }

        void value(String words) {
            run.append(words);
            if (!words.isEmpty()) valueShown = true;
        }

        /** A block ends the open run (RN2.9). */
        void block(Filled block) {
            flushRun();
            parts.add(block);
        }

        private void flushRun() {
            String text = oneLineInCell(ctx, run.toString());
            if (!text.isEmpty()) parts.add(text);
            run = new StringBuilder();
        }

        List<Object> finish() {
            flushRun();
            return parts;
        }

        /**
         * Adds the parts of an inner sink as if they stood here: its text joins
         * this run, its blocks end it (an optional group that is shown, a Ref's
         * splice). Blocks get the origin when one is given (RN8).
         */
        void merge(Sink inner, Filled.Origin origin) {
            for (Object part : inner.parts) {
                if (part instanceof Filled f) block(f.withOrigin(origin));
                else run.append((String) part);
            }
            run.append(inner.run);
            if (inner.valueShown) valueShown = true;
        }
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

        Pass(EntityRenderer renderer, Object record, RenderContext ctx, ValueFormatter formatter, int depth,
             Set<String> visited) {
            this.renderer = renderer;
            this.record = record;
            this.ctx = ctx;
            this.formatter = formatter;
            this.depth = depth;
            this.visited = visited;
        }

        /**
         * The filled children of a container (RN2.9): neighbouring inline pieces
         * join into one text run; a block ends the run before it, and the
         * inline pieces after it start a new one. A block that is not drawn
         * (hidden, empty words) leaves no trace: the run goes on across it. A
         * Ref is replaced by what it returns.
         */
        List<Object> children(List<? extends IPiece> pieces) {
            Sink sink = new Sink(ctx);
            addAll(pieces, sink);
            return sink.finish();
        }

        void addAll(List<? extends IPiece> pieces, Sink sink) {
            if (pieces == null) return;
            for (IPiece piece : pieces) add(piece, sink);
        }

        void add(IPiece piece, Sink sink) {
            if (piece instanceof Ref ref) {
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
            if (depth + 1 > MAX_REF_DEPTH) {
                errorIn(sink, error(ref, "the Ref depth limit (" + MAX_REF_DEPTH + ") is reached at renderer '"
                        + targetRenderer.getCode() + "' for " + key, "Ref depth limit reached"));
                return;
            }
            if (visited.contains(key)) {
                errorIn(sink, error(ref, "Ref cycle: renderer '" + targetRenderer.getCode()
                        + "' meets the same record again along this Ref path (" + key + ")", "Ref cycle"));
                return;
            }
            Set<String> path = new HashSet<>(visited);
            path.add(key);
            Pass inner = new Pass(targetRenderer, target, ctx, formatter, depth + 1, Set.copyOf(path));
            Sink spliced = new Sink(ctx);
            inner.addAll(targetRenderer.getChildren(), spliced);
            // a Ref counts in an optional group by what it returns (P35 A): words of a value piece or a block
            if (!spliced.parts.isEmpty() && spliced.parts.stream().anyMatch(p -> p instanceof Filled)) {
                spliced.valueShown = true;
            }
            // R2A/R2B hook (P88 A, RN14.3): under a GridLayout or FormLayout a Ref is one cell or row holding
            // its spliced result (its hints apply to that cell or row); box layouts have no cells, so it splices.
            sink.merge(spliced, new Filled.Origin(targetRenderer.getEntityType(), RecordKeys.idOf(target)));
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
            if (piece instanceof DisplayPiece display) {
                String words = oneLineInCell(displayWords(display));
                if (words.isEmpty()) return null;
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("tone", display.toneOrNeutral().name());
                hints(piece, values);
                return new Filled(kindOf(piece), piece.getCode(), values, List.of(words),
                        display.getInPlain() != InPlain.leftOut);
            }
            if (piece instanceof Box box) {
                List<Object> children = children(box.getChildren());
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
            if (piece instanceof Literal literal) {
                if (literal.getValue() != null) sink.text(literal.getValue());
            } else if (piece instanceof Range range) {
                sink.value(formatter.range(PathValues.valueAt(record, range.getPath()),
                        PathValues.valueAt(record, range.getToPath()), FormatOptions.of(range),
                        currency(range, record), range.getSeparator(), range.getOpenEndWord()));
            } else if (piece instanceof Field field) {
                sink.value(formatter.format(PathValues.valueAt(record, field.getPath()), FormatOptions.of(field),
                        currency(field, record)));
            } else if (piece instanceof Text text) {
                boolean anyValue = false;
                for (Text.Part part : text.parts()) {
                    if (part instanceof Text.Words words) {
                        sink.text(words.text());
                    } else {
                        String words = placeholder((Text.Placeholder) part);
                        sink.text(words);
                        anyValue |= !words.isEmpty();
                    }
                }
                if (anyValue) sink.valueShown = true;
            } else if (piece instanceof OptionalGroup group) {
                Sink inner = new Sink(ctx);
                addAll(group.getChildren(), inner);
                if (!group.hasValuePiece() || inner.valueShown) sink.merge(inner, null);
            } else {
                throw unknown(piece);
            }
        }

        private IllegalStateException unknown(IPiece piece) {
            return new IllegalStateException("Renderer '" + renderer.getCode() + "': the kind "
                    + piece.getClass().getSimpleName() + " cannot be rendered yet");
        }
    }

    /** RN3.1: only a rule in the path form takes effect until step 1b-5 (expression rules on pieces). */
    private static boolean visible(IPiece piece, Object record) {
        if (!(piece instanceof AbstractPiece a) || a.getVisibilityRule() == null) return true;
        VisibilityRule rule = a.getVisibilityRule();
        return rule.way() != VisibilityRule.Way.PATH || rule.pathHolds(record);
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

package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.format.Format;
import sciens.cyrodracs.renderer.format.FormatOptions;
import sciens.cyrodracs.renderer.format.ValueFormatter;

import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * </ul>
 *
 * Not used by any place yet (RN11: every place keeps its template until the
 * switch after step 1b); the old = new gate and the editor's preview use it.
 * Not a Spring bean yet: callers make one.
 */
public final class RenderService {

    /** The app's default currency for money without a currency (RN2.7) until a setting exists. */
    public static final String DEFAULT_CURRENCY = "EUR";

    private static final Pattern LINE_BREAKS = Pattern.compile("\\R+");

    private final Currency defaultCurrency;

    /** A service with {@link #DEFAULT_CURRENCY}. */
    public RenderService() {
        this(DEFAULT_CURRENCY);
    }

    /** A service with the app's default currency (ISO 4217 code). */
    public RenderService(String defaultCurrency) {
        this.defaultCurrency = Currency.getInstance(defaultCurrency);
    }

    /** Renders in the JVM's default format locale (no reader locale exists before T1). */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context) {
        return render(renderer, record, context, Locale.getDefault(Locale.Category.FORMAT));
    }

    /** Renders the renderer's tree for the record in the reader's locale. */
    public RenderResult render(EntityRenderer renderer, Object record, RenderContext context, Locale locale) {
        RenderContext ctx = context == null ? RenderContext.PLAIN : context;
        Pass pass = new Pass(renderer, record, ctx, new ValueFormatter(locale));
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

    /** A text run being built, and whether a value piece in it gave words. */
    private static final class Run {
        final StringBuilder text = new StringBuilder();
        boolean valueShown;
    }

    /** One render call: the renderer, the record, the context and the formatter. */
    private final class Pass {
        final EntityRenderer renderer;
        final Object record;
        final RenderContext ctx;
        final ValueFormatter formatter;

        Pass(EntityRenderer renderer, Object record, RenderContext ctx, ValueFormatter formatter) {
            this.renderer = renderer;
            this.record = record;
            this.ctx = ctx;
            this.formatter = formatter;
        }

        /**
         * The filled children of a container (RN2.9): neighbouring inline pieces
         * join into one text run; a block ends the run before it, and the
         * inline pieces after it start a new one. A block that is not drawn
         * (hidden, empty words) leaves no trace: the run goes on across it.
         */
        List<Object> children(List<? extends IPiece> pieces) {
            List<Object> out = new ArrayList<>();
            Run run = new Run();
            if (pieces != null) {
                for (IPiece piece : pieces) {
                    if (piece instanceof IInlinePiece inline) {
                        inline(inline, run);
                    } else if (piece instanceof IBlockPiece block) {
                        Filled filled = block(block);
                        if (filled == null) continue;
                        flush(run, out);
                        run = new Run();
                        out.add(filled);
                    } else {
                        throw unknown(piece);
                    }
                }
            }
            flush(run, out);
            return out;
        }

        private void flush(Run run, List<Object> out) {
            String text = oneLineInCell(run.text.toString());
            if (!text.isEmpty()) out.add(text);
        }

        /** A line break in a cell becomes one blank (RN4: a cell is one line). */
        String oneLineInCell(String text) {
            return ctx == RenderContext.CELL ? LINE_BREAKS.matcher(text).replaceAll(" ") : text;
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

        private void inline(IInlinePiece piece, Run run) {
            if (!visible(piece, record)) return;
            if (piece instanceof Literal literal) {
                if (literal.getValue() != null) run.text.append(literal.getValue());
            } else if (piece instanceof Range range) {
                value(run, formatter.range(PathValues.valueAt(record, range.getPath()),
                        PathValues.valueAt(record, range.getToPath()), FormatOptions.of(range),
                        currency(range, record), range.getSeparator(), range.getOpenEndWord()));
            } else if (piece instanceof Field field) {
                value(run, formatter.format(PathValues.valueAt(record, field.getPath()), FormatOptions.of(field),
                        currency(field, record)));
            } else if (piece instanceof Text text) {
                boolean anyValue = false;
                for (Text.Part part : text.parts()) {
                    if (part instanceof Text.Words words) {
                        run.text.append(words.text());
                    } else {
                        String words = placeholder((Text.Placeholder) part);
                        run.text.append(words);
                        anyValue |= !words.isEmpty();
                    }
                }
                if (anyValue) run.valueShown = true;
            } else if (piece instanceof OptionalGroup group) {
                Run inner = new Run();
                if (group.getChildren() != null) {
                    for (IInlinePiece child : group.getChildren()) inline(child, inner);
                }
                if (!group.hasValuePiece() || inner.valueShown) {
                    run.text.append(inner.text);
                    if (inner.valueShown) run.valueShown = true;
                }
            } else {
                throw unknown(piece);
            }
        }

        private IllegalStateException unknown(IPiece piece) {
            return new IllegalStateException("Renderer '" + renderer.getCode() + "': the kind "
                    + piece.getClass().getSimpleName() + " cannot be rendered yet");
        }
    }

    private static void value(Run run, String words) {
        run.text.append(words);
        if (!words.isEmpty()) run.valueShown = true;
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

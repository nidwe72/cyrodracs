package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.renderer.format.Format;
import sciens.cyrodracs.renderer.format.FormatOptions;
import sciens.cyrodracs.renderer.format.ValueFormatter;

import java.util.Currency;
import java.util.List;
import java.util.Locale;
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
 *       one text run (RN2.1, RN2.9), also across an optional group.</li>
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
 *       in a run become one blank); {@link RenderContext#PLAIN} keeps the text
 *       as the pieces give it.</li>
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
        Run run = new Run();
        ValueFormatter formatter = new ValueFormatter(locale);
        List<IPiece> children = renderer.getChildren() == null ? List.of() : renderer.getChildren();
        for (IPiece piece : children) {
            if (!(piece instanceof IInlinePiece inline)) {
                throw new IllegalStateException("Renderer '" + renderer.getCode() + "': the kind "
                        + piece.getClass().getSimpleName() + " cannot be rendered in step 1a");
            }
            inline(renderer, inline, record, formatter, run);
        }
        String text = run.text.toString();
        if (ctx == RenderContext.CELL) text = LINE_BREAKS.matcher(text).replaceAll(" ");
        Filled filled = new Filled("EntityRenderer", renderer.getCode(), null, List.of(text));
        return new RenderResult(filled.plain(), filled, ctx);
    }

    /** A text run being built, and whether a value piece in it gave words. */
    private static final class Run {
        final StringBuilder text = new StringBuilder();
        boolean valueShown;
    }

    private void inline(EntityRenderer renderer, IInlinePiece piece, Object record, ValueFormatter formatter, Run run) {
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
                    Text.Placeholder p = (Text.Placeholder) part;
                    Format format = p.format() == null ? Format.asIs : p.format();
                    String words = formatter.format(PathValues.valueAt(record, p.path()),
                            FormatOptions.of(format, p.pattern()), defaultCurrency);
                    run.text.append(words);
                    anyValue |= !words.isEmpty();
                }
            }
            if (anyValue) run.valueShown = true;
        } else if (piece instanceof OptionalGroup group) {
            Run inner = new Run();
            if (group.getChildren() != null) {
                for (IInlinePiece child : group.getChildren()) inline(renderer, child, record, formatter, inner);
            }
            if (!group.hasValuePiece() || inner.valueShown) {
                run.text.append(inner.text);
                if (inner.valueShown) run.valueShown = true;
            }
        } else {
            throw new IllegalStateException("Renderer '" + renderer.getCode() + "': the kind "
                    + piece.getClass().getSimpleName() + " cannot be rendered in step 1a");
        }
    }

    private static void value(Run run, String words) {
        run.text.append(words);
        if (!words.isEmpty()) run.valueShown = true;
    }

    /** RN3.1: only a rule in the path form takes effect in step 1a. */
    private static boolean visible(IPiece piece, Object record) {
        if (!(piece instanceof AbstractPiece a) || a.getVisibilityRule() == null) return true;
        VisibilityRule rule = a.getVisibilityRule();
        return rule.way() != VisibilityRule.Way.PATH || rule.pathHolds(record);
    }

    /** money's currency: the value at currencyPath, else the piece's currency, else the app's default (RN2.7). */
    private Currency currency(FormattedPiece piece, Object record) {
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

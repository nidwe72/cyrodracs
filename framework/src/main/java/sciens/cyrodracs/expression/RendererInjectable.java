package sciens.cyrodracs.expression;

import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.renderer.Badge;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Chip;
import sciens.cyrodracs.renderer.DisplayPiece;
import sciens.cyrodracs.renderer.Each;
import sciens.cyrodracs.renderer.Icon;
import sciens.cyrodracs.renderer.IPiece;
import sciens.cyrodracs.renderer.IRenderer;
import sciens.cyrodracs.renderer.Literal;
import sciens.cyrodracs.renderer.Ref;
import sciens.cyrodracs.renderer.RenderContext;
import sciens.cyrodracs.renderer.Spacing;
import sciens.cyrodracs.renderer.StatusDot;
import sciens.cyrodracs.renderer.Stretch;
import sciens.cyrodracs.renderer.Text;
import sciens.cyrodracs.renderer.VBoxLayout;
import sciens.cyrodracs.renderer.format.DateStyle;
import sciens.cyrodracs.renderer.format.Formats;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The base class of a renderer injectable (renderables.md RN6.1, base class
 * {@code RENDERER}; phase 1b-5): Java that decides how a record is shown. It
 * adds framework pieces with {@link #add(IRenderer)}; its result is the list
 * of those pieces, spliced in place of the configured node {@code Injectable}
 * (RN2.9, P24 A). A new instance runs per record.
 *
 * <pre>
 * Event e = (Event) getInjectionContext().getRecord();
 * if (e.getPriceKind() == PriceKind.FREE) add(badge("free", DisplayTone.SUCCESS));
 * else add(text(" · " + format().money(e.getPrice())));
 * </pre>
 *
 * <ul>
 *   <li>{@code getInjectionContext().getRecord()} is an <b>isolated copy</b>
 *       of the record (RN6.2): a setter changes only that copy, never the
 *       entity, the database or another row.</li>
 *   <li>Short helpers build the pieces: {@link #text}, {@link #badge},
 *       {@link #chip}, {@link #dot}, {@link #icon} (phase R2B; decorative),
 *       {@link #ref}, {@link #each},
 *       {@link #box}, {@link #vbox}, {@link #stretch}, {@link #spacing}. A
 *       piece built without a code shows its words as given; with a code
 *       ({@code badge("free", "free", SUCCESS)}) the words become
 *       translatable later under that code (RN6.3).</li>
 *   <li>{@link #format()} gives the formatters of Field in the reader's
 *       locale (RN2.7); {@link #SHORT}, {@link #MEDIUM}, {@link #LONG} are
 *       the date styles.</li>
 *   <li>It runs in the renderer pool under a time limit; it has no database
 *       access (children come through {@link #each}).</li>
 * </ul>
 */
public abstract class RendererInjectable implements IInjectable {

    /** Date style SHORT, for {@code format().date(d, SHORT)}. */
    protected static final DateStyle SHORT = DateStyle.SHORT;
    /** Date style MEDIUM. */
    protected static final DateStyle MEDIUM = DateStyle.MEDIUM;
    /** Date style LONG. */
    protected static final DateStyle LONG = DateStyle.LONG;

    private InjectionContext injectionContext;
    private RenderContext renderContext;
    private Formats formats;
    private final List<IRenderer> result = new ArrayList<>();

    public abstract void execute();

    final void setInjectionContext(InjectionContext ctx) {
        this.injectionContext = ctx;
    }

    final void setRendering(RenderContext renderContext, Formats formats) {
        this.renderContext = renderContext;
        this.formats = formats;
    }

    /** The context; {@code getRecord()} is the isolated copy of the record being rendered. */
    protected InjectionContext getInjectionContext() {
        return injectionContext;
    }

    /** Short for {@code getInjectionContext().getRecord()}. */
    protected Object getRecord() {
        return injectionContext == null ? null : injectionContext.getRecord();
    }

    /** Where the record is drawn (cell, plain, page; RN4, P40 A). */
    protected RenderContext renderContext() {
        return renderContext;
    }

    /** The reader's locale. */
    protected Locale locale() {
        return formats == null ? Locale.getDefault(Locale.Category.FORMAT) : formats.locale();
    }

    /** The formatters of Field (RN2.7) in the reader's locale. */
    protected Formats format() {
        return formats;
    }

    /** Adds a piece to the result (RN6.1); NULL is ignored. */
    protected void add(IRenderer piece) {
        if (piece != null) result.add(piece);
    }

    /** The pieces added, in order. */
    public final List<IRenderer> getResult() {
        return List.copyOf(result);
    }

    // ---- helpers (RN2.2, RN6.1, RN6.3) ----

    /** Words as given (no placeholders, never translated): a word piece that joins the text run. */
    protected IRenderer text(String words) {
        Literal l = new Literal();
        l.setValue(words);
        return l;
    }

    /**
     * Words with a code: a Text, translatable later under the code (RN6.3);
     * placeholders like {@code {year}} read the record as in a configured Text.
     */
    protected IRenderer text(String code, String words) {
        Text t = new Text();
        t.setCode(code);
        t.setWords(words);
        return t;
    }

    /** A Badge with words and a tone. */
    protected IRenderer badge(String words, DisplayTone tone) {
        return display(new Badge(), null, words, tone);
    }

    /** A Badge with a code (translatable later), words and a tone. */
    protected IRenderer badge(String code, String words, DisplayTone tone) {
        return display(new Badge(), code, words, tone);
    }

    /** A Chip with words, tone NEUTRAL. */
    protected IRenderer chip(String words) {
        return display(new Chip(), null, words, null);
    }

    /** A Chip with words and a tone. */
    protected IRenderer chip(String words, DisplayTone tone) {
        return display(new Chip(), null, words, tone);
    }

    /** A Chip with a code, words and a tone. */
    protected IRenderer chip(String code, String words, DisplayTone tone) {
        return display(new Chip(), code, words, tone);
    }

    /** A StatusDot with words and a tone (the dot always comes with its word). */
    protected IRenderer dot(String words, DisplayTone tone) {
        return display(new StatusDot(), null, words, tone);
    }

    /** A StatusDot with a code, words and a tone. */
    protected IRenderer dot(String code, String words, DisplayTone tone) {
        return display(new StatusDot(), code, words, tone);
    }

    private static IRenderer display(DisplayPiece piece, String code, String words, DisplayTone tone) {
        piece.setCode(code);
        piece.setWords(words);
        piece.setTone(tone);
        return piece;
    }

    /**
     * An icon of the framework's icon list ({@code IconNames}, renderables.md
     * RN14.8, P5 C; phase R2B): the value-driven icon, e.g.
     * {@code icon(c.getKind() == ContactKind.ORGANISATION ? "business" : "person")}.
     * An icon from Java is decorative: it gives no plain text (duck 15). A name
     * outside the list gives an error piece and a log line.
     */
    protected IRenderer icon(String name) {
        return icon(name, null);
    }

    /** An icon in a tone's fill colour (null: the text colour); decorative like {@link #icon(String)}. */
    protected IRenderer icon(String name, DisplayTone tone) {
        Icon i = new Icon();
        i.setIcon(name);
        i.setTone(tone);
        return i;
    }

    /** A Ref: the record at the path drawn with the named renderer (RN2.4), collected like a configured one. */
    protected IRenderer ref(String path, String renderer) {
        Ref r = new Ref();
        r.setPath(path);
        r.setRenderer(renderer);
        return r;
    }

    /** An Each: every item of a list path or reverse path drawn with the named item renderer (RN2.4). */
    protected IRenderer each(String path, String renderer) {
        Each e = new Each();
        e.setPath(path);
        e.setRenderer(renderer);
        return e;
    }

    /** A Box with the default HBoxLayout holding the pieces. */
    protected IRenderer box(IRenderer... pieces) {
        Box b = new Box();
        b.setChildren(pieces(pieces));
        return b;
    }

    /** A Box with a VBoxLayout holding the pieces. */
    protected IRenderer vbox(IRenderer... pieces) {
        Box b = new Box();
        b.setLayout(new VBoxLayout());
        b.setChildren(pieces(pieces));
        return b;
    }

    /** A Stretch (takes the free space). */
    protected IRenderer stretch() {
        return new Stretch();
    }

    /** A Spacing of the default size. */
    protected IRenderer spacing() {
        return new Spacing();
    }

    private static List<IPiece> pieces(IRenderer... pieces) {
        List<IPiece> out = new ArrayList<>();
        for (IRenderer p : pieces) {
            if (p == null) continue;
            if (!(p instanceof IPiece piece)) {
                throw new IllegalArgumentException("a Box holds pieces only, not " + p.getClass().getSimpleName());
            }
            out.add(piece);
        }
        return out;
    }
}

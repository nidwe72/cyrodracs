package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.format.DateStyle;
import sciens.cyrodracs.renderer.format.Format;

/**
 * A display leaf (renderables.md RN2.2, RN2.8, RN2.9; phase 1b-1): a word with a
 * tone, drawn as a box. The word is either fixed {@link #getWords() words} (a
 * Text: translatable, stored in the source language until T1, placeholders
 * like {@code {year}} allowed, parley P61 A) or a {@link #getPath() path} with
 * a format and its options, like a Field (P29 A): {@code Badge kind}, tone
 * PRIMARY. Exactly one of the two (the checker: {@code DISPLAY_NO_WORD},
 * {@code DISPLAY_TWO_WORDS}). A leaf whose word is empty (a NULL path, a Text
 * whose words are empty) is not drawn and gives nothing in plain text (RN2.8).
 *
 * <p>The tone is the only colour word (P45 A, P76 A): one of
 * {@link DisplayTone}; no tone means NEUTRAL. A tone or word that depends on
 * the value is a Java piece (P5 C, step 1b-5), not a value map. In plain text
 * the leaf gives its words after the separator, or nothing
 * ({@link #getInPlain()}, RN7.2).
 *
 * <p>The format options repeat those of {@link FormattedPiece}: there the
 * path is required, here it is optional, and the metamodel reads the
 * {@code required} flag per field.
 */
public abstract class DisplayPiece extends AbstractPiece implements IBlockPiece, IFormatted {

    /** Fixed words (a Text, placeholders allowed); exactly one of words and path. */
    @ConfigProperty
    private String words;
    /** The value's path ({@code kind}); exactly one of words and path. */
    @ConfigProperty
    private String path;
    /** The format of the path's value; without one {@code asIs} (RN2.1). */
    @ConfigProperty(defaultValue = "asIs")
    private Format format;
    @ConfigProperty
    private String pattern;
    @ConfigProperty
    private Integer digits;
    @ConfigProperty
    private String currency;
    @ConfigProperty
    private String currencyPath;
    @ConfigProperty
    private DateStyle style;
    @ConfigProperty(defaultValue = "false")
    private Boolean seconds;
    @ConfigProperty
    private String yesWord;
    @ConfigProperty
    private String noWord;
    @ConfigProperty(defaultValue = "false")
    private Boolean checkMark;
    /** The colour role (P45 A); NEUTRAL when none is stored. */
    @ConfigProperty(defaultValue = "NEUTRAL")
    private DisplayTone tone;
    /** How the leaf appears in the plain string (RN7.2); its words by default. */
    @ConfigProperty(defaultValue = "words")
    private InPlain inPlain;

    public String getWords() { return words; }
    public void setWords(String words) { this.words = words; }

    @Override
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    @Override
    public Format getFormat() { return format; }
    public void setFormat(Format format) { this.format = format; }

    @Override
    public String getPattern() { return pattern; }
    public void setPattern(String pattern) { this.pattern = pattern; }

    @Override
    public Integer getDigits() { return digits; }
    public void setDigits(Integer digits) { this.digits = digits; }

    @Override
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    @Override
    public String getCurrencyPath() { return currencyPath; }
    public void setCurrencyPath(String currencyPath) { this.currencyPath = currencyPath; }

    @Override
    public DateStyle getStyle() { return style; }
    public void setStyle(DateStyle style) { this.style = style; }

    @Override
    public Boolean getSeconds() { return seconds; }
    public void setSeconds(Boolean seconds) { this.seconds = seconds; }

    @Override
    public String getYesWord() { return yesWord; }
    public void setYesWord(String yesWord) { this.yesWord = yesWord; }

    @Override
    public String getNoWord() { return noWord; }
    public void setNoWord(String noWord) { this.noWord = noWord; }

    @Override
    public Boolean getCheckMark() { return checkMark; }
    public void setCheckMark(Boolean checkMark) { this.checkMark = checkMark; }

    public DisplayTone getTone() { return tone; }
    public void setTone(DisplayTone tone) { this.tone = tone; }

    public InPlain getInPlain() { return inPlain; }
    public void setInPlain(InPlain inPlain) { this.inPlain = inPlain; }

    /** The tone to draw: NEUTRAL when none is set (RN2.2). */
    public DisplayTone toneOrNeutral() {
        return tone == null ? DisplayTone.NEUTRAL : tone;
    }
}

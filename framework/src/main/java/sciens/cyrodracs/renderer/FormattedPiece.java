package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.format.DateStyle;
import sciens.cyrodracs.renderer.format.Format;

/**
 * A word piece that shows a value by path with a format (renderables.md
 * RN2.1, RN2.7): {@link Field} and {@link Range}. The options of all formats
 * are properties here; each format reads only its own (see {@link Format}).
 * Their type codes follow from the kind code ({@code FieldPattern},
 * {@code RangePattern}, metamodel.md MM2).
 *
 * <p>The words of yesNo are stored in the source language on the piece until
 * the translations (T1) come (parley P61 A).
 */
public abstract class FormattedPiece extends AbstractPiece implements IRolePiece, IFormatted {

    /** The value's path ({@code price}, {@code company.name}). */
    @ConfigProperty(required = true)
    private String path;
    /** The format; without one {@code asIs} (RN2.1). */
    @ConfigProperty(defaultValue = "asIs")
    private Format format;
    /** number, decimal, money, date, time, dateTime: Java pattern letters; wins over the style. */
    @ConfigProperty
    private String pattern;
    /** decimal: the number of fraction digits. */
    @ConfigProperty
    private Integer digits;
    /** money: the currency (ISO 4217 code, {@code EUR}). */
    @ConfigProperty
    private String currency;
    /** money: a path to the record's currency; else {@link #currency}, else the app's default currency. */
    @ConfigProperty
    private String currencyPath;
    /** date, dateTime: the style (the order follows the reader's language). */
    @ConfigProperty
    private DateStyle style;
    /** time: show seconds. */
    @ConfigProperty(defaultValue = "false")
    private Boolean seconds;
    /** yesNo: the word for true ({@code active}). */
    @ConfigProperty
    private String yesWord;
    /** yesNo: the word for false ({@code inactive}). */
    @ConfigProperty
    private String noWord;
    /** yesNo: a check mark instead of words (parley P43 A). */
    @ConfigProperty(defaultValue = "false")
    private Boolean checkMark;

    /** The text role (RN14.7; phase R2B); none: the slot's default. Described only with the step 2 kinds. */
    @ConfigProperty(requires = GroupTitle.class)
    private TextRole role;

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public Format getFormat() { return format; }
    public void setFormat(Format format) { this.format = format; }

    public String getPattern() { return pattern; }
    public void setPattern(String pattern) { this.pattern = pattern; }

    public Integer getDigits() { return digits; }
    public void setDigits(Integer digits) { this.digits = digits; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public String getCurrencyPath() { return currencyPath; }
    public void setCurrencyPath(String currencyPath) { this.currencyPath = currencyPath; }

    public DateStyle getStyle() { return style; }
    public void setStyle(DateStyle style) { this.style = style; }

    public Boolean getSeconds() { return seconds; }
    public void setSeconds(Boolean seconds) { this.seconds = seconds; }

    public String getYesWord() { return yesWord; }
    public void setYesWord(String yesWord) { this.yesWord = yesWord; }

    public String getNoWord() { return noWord; }
    public void setNoWord(String noWord) { this.noWord = noWord; }

    public Boolean getCheckMark() { return checkMark; }
    public void setCheckMark(Boolean checkMark) { this.checkMark = checkMark; }

    @Override
    public TextRole getRole() { return role; }
    public void setRole(TextRole role) { this.role = role; }
}

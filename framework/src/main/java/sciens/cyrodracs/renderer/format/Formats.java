package sciens.cyrodracs.renderer.format;

import java.util.Currency;
import java.util.Locale;

/**
 * The formatters of Field (renderables.md RN2.7) for Java pieces: what
 * {@code format()} gives inside a renderer injectable (RN6.1, RN6.2; phase
 * 1b-5), so an injectable never formats by hand. The same words as a
 * configured Field with that format, in the reader's locale:
 * {@code format().money(e.getPrice())} reads {@code €12.50},
 * {@code format().date(d, MEDIUM)}, {@code format().date(d, "EEE d. MMM")}.
 * NULL gives an empty text, as in every format.
 */
public final class Formats {

    private final ValueFormatter formatter;
    private final Currency defaultCurrency;

    /**
     * @param locale          the reader's locale (null: the JVM's default format locale)
     * @param defaultCurrency money's currency when none is given (the app's default)
     */
    public Formats(Locale locale, Currency defaultCurrency) {
        this.formatter = new ValueFormatter(locale);
        this.defaultCurrency = defaultCurrency == null ? Currency.getInstance("EUR") : defaultCurrency;
    }

    /** The reader's locale. */
    public Locale locale() { return formatter.getLocale(); }

    private String format(Object value, Format format, String pattern) {
        return formatter.format(value, FormatOptions.of(format, pattern), defaultCurrency);
    }

    /** {@code asIs}: the value's text. */
    public String asIs(Object value) { return format(value, Format.asIs, null); }

    /** {@code number}: grouped, with the fraction digits the value has. */
    public String number(Object value) { return format(value, Format.number, null); }

    /** {@code number} with a pattern ({@code #,##0.0}). */
    public String number(Object value, String pattern) { return format(value, Format.number, pattern); }

    /** {@code decimal} with this many fraction digits. */
    public String decimal(Object value, int digits) {
        return formatter.format(value, new FormatOptions(Format.decimal, null, digits, null, null, null, null, null),
                defaultCurrency);
    }

    /** {@code money} in the app's default currency. */
    public String money(Object value) { return format(value, Format.money, null); }

    /** {@code money} in a currency (ISO 4217 code, e.g. {@code "USD"}). */
    public String money(Object value, String currency) {
        return formatter.format(value, FormatOptions.of(Format.money, null),
                currency == null ? defaultCurrency : Currency.getInstance(currency.trim()));
    }

    /** A money Range in the default currency: {@code €12.00–20.00}; without the second value the first alone. */
    public String moneyRange(Object from, Object to) {
        return formatter.range(from, to, FormatOptions.of(Format.money, null), defaultCurrency, null, null);
    }

    /** A Range in a format, with the dash: {@code 1950–1990}. */
    public String range(Object from, Object to, Format format) {
        return formatter.range(from, to, FormatOptions.of(format, null), defaultCurrency, null, null);
    }

    /** {@code year}: the digits without grouping, from a number or a date. */
    public String year(Object value) { return format(value, Format.year, null); }

    /** {@code date} in style MEDIUM. */
    public String date(Object value) { return format(value, Format.date, null); }

    /** {@code date} in a style. */
    public String date(Object value, DateStyle style) {
        return formatter.format(value, new FormatOptions(Format.date, null, null, style, null, null, null, null),
                defaultCurrency);
    }

    /** {@code date} with a pattern ({@code EEE d. MMM}); day and month names follow the locale. */
    public String date(Object value, String pattern) { return format(value, Format.date, pattern); }

    /** {@code time}: SHORT ({@code 19:30}). */
    public String time(Object value) { return format(value, Format.time, null); }

    /** {@code time} with a pattern ({@code HH:mm}). */
    public String time(Object value, String pattern) { return format(value, Format.time, pattern); }

    /** {@code dateTime}: the date style MEDIUM and a SHORT time. */
    public String dateTime(Object value) { return format(value, Format.dateTime, null); }

    /** {@code dateTime} in a date style. */
    public String dateTime(Object value, DateStyle style) {
        return formatter.format(value, new FormatOptions(Format.dateTime, null, null, style, null, null, null, null),
                defaultCurrency);
    }

    /** {@code enumText}: the constant as words ({@code PART_TIME} reads "Part time") before T1. */
    public String enumText(Object value) { return format(value, Format.enumText, null); }

    /** {@code yesNo}: "yes" / "no". */
    public String yesNo(Object value) { return format(value, Format.yesNo, null); }

    /** {@code yesNo} with a word pair ({@code "active", "inactive"}). */
    public String yesNo(Object value, String yesWord, String noWord) {
        return formatter.format(value, new FormatOptions(Format.yesNo, null, null, null, null, yesWord, noWord, null),
                defaultCurrency);
    }
}

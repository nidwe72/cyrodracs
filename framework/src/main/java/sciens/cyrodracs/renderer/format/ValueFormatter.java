package sciens.cyrodracs.renderer.format;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoField;
import java.time.temporal.TemporalAccessor;
import java.util.Currency;
import java.util.Locale;

/**
 * The one set of formatters (renderables.md RN2.7): turns a value into the
 * words a format gives, in the reader's locale (Java's own rules:
 * {@link NumberFormat}, {@link DateTimeFormatter} with a style). The browser
 * never formats. A NULL value gives an empty text with every format.
 *
 * <ul>
 *   <li>{@code asIs}: {@code String.valueOf(value)}, the text the
 *       former template engine (jmustache, removed in phase 1b-9) printed,
 *       so the converted renderers kept their texts;</li>
 *   <li>{@code number}: grouped, the fraction digits the value has
 *       ({@code 1,200}); {@code decimal}: grouped with {@code digits} fraction
 *       digits (default 2, {@code 12.50}); {@code money}: the locale's
 *       currency format with the currency ({@code € 12,50} / {@code €12.50});
 *       a pattern ({@code #,##0.00}) wins over these;</li>
 *   <li>{@code year}: the year's digits without grouping ({@code 2026}), from
 *       a number or a date;</li>
 *   <li>{@code date}: the date style (default MEDIUM: {@code 12.03.2026} /
 *       {@code 12 Mar 2026}); {@code time}: SHORT ({@code 19:30}), with
 *       seconds MEDIUM ({@code 19:30:05}); {@code dateTime}: the date style
 *       and a SHORT time ({@code 12.03.2026, 19:30}); a pattern wins over the
 *       style; texts in ISO form ({@code 2026-03-12}) are read as dates;</li>
 *   <li>{@code enumText}: before the translations (T1) the constant as words
 *       ({@code POSTAL} reads {@code Postal}, as the framework's built-in
 *       lists word their constants);</li>
 *   <li>{@code yesNo}: the piece's word pair, else {@link #YES_WORD} /
 *       {@link #NO_WORD}; with the check mark {@link #CHECK_MARK} for true and
 *       nothing for false (as the library's cells show a yes/no today).</li>
 * </ul>
 *
 * A value the format cannot read (a text with {@code number}, a date with
 * {@code time}) is shown {@code asIs}.
 */
public final class ValueFormatter {

    /** yesNo's word for true without a word pair (source language until T1, parley P61 A). */
    public static final String YES_WORD = "yes";
    /** yesNo's word for false without a word pair. */
    public static final String NO_WORD = "no";
    /** yesNo's check mark for true (parley P43 A); false shows nothing. */
    public static final String CHECK_MARK = "\u2713";
    /** Range's separator when none is set (RN2.7). */
    public static final String DASH = "\u2013";

    private final Locale locale;

    /** A formatter for the reader's locale. */
    public ValueFormatter(Locale locale) {
        this.locale = locale == null ? Locale.getDefault(Locale.Category.FORMAT) : locale;
    }

    public Locale getLocale() { return locale; }

    /**
     * The words of a value in a format.
     *
     * @param currency money's currency (resolved by the caller); ignored by the other formats
     */
    public String format(Object value, FormatOptions options, Currency currency) {
        if (value == null) return "";
        return switch (options.formatOrAsIs()) {
            case asIs -> String.valueOf(value);
            case number -> number(value, options.pattern());
            case decimal -> decimal(value, options.pattern(), options.digits());
            case money -> value instanceof Number n ? moneyFormat(options.pattern(), currency).format(n)
                    : String.valueOf(value);
            case year -> year(value);
            case date -> dateLike(value, options, Kind.DATE);
            case time -> dateLike(value, options, Kind.TIME);
            case dateTime -> dateLike(value, options, Kind.DATE_TIME);
            case enumText -> value instanceof Enum<?> e ? words(e.name()) : String.valueOf(value);
            case yesNo -> yesNo(value, options);
        };
    }

    /**
     * The words of a Range (RN2.7): both values with the separator
     * ({@code 1950–1990}; money shows its currency once, {@code € 12,00–20,00});
     * without the second value the first alone, or with the open-end word
     * after the separator ({@code 1950–Now}); without the first value nothing.
     *
     * @param separator between the values; {@link #DASH} when null
     */
    public String range(Object from, Object to, FormatOptions options, Currency currency,
                        String separator, String openEndWord) {
        if (from == null) return "";
        String sep = separator == null ? DASH : separator;
        if (to == null) {
            String first = format(from, options, currency);
            return openEndWord == null ? first : first + sep + openEndWord;
        }
        if (options.formatOrAsIs() == Format.money && from instanceof Number a && to instanceof Number b) {
            DecimalFormat full = moneyFormat(options.pattern(), currency);
            String prefix = full.getPositivePrefix();
            String suffix = full.getPositiveSuffix();
            DecimalFormat bare = (DecimalFormat) full.clone();
            bare.setPositivePrefix("");
            bare.setPositiveSuffix("");
            bare.setNegativePrefix("-");
            bare.setNegativeSuffix("");
            if (isNegative(a)) return full.format(a) + sep + full.format(b);
            return prefix + bare.format(a) + sep + bare.format(b) + suffix;
        }
        return format(from, options, currency) + sep + format(to, options, currency);
    }

    // ---- numbers ----

    private String number(Object value, String pattern) {
        if (!(value instanceof Number n)) return String.valueOf(value);
        NumberFormat f = pattern != null ? patternFormat(pattern) : NumberFormat.getNumberInstance(locale);
        if (pattern == null) f.setMaximumFractionDigits(340);
        return f.format(n);
    }

    private String decimal(Object value, String pattern, Integer digits) {
        if (!(value instanceof Number n)) return String.valueOf(value);
        if (pattern != null) return patternFormat(pattern).format(n);
        NumberFormat f = NumberFormat.getNumberInstance(locale);
        int d = digits == null ? 2 : Math.max(0, digits);
        f.setMinimumFractionDigits(d);
        f.setMaximumFractionDigits(d);
        return f.format(n);
    }

    private DecimalFormat moneyFormat(String pattern, Currency currency) {
        DecimalFormat f = pattern != null ? patternFormat(pattern) : (DecimalFormat) NumberFormat.getCurrencyInstance(locale);
        if (currency != null) {
            f.setCurrency(currency);
            if (pattern == null) {
                f.setMinimumFractionDigits(currency.getDefaultFractionDigits());
                f.setMaximumFractionDigits(currency.getDefaultFractionDigits());
            }
        }
        return f;
    }

    private DecimalFormat patternFormat(String pattern) {
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale));
    }

    private static boolean isNegative(Number n) {
        if (n instanceof BigDecimal b) return b.signum() < 0;
        if (n instanceof BigInteger b) return b.signum() < 0;
        return n.doubleValue() < 0;
    }

    // ---- years, dates, times ----

    private String year(Object value) {
        if (value instanceof Number n) return String.valueOf(n.longValue());
        TemporalAccessor t = temporal(value);
        if (t != null && t.isSupported(ChronoField.YEAR)) return String.valueOf(t.get(ChronoField.YEAR));
        return String.valueOf(value);
    }

    private enum Kind { DATE, TIME, DATE_TIME }

    private String dateLike(Object value, FormatOptions options, Kind kind) {
        TemporalAccessor t = temporal(value);
        if (t == null) return String.valueOf(value);
        boolean hasDate = t.isSupported(ChronoField.EPOCH_DAY);
        boolean hasTime = t.isSupported(ChronoField.NANO_OF_DAY);
        try {
            if (options.pattern() != null) return DateTimeFormatter.ofPattern(options.pattern(), locale).format(t);
            FormatStyle dateStyle = style(options.style());
            DateTimeFormatter f = switch (kind) {
                case DATE -> hasDate ? DateTimeFormatter.ofLocalizedDate(dateStyle) : null;
                case TIME -> hasTime ? DateTimeFormatter.ofLocalizedTime(
                        Boolean.TRUE.equals(options.seconds()) ? FormatStyle.MEDIUM : FormatStyle.SHORT) : null;
                case DATE_TIME -> hasDate && hasTime ? DateTimeFormatter.ofLocalizedDateTime(dateStyle, FormatStyle.SHORT)
                        : hasDate ? DateTimeFormatter.ofLocalizedDate(dateStyle) : null;
            };
            return f == null ? String.valueOf(value) : f.withLocale(locale).format(t);
        } catch (DateTimeException e) {
            return String.valueOf(value);
        }
    }

    private static FormatStyle style(DateStyle style) {
        if (style == null) return FormatStyle.MEDIUM;
        return switch (style) {
            case SHORT -> FormatStyle.SHORT;
            case MEDIUM -> FormatStyle.MEDIUM;
            case LONG -> FormatStyle.LONG;
        };
    }

    /** The value as a date and/or time, or null when it is none (a text in ISO form is read). */
    private static TemporalAccessor temporal(Object value) {
        if (value instanceof LocalDate || value instanceof LocalDateTime || value instanceof LocalTime
                || value instanceof Year || value instanceof YearMonth) {
            return (TemporalAccessor) value;
        }
        if (value instanceof java.time.OffsetDateTime o) return o.toLocalDateTime();
        if (value instanceof java.time.ZonedDateTime z) return z.toLocalDateTime();
        if (value instanceof Instant i) return LocalDateTime.ofInstant(i, ZoneId.systemDefault());
        if (value instanceof java.sql.Date d) return d.toLocalDate();
        if (value instanceof java.sql.Time t) return t.toLocalTime();
        if (value instanceof java.sql.Timestamp ts) return ts.toLocalDateTime();
        if (value instanceof java.util.Date d) return LocalDateTime.ofInstant(d.toInstant(), ZoneId.systemDefault());
        if (value instanceof CharSequence s) {
            String text = s.toString().trim();
            try { return LocalDateTime.parse(text); } catch (DateTimeParseException e) { /* next */ }
            try { return LocalDate.parse(text); } catch (DateTimeParseException e) { /* next */ }
            try { return LocalTime.parse(text); } catch (DateTimeParseException e) { /* none */ }
        }
        return null;
    }

    // ---- words ----

    private static String yesNo(Object value, FormatOptions options) {
        if (!(value instanceof Boolean b)) return String.valueOf(value);
        if (Boolean.TRUE.equals(options.checkMark())) return b ? CHECK_MARK : "";
        if (b) return options.yesWord() != null ? options.yesWord() : YES_WORD;
        return options.noWord() != null ? options.noWord() : NO_WORD;
    }

    /** An enum constant as words: {@code POSTAL} as "Postal", {@code PART_TIME} as "Part time". */
    static String words(String constant) {
        String text = constant.replaceAll("_+", " ").trim().toLowerCase(Locale.ROOT);
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}

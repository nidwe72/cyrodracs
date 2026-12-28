package sciens.cyrodracs.renderer.format;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Currency;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The words of each format (renderables.md RN2.7; phase 1a-3). */
class ValueFormatterTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");
    private static final Locale DE = Locale.forLanguageTag("de-DE");
    private static final Currency EUR = Currency.getInstance("EUR");

    private final ValueFormatter gb = new ValueFormatter(GB);
    private final ValueFormatter de = new ValueFormatter(DE);

    private static FormatOptions f(Format format) {
        return FormatOptions.of(format, null);
    }

    private static FormatOptions p(Format format, String pattern) {
        return FormatOptions.of(format, pattern);
    }

    @Test
    void nullIsEmptyInEveryFormat() {
        for (Format format : Format.values()) assertEquals("", gb.format(null, f(format), EUR), format.name());
        assertEquals("", gb.range(null, 5, f(Format.number), EUR, null, "Now"), "a Range without its first value");
    }

    @Test
    void asIsPrintsWhatTheTemplateEnginePrints() {
        assertEquals("12.50", gb.format(new BigDecimal("12.50"), f(Format.asIs), EUR));
        assertEquals("2026", de.format(2026, f(Format.asIs), EUR), "no grouping, no locale");
        assertEquals("true", gb.format(true, f(Format.asIs), EUR));
        assertEquals("FREE", gb.format(Kind.FREE, f(Format.asIs), EUR));
        assertEquals("2026-03-12", gb.format(LocalDate.of(2026, 3, 12), f(null), EUR), "no format = asIs");
    }

    enum Kind { FREE, PART_TIME }

    @Test
    void numbers() {
        assertEquals("1,200", gb.format(1200, f(Format.number), EUR));
        assertEquals("1.200", de.format(1200, f(Format.number), EUR));
        assertEquals("1,200.5", gb.format(new BigDecimal("1200.5"), f(Format.number), EUR), "the digits the value has");
        assertEquals("12.50", gb.format(new BigDecimal("12.5"), f(Format.decimal), EUR), "decimal: 2 digits by default");
        assertEquals("12,5", de.format(12.5, new FormatOptions(Format.decimal, null, 1, null, null, null, null, null), EUR));
        assertEquals("0012", gb.format(12, p(Format.number, "0000"), EUR), "a pattern wins");
        assertEquals("1.200,00", de.format(1200, p(Format.decimal, "#,##0.00"), EUR), "pattern symbols follow the locale");
        assertEquals("abc", gb.format("abc", f(Format.number), EUR), "not a number: as is");
    }

    @Test
    void money() {
        assertEquals("€12.50", gb.format(new BigDecimal("12.5"), f(Format.money), EUR));
        assertEquals("12,50\u00a0€", de.format(new BigDecimal("12.5"), f(Format.money), EUR));
        assertEquals("US$12.00", gb.format(12, f(Format.money), Currency.getInstance("USD")));
        assertEquals("€ 12.5", gb.format(12.5, p(Format.money, "¤ 0.0"), EUR), "a pattern wins");
    }

    @Test
    void ranges() {
        assertEquals("€12.00–20.00", gb.range(12, 20, f(Format.money), EUR, null, null), "the currency once");
        assertEquals("12,00–20,00\u00a0€", de.range(12, 20, f(Format.money), EUR, null, null), "a suffix currency once");
        assertEquals("€12.00", gb.range(12, null, f(Format.money), EUR, null, null), "the first value alone");
        assertEquals("1950–Now", gb.range(1950, null, f(Format.year), EUR, null, "Now"), "the open-end word");
        assertEquals("1950-Now", gb.range(1950, null, f(Format.year), EUR, "-", "Now"), "photracs' separator");
        assertEquals("1950-1990", gb.range(1950, 1990, f(Format.year), EUR, "-", "Now"));
    }

    @Test
    void years() {
        assertEquals("2026", de.format(2026, f(Format.year), EUR), "never grouped");
        assertEquals("2026", gb.format(LocalDate.of(2026, 3, 12), f(Format.year), EUR));
        assertEquals("2026", gb.format("2026-03-12", f(Format.year), EUR), "an ISO date text");
    }

    @Test
    void datesAndTimes() {
        LocalDate d = LocalDate.of(2026, 3, 12);
        assertEquals("12.03.2026", de.format(d, f(Format.date), EUR), "MEDIUM by default");
        assertEquals("12 Mar 2026", gb.format(d, f(Format.date), EUR));
        assertEquals("12/03/2026", gb.format(d, new FormatOptions(Format.date, null, null, DateStyle.SHORT, null, null, null, null), EUR));
        assertEquals("Do. 12. März", de.format(d, p(Format.date, "EEE d. MMMM"), EUR), "pattern; names follow the locale");
        assertEquals("12.03.2026", de.format("2026-03-12", f(Format.date), EUR), "an ISO date text");
        assertEquals("19:30", gb.format(LocalTime.of(19, 30, 5), f(Format.time), EUR));
        assertEquals("19:30:05", gb.format(LocalTime.of(19, 30, 5),
                new FormatOptions(Format.time, null, null, null, true, null, null, null), EUR));
        assertEquals("7.30", gb.format(LocalTime.of(7, 30), p(Format.time, "H.mm"), EUR));
        assertEquals("12.03.2026, 19:30", de.format(LocalDateTime.of(2026, 3, 12, 19, 30), f(Format.dateTime), EUR));
        assertEquals("12.03.2026", de.format(d, f(Format.dateTime), EUR), "a date without time: the date");
        assertEquals("19:30", gb.format(LocalTime.of(19, 30), f(Format.date), EUR), "a time is no date: as is");
    }

    @Test
    void words() {
        assertEquals("Free", gb.format(Kind.FREE, f(Format.enumText), EUR));
        assertEquals("Part time", gb.format(Kind.PART_TIME, f(Format.enumText), EUR));
        assertEquals("yes", gb.format(true, f(Format.yesNo), EUR));
        assertEquals("no", gb.format(false, f(Format.yesNo), EUR));
        FormatOptions pair = new FormatOptions(Format.yesNo, null, null, null, null, "active", "inactive", false);
        assertEquals("active", gb.format(true, pair, EUR));
        assertEquals("inactive", gb.format(false, pair, EUR));
        FormatOptions mark = new FormatOptions(Format.yesNo, null, null, null, null, null, null, true);
        assertEquals("\u2713", gb.format(true, mark, EUR));
        assertEquals("", gb.format(false, mark, EUR), "false shows nothing, as the library's cells");
    }
}

package sciens.cyrodracs.appconfig.value;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The three ISO text converters of playground decision QT = A (model v5 1.3, phase D2b). */
class DateConvertersTest {

    private final LocalDateConverter date = new LocalDateConverter();
    private final LocalTimeConverter time = new LocalTimeConverter();
    private final LocalDateTimeConverter dateTime = new LocalDateTimeConverter();

    @Test
    void localDateIsIsoText() {
        assertEquals("1990-04-01", date.convertToDatabaseColumn(LocalDate.of(1990, 4, 1)));
        assertEquals(LocalDate.of(1990, 4, 1), date.convertToEntityAttribute("1990-04-01"));
    }

    @Test
    void localTimeIsIsoTextWithMinutesOrSeconds() {
        assertEquals("18:30", time.convertToDatabaseColumn(LocalTime.of(18, 30)));
        assertEquals("08:05:09", time.convertToDatabaseColumn(LocalTime.of(8, 5, 9)));
        assertEquals(LocalTime.of(18, 30), time.convertToEntityAttribute("18:30"));
        assertEquals(LocalTime.of(18, 30), time.convertToEntityAttribute("18:30:00"));
    }

    @Test
    void localDateTimeIsIsoTextAlwaysWithTAndSeconds() {
        assertEquals("2026-06-01T18:30:00", dateTime.convertToDatabaseColumn(LocalDateTime.of(2026, 6, 1, 18, 30)));
        assertEquals("2026-06-01T18:30:00.5",
                dateTime.convertToDatabaseColumn(LocalDateTime.of(2026, 6, 1, 18, 30, 0, 500_000_000)));
        assertEquals(LocalDateTime.of(2026, 6, 1, 18, 30), dateTime.convertToEntityAttribute("2026-06-01T18:30:00"));
        assertEquals(LocalDateTime.of(2026, 6, 1, 18, 30), dateTime.convertToEntityAttribute("2026-06-01T18:30"));
    }

    @Test
    void aBlankInsteadOfTCannotBeRead() {
        assertThrows(DateTimeParseException.class, () -> dateTime.convertToEntityAttribute("2026-06-01 18:30"));
    }

    @Test
    void nullAndEmptyAreNull() {
        assertNull(date.convertToDatabaseColumn(null));
        assertNull(time.convertToDatabaseColumn(null));
        assertNull(dateTime.convertToDatabaseColumn(null));
        assertNull(date.convertToEntityAttribute(null));
        assertNull(time.convertToEntityAttribute(""));
        assertNull(dateTime.convertToEntityAttribute(""));
    }

    @Test
    void theTextSortsLikeTheValues() {
        List<LocalDateTime> values = List.of(LocalDateTime.of(2025, 12, 31, 23, 59, 59),
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 9, 0),
                LocalDateTime.of(2026, 10, 1, 10, 0, 1));
        List<String> texts = values.stream().map(dateTime::convertToDatabaseColumn).toList();
        assertEquals(texts, texts.stream().sorted().toList());
        List<String> dates = Stream.of(LocalDate.of(999, 1, 1), LocalDate.of(2026, 2, 1), LocalDate.of(2026, 10, 1))
                .map(date::convertToDatabaseColumn).toList();
        assertEquals(dates, dates.stream().sorted().toList());
    }
}

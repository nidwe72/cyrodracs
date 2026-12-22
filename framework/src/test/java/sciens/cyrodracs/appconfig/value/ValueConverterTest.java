package sciens.cyrodracs.appconfig.value;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

/** Bug-fix plan B2 step 3: one converter for forms, expressions and filters. */
class ValueConverterTest {

    /** A local enum: the framework's unit tests use no application class (separation phase S4c1). */
    enum Segment { ENTRY_LEVEL, ENTHUSIAST, PROSUMER, PROFESSIONAL }

    @Test
    void wholeNumbersAcceptDecimalZero() {
        assertEquals(12, ValueConverter.convert("12.0", Integer.class));
        assertEquals(12L, ValueConverter.convert(12.0, Long.class));
        assertEquals((short) 3, ValueConverter.convert("3", Short.class));
        assertEquals(BigInteger.TEN, ValueConverter.convert("10.00", BigInteger.class));
        assertThrows(IllegalArgumentException.class, () -> ValueConverter.convert("12.5", Integer.class));
    }

    @Test
    void decimalsAndText() {
        assertEquals(new BigDecimal("1.50"), ValueConverter.convert("1.50", BigDecimal.class));
        assertEquals("", ValueConverter.convert("", String.class));
        assertNull(ValueConverter.convert("  ", Integer.class));
        assertNull(ValueConverter.convert(null, String.class));
    }

    @Test
    void enumsAndDates() {
        Segment any = Segment.values()[0];
        assertEquals(any, ValueConverter.convert(any.name(), Segment.class));
        assertEquals(LocalDate.of(2026, 12, 12), ValueConverter.convert("2026-12-12", LocalDate.class));
        assertEquals(LocalDate.of(2026, 12, 12), ValueConverter.convert("2026-12-12T08:00", LocalDate.class));
        assertEquals(java.sql.Date.valueOf("2026-12-12"), ValueConverter.convert("2026-12-12", java.sql.Date.class));
        assertEquals(YearMonth.of(1940, 5), ValueConverter.convert("1940-05", YearMonth.class));
        assertEquals(LocalTime.of(10, 30), ValueConverter.convert("10:30", LocalTime.class));
        assertEquals(LocalDateTime.of(2026, 12, 12, 8, 5), ValueConverter.convert("2026-12-12T08:05", LocalDateTime.class));
        assertEquals(OffsetDateTime.parse("2026-12-12T08:05+01:00"),
                ValueConverter.convert("2026-12-12T08:05+01:00", OffsetDateTime.class));
        assertEquals(Instant.parse("2026-12-12T07:05:00Z"),
                ValueConverter.convert("2026-12-12T08:05+01:00", Instant.class));
        assertNotNull(ValueConverter.convert("2026-12-12T08:05", Instant.class));
    }

    @Test
    void unknownEnumValueIsAReadableError() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ValueConverter.convert("NOPE", Segment.class));
        assertTrue(e.getMessage().contains("NOPE"), e.getMessage());
    }

    @Test
    void wrongNumbersHaveAShortTextForTheField() {
        // FC1, validity.md VR4
        InvalidValueException fraction = assertThrows(InvalidValueException.class,
                () -> ValueConverter.convert(19.5, Integer.class));
        assertEquals("whole number expected", fraction.getFieldMessage());
        assertEquals("'19.5' is not a valid Integer value", fraction.getMessage());
        assertEquals("number too large", assertThrows(InvalidValueException.class,
                () -> ValueConverter.convert("99999999999", Integer.class)).getFieldMessage());
        assertEquals("number too large", assertThrows(InvalidValueException.class,
                () -> ValueConverter.convert("1e400", Double.class)).getFieldMessage());
        assertEquals("'abc' is not a valid Double value", assertThrows(InvalidValueException.class,
                () -> ValueConverter.convert("abc", Double.class)).getFieldMessage());
    }
}

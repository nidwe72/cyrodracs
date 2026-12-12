package sciens.cyrodracs.appconfig.value;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

/**
 * Converts a value sent by a form (or written in a filter) to the Java
 * type of an entity attribute (bug-fix plan B2). The one converter used
 * when saving forms ({@code DataFormPersistenceService}), when building
 * the entity an expression sees ({@code EditorEntityBuilder}) and when
 * filtering ({@code FilterExecutor}).
 *
 * <p>Rules: {@code null} and blank text become {@code null}; whole numbers
 * accept "12.0" (a number field sends decimals) but not "12.5"; dates and
 * times are ISO-8601; a date-time without offset is read in the server's
 * time zone for {@code Instant} and {@code OffsetDateTime}.
 */
public final class ValueConverter {

    private ValueConverter() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object convert(Object value, Class<?> targetType) {
        if (value == null) return null;
        if (targetType.isInstance(value) && !(value instanceof String)) return value;
        String s = value.toString();
        if (targetType == String.class) return s;
        if (s.isBlank()) return null;
        s = s.trim();
        try {
            if (targetType == Long.class || targetType == long.class) return wholeNumber(s).longValueExact();
            if (targetType == Integer.class || targetType == int.class) return wholeNumber(s).intValueExact();
            if (targetType == Short.class || targetType == short.class) return wholeNumber(s).shortValueExact();
            if (targetType == BigInteger.class) return wholeNumber(s).toBigIntegerExact();
            if (targetType == Double.class || targetType == double.class) return Double.valueOf(s);
            if (targetType == Float.class || targetType == float.class) return Float.valueOf(s);
            if (targetType == BigDecimal.class) return new BigDecimal(s);
            if (targetType == Boolean.class || targetType == boolean.class) return Boolean.valueOf(s);
            if (targetType.isEnum()) return Enum.valueOf((Class<Enum>) targetType, s);
            if (targetType == YearMonth.class) {
                return YearMonth.parse(s.length() > 7 && s.charAt(4) == '-' && s.charAt(7) == '-'
                        ? s.substring(0, 7) : s);
            }
            if (targetType == LocalDate.class) return LocalDate.parse(dateOnly(s));
            if (targetType == java.sql.Date.class) return java.sql.Date.valueOf(LocalDate.parse(dateOnly(s)));
            if (targetType == LocalTime.class) return LocalTime.parse(s);
            if (targetType == LocalDateTime.class) return localDateTime(s);
            if (targetType == OffsetDateTime.class) return offsetDateTime(s);
            if (targetType == Instant.class) return offsetDateTime(s).toInstant();
        } catch (ArithmeticException | NumberFormatException | DateTimeParseException e) {
            throw new IllegalArgumentException("'" + s + "' is not a valid "
                    + targetType.getSimpleName() + " value", e);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("'" + s + "' is not a value of "
                    + targetType.getSimpleName(), e);
        }
        return value;
    }

    /** "12", "12.0" → 12; "12.5" fails with ArithmeticException. */
    private static BigDecimal wholeNumber(String s) {
        BigDecimal d = new BigDecimal(s).stripTrailingZeros();
        if (d.scale() > 0) throw new ArithmeticException("not a whole number");
        return d;
    }

    private static String dateOnly(String s) {
        return s.length() > 10 && s.charAt(10) == 'T' ? s.substring(0, 10) : s;
    }

    private static LocalDateTime localDateTime(String s) {
        if (s.length() == 10) return LocalDate.parse(s).atStartOfDay();
        try {
            return LocalDateTime.parse(s);
        } catch (DateTimeParseException e) {
            return OffsetDateTime.parse(s).toLocalDateTime();
        }
    }

    private static OffsetDateTime offsetDateTime(String s) {
        try {
            return OffsetDateTime.parse(s);
        } catch (DateTimeParseException e) {
            LocalDateTime local = localDateTime(s);
            return local.atZone(ZoneId.systemDefault()).toOffsetDateTime();
        }
    }
}

package sciens.cyrodracs.appconfig.value;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * A date with a clock time stored as ISO text {@code 2026-06-01T18:30:00}
 * (playground decision QT = A, model v5 1.3), built like
 * {@link YearMonthConverter}; used with an explicit
 * {@code @Convert(converter = LocalDateTimeConverter.class)}. Written always
 * with {@code T} and seconds ({@link DateTimeFormatter#ISO_LOCAL_DATE_TIME};
 * a fraction only when not zero), so values to the second have a fixed width
 * and sort and filter (through this converter) like the moments. Reading
 * needs ISO: a blank instead of {@code T} cannot be read. Empty text is null.
 * Moments ({@code Instant}) and zoned times are not covered (gap list).
 */
@Converter
public class LocalDateTimeConverter implements AttributeConverter<LocalDateTime, String> {

    @Override
    public String convertToDatabaseColumn(LocalDateTime attribute) {
        return attribute != null ? DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(attribute) : null;
    }

    @Override
    public LocalDateTime convertToEntityAttribute(String dbData) {
        return dbData != null && !dbData.isEmpty() ? LocalDateTime.parse(dbData) : null;
    }
}

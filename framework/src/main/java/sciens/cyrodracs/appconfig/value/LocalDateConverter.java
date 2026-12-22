package sciens.cyrodracs.appconfig.value;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalDate;

/**
 * A calendar date stored as ISO text {@code 1990-04-01} (playground decision
 * QT = A, model v5 1.3), built like {@link YearMonthConverter}; used with an
 * explicit {@code @Convert(converter = LocalDateConverter.class)}. The text
 * has a fixed width, so it sorts and filters (the filters compare through
 * this converter) like the date. Reading needs ISO; empty text is null.
 */
@Converter
public class LocalDateConverter implements AttributeConverter<LocalDate, String> {

    @Override
    public String convertToDatabaseColumn(LocalDate attribute) {
        return attribute != null ? attribute.toString() : null;
    }

    @Override
    public LocalDate convertToEntityAttribute(String dbData) {
        return dbData != null && !dbData.isEmpty() ? LocalDate.parse(dbData) : null;
    }
}

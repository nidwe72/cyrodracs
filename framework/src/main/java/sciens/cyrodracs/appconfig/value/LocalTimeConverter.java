package sciens.cyrodracs.appconfig.value;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalTime;

/**
 * A clock time stored as ISO text (playground decision QT = A, model v5 1.3),
 * built like {@link YearMonthConverter}; used with an explicit
 * {@code @Convert(converter = LocalTimeConverter.class)}. Written as
 * {@link LocalTime#toString()}: {@code 18:30} for whole minutes (the form of
 * the demo's dump), {@code 18:30:15} with seconds. The filters compare the
 * text through this converter, so values of one precision compare like the
 * times. Reading needs ISO; empty text is null.
 */
@Converter
public class LocalTimeConverter implements AttributeConverter<LocalTime, String> {

    @Override
    public String convertToDatabaseColumn(LocalTime attribute) {
        return attribute != null ? attribute.toString() : null;
    }

    @Override
    public LocalTime convertToEntityAttribute(String dbData) {
        return dbData != null && !dbData.isEmpty() ? LocalTime.parse(dbData) : null;
    }
}

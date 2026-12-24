package sciens.cyrodracs.appconfig.value;

import jakarta.persistence.Entity;

import java.lang.reflect.Method;

/** Helpers for values going to and from forms (bug-fix plan B2). */
public final class FormValues {

    private FormValues() {}

    /** Empty or whitespace-only text counts as no value. */
    public static boolean isBlank(Object value) {
        return value == null || (value instanceof String s && s.isBlank());
    }

    /**
     * A value as a form receives it: a related record becomes its id, a
     * decimal its text with every digit of its scale ({@link #decimal}).
     */
    public static Object toClient(Object value) {
        if (value == null) return null;
        if (value instanceof java.math.BigDecimal d) return decimal(d);
        Class<?> c = value.getClass();
        while (c != null && c != Object.class) {
            if (c.isAnnotationPresent(Entity.class)) {
                try {
                    Method getId = value.getClass().getMethod("getId");
                    return getId.invoke(value);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Cannot read id of " + value.getClass().getSimpleName(), e);
                }
            }
            c = c.getSuperclass();
        }
        return value;
    }

    /**
     * A decimal as the client receives it: text, {@code "12.50"}
     * (`dataForms.md` DF2, FB7). As a JSON number 12.50 would reach the
     * web app as 12.5 (Dart reads it as a double); the text keeps the
     * scale the record was loaded with. Filters and sorting are not
     * touched: they run in SQL on the stored number.
     */
    public static String decimal(java.math.BigDecimal value) {
        return value.toPlainString();
    }
}

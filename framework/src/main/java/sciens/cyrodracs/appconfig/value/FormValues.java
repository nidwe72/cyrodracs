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

    /** A value as a form receives it: a related record becomes its id. */
    public static Object toClient(Object value) {
        if (value == null) return null;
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
}

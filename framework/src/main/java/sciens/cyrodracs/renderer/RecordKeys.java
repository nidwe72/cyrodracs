package sciens.cyrodracs.renderer;

import java.lang.reflect.Method;

/**
 * The identity of a record for the renderer (renderables.md RN8, RN12): its id
 * where it has one (an entity's {@code getId()}, read without loading a
 * Hibernate proxy), else its object identity (a record built in memory).
 */
final class RecordKeys {

    private RecordKeys() {}

    /** The record's id, or null when it has none. */
    static Object idOf(Object record) {
        if (record == null) return null;
        try {
            Method m = record.getClass().getMethod("getId");
            if (m.getParameterCount() != 0 || m.getReturnType() == void.class) return null;
            return m.invoke(record);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** A key unique per record: entity class and id, else the object identity. */
    static String keyOf(Object record) {
        if (record == null) return "null";
        Object id = idOf(record);
        String type = entityName(record.getClass());
        return id != null ? type + ":" + id : type + "@" + Integer.toHexString(System.identityHashCode(record));
    }

    /** The class name without a proxy suffix ({@code Contact$HibernateProxy$…} → {@code Contact}). */
    static String entityName(Class<?> type) {
        String name = type.getSimpleName();
        int cut = name.indexOf('$');
        return cut > 0 ? name.substring(0, cut) : name;
    }
}

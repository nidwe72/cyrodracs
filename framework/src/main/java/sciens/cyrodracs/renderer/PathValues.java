package sciens.cyrodracs.renderer;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;

/**
 * A record's value at a dotted path ({@code company.name}) and the test "is
 * set" of renderables.md RN3.2, shared by the path form of the visibility rule
 * and the word pieces ({@link RenderService}).
 */
public final class PathValues {

    private PathValues() {}

    /**
     * The value at the path: each part is read by its getter ({@code getName},
     * {@code isActive}), a public no-argument method of that name, a map key,
     * or the field itself. A NULL on the way gives NULL ({@code partOf.name}
     * without a {@code partOf}).
     *
     * @throws IllegalArgumentException when a part is not a property of the value before it (a typo)
     */
    public static Object valueAt(Object record, String path) {
        Object value = record;
        for (String part : path.split("\\.", -1)) {
            if (value == null) return null;
            value = property(value, part, path);
        }
        return value;
    }

    /**
     * RN3.2: a yes/no is set when true, a list (or map, or array) when it has
     * items, every other value (texts and numbers included, zero too) when it
     * is not NULL. An empty text is never stored (RN3.3), so a text needs no
     * test of its own.
     */
    public static boolean isSet(Object value) {
        if (value == null) return false;
        if (value instanceof Boolean b) return b;
        if (value instanceof Collection<?> c) return !c.isEmpty();
        if (value instanceof Map<?, ?> m) return !m.isEmpty();
        if (value.getClass().isArray()) return Array.getLength(value) > 0;
        return true;
    }

    /**
     * The declared type at a dotted path of a class ({@code series.organiser}
     * of Event: Contact), read from getters or fields; null when a part is
     * not a property (the checker's type test of a Ref, RN2.4).
     */
    public static Class<?> typeAt(Class<?> type, String path) {
        if (type == null || path == null || path.isEmpty()) return null;
        Class<?> current = type;
        for (String part : path.split("\\.", -1)) {
            current = propertyType(current, part);
            if (current == null) return null;
        }
        return current;
    }

    /**
     * The element type of a list path ({@code tags} of a class with a
     * {@code List<Tag> getTags()}): the type argument of the collection, or
     * the component type of an array; null when unknown (the checker's type
     * test of an Each, RN2.4; phase 1b-4).
     */
    public static Class<?> elementTypeAt(Class<?> type, String path) {
        if (type == null || path == null || path.isEmpty()) return null;
        int dot = path.lastIndexOf('.');
        Class<?> owner = dot < 0 ? type : typeAt(type, path.substring(0, dot));
        String part = path.substring(dot + 1);
        if (owner == null || part.isEmpty()) return null;
        java.lang.reflect.Type generic = null;
        String capital = Character.toUpperCase(part.charAt(0)) + part.substring(1);
        Method m = publicMethod(owner, "get" + capital);
        if (m != null) generic = m.getGenericReturnType();
        for (Class<?> c = owner; generic == null && c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                generic = c.getDeclaredField(part).getGenericType();
            } catch (NoSuchFieldException e) {
                // try the superclass
            }
        }
        if (generic instanceof Class<?> c && c.isArray()) return c.getComponentType();
        if (generic instanceof java.lang.reflect.ParameterizedType pt && pt.getActualTypeArguments().length == 1
                && pt.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }
        return null;
    }

    private static Class<?> propertyType(Class<?> type, String part) {
        if (part.isEmpty()) return null;
        String capital = Character.toUpperCase(part.charAt(0)) + part.substring(1);
        for (String name : new String[]{"get" + capital, "is" + capital}) {
            Method m = publicMethod(type, name);
            if (m != null) return m.getReturnType();
        }
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(part);
                if (!Modifier.isStatic(f.getModifiers())) return f.getType();
            } catch (NoSuchFieldException e) {
                // try the superclass
            }
        }
        return null;
    }

    private static Object property(Object value, String part, String path) {
        if (value instanceof Map<?, ?> map) return map.get(part);
        String capital = part.isEmpty() ? part : Character.toUpperCase(part.charAt(0)) + part.substring(1);
        for (String name : new String[]{"get" + capital, "is" + capital, part}) {
            Method m = publicMethod(value.getClass(), name);
            if (m != null) {
                try {
                    return m.invoke(value);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                } catch (InvocationTargetException e) {
                    throw new IllegalStateException("Reading '" + path + "' failed at " + name + "()", e.getCause());
                }
            }
        }
        for (Class<?> c = value.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(part);
                if (Modifier.isStatic(f.getModifiers())) break;
                f.setAccessible(true);
                return f.get(value);
            } catch (NoSuchFieldException e) {
                // try the superclass
            } catch (IllegalAccessException | RuntimeException e) {
                break;
            }
        }
        throw new IllegalArgumentException("'" + part + "' of the path '" + path + "' is not a property of "
                + value.getClass().getName());
    }

    private static Method publicMethod(Class<?> type, String name) {
        try {
            Method m = type.getMethod(name);
            if (m.getReturnType() == void.class || Modifier.isStatic(m.getModifiers())) return null;
            if (!Modifier.isPublic(m.getDeclaringClass().getModifiers())) m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}

package sciens.cyrodracs.renderer;

import org.hibernate.Hibernate;
import org.hibernate.proxy.HibernateProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Currency;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Isolated copies of records for Java pieces and expression rules
 * (renderables.md RN6.2, parley P25 A, P38 A, P51 A, P52 A; phase 1b-5).
 *
 * <ul>
 *   <li><b>One copy per row</b> (P51 A): every row (a record handed to the
 *       render call) has its own identity map; a related record reached in
 *       the row (a Ref's target, an Each's item) is copied into the same map,
 *       so within a row each record has one copy and cycles end
 *       ({@code Contact.partOf}). Rows share nothing.</li>
 *   <li>Made in the <b>request thread</b>, after the collect rounds: a load
 *       round makes the copies stale ({@link #clear}); the worker thread
 *       never touches the database session.</li>
 *   <li>It follows <b>exactly what was loaded</b>, no fixed depth: an
 *       uninitialised Hibernate proxy or collection is not loaded and becomes
 *       NULL or an empty collection in the copy, logged once per type and
 *       field (P52 A); an initialised proxy is unwrapped to its real class.</li>
 *   <li>Immutable values (String, numbers, BigDecimal, java.time, enums,
 *       UUID, Currency, Locale, records) are shared; collections, maps,
 *       arrays, {@code Date} and {@code Calendar} are copied; any other
 *       object is copied field by field through a no-argument constructor
 *       (every JPA entity has one). A class without one is shared and logged
 *       once (no entity is such a class).</li>
 * </ul>
 *
 * Fields are copied by reflection over the class and its superclasses rather
 * than through the JPA metamodel, so records built in memory (tests, the
 * editor preview) are copied the same way (decided while building 1b-5).
 * Used by one request thread.
 */
final class IsolatedCopies {

    private static final Logger log = LoggerFactory.getLogger(IsolatedCopies.class);
    /** Type and field of references found not loaded, logged once each (P52 A). */
    private static final Set<String> LOGGED_UNLOADED = ConcurrentHashMap.newKeySet();
    /** Classes shared because they cannot be copied, logged once each. */
    private static final Set<String> LOGGED_SHARED = ConcurrentHashMap.newKeySet();

    private static final Set<Class<?>> IMMUTABLE = Set.of(String.class, Boolean.class, Character.class, Byte.class,
            Short.class, Integer.class, Long.class, Float.class, Double.class, BigDecimal.class, BigInteger.class,
            UUID.class, Currency.class, Locale.class, Class.class, java.net.URI.class);

    private final Map<Object, IdentityHashMap<Object, Object>> byRow = new IdentityHashMap<>();
    private int copiedObjects;

    /** The copy of a record within a row (the row itself, or a record reached from it). */
    Object copy(Object row, Object record) {
        IdentityHashMap<Object, Object> seen = byRow.computeIfAbsent(row == null ? record : row,
                r -> new IdentityHashMap<>());
        return copyValue(record, seen, null, null);
    }

    /** Forgets every copy (a collect round loaded more; the next copy follows what is loaded now). */
    void clear() {
        byRow.clear();
    }

    /** Objects copied so far (for measurements and tests). */
    int copiedObjects() {
        return copiedObjects;
    }

    private Object copyValue(Object value, IdentityHashMap<Object, Object> seen, String owner, String field) {
        if (value == null || isImmutable(value.getClass())) return value;
        Object known = seen.get(value);
        if (known != null) return known;
        if (!Hibernate.isInitialized(value)) {
            notLoaded(owner, field);
            if (value instanceof Set<?>) return new LinkedHashSet<>();
            if (value instanceof Map<?, ?>) return new LinkedHashMap<>();
            if (value instanceof Collection<?>) return new ArrayList<>();
            return null;
        }
        Object real = value instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getImplementation() : value;
        if (real != value) {
            known = seen.get(real);
            if (known != null) {
                seen.put(value, known);
                return known;
            }
        }
        Object copy = copyObject(real, seen, owner, field);
        seen.put(value, copy);
        seen.put(real, copy);
        return copy;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object copyObject(Object real, IdentityHashMap<Object, Object> seen, String owner, String field) {
        Class<?> type = real.getClass();
        if (real instanceof Collection<?> c) {
            Collection out = real instanceof Set<?> ? new LinkedHashSet<>() : new ArrayList<>(c.size());
            seen.put(real, out);
            for (Object item : c) out.add(copyValue(item, seen, owner, field));
            return out;
        }
        if (real instanceof Map<?, ?> m) {
            Map out = new LinkedHashMap<>();
            seen.put(real, out);
            for (Map.Entry<?, ?> e : m.entrySet()) {
                out.put(copyValue(e.getKey(), seen, owner, field), copyValue(e.getValue(), seen, owner, field));
            }
            return out;
        }
        if (type.isArray()) {
            int n = Array.getLength(real);
            Object out = Array.newInstance(type.getComponentType(), n);
            seen.put(real, out);
            boolean primitive = type.getComponentType().isPrimitive();
            for (int i = 0; i < n; i++) {
                Object item = Array.get(real, i);
                Array.set(out, i, primitive ? item : copyValue(item, seen, owner, field));
            }
            return out;
        }
        if (real instanceof Date d) return d.clone();
        if (real instanceof Calendar c) return c.clone();
        if (type.getName().startsWith("java.") || type.getName().startsWith("javax.")) {
            return shared(real, "a JDK class");
        }
        Constructor<?> constructor;
        Object copy;
        try {
            constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            copy = constructor.newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return shared(real, "no usable no-argument constructor");
        }
        copiedObjects++;
        seen.put(real, copy);
        String typeName = RecordKeys.entityName(type);
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                if (f.getType().getName().startsWith("org.hibernate.")) continue; // enhancement fields
                try {
                    f.setAccessible(true);
                    f.set(copy, copyValue(f.get(real), seen, typeName, f.getName()));
                } catch (ReflectiveOperationException | RuntimeException e) {
                    throw new IllegalStateException("cannot copy " + typeName + "." + f.getName() + ": " + e, e);
                }
            }
        }
        return copy;
    }

    private static boolean isImmutable(Class<?> type) {
        return type.isPrimitive() || type.isEnum() || IMMUTABLE.contains(type) || type.isRecord()
                || (type.getSuperclass() != null && type.getSuperclass().isEnum())
                || type.getName().startsWith("java.time.");
    }

    private static Object shared(Object real, String why) {
        String name = real.getClass().getName();
        if (LOGGED_SHARED.add(name)) {
            log.warn("Isolated copies: {} values are shared, not copied ({}); a Java piece could change them", name, why);
        }
        return real;
    }

    private static void notLoaded(String owner, String field) {
        String key = owner + "." + field;
        if (owner != null && LOGGED_UNLOADED.add(key)) {
            log.warn("Isolated copies: {} was not loaded (a LAZY reference?); Java pieces see it empty, which looks"
                    + " like none (renderables.md RN6.2, P52 A)", key);
        }
    }
}

package sciens.cyrodracs.appconfig.service;

import sciens.cyrodracs.appconfig.value.FormValues;

import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * Shared utility for resolving column values from JPA entities.
 * Supports dot-separated paths (e.g., "author.name"); the labels of renderer
 * columns come from {@link RendererLabels} (by the renderer's tree, phase 1b-8).
 *
 * Used by both ViewDataService (ENTITY_LIST tables) and
 * GridDataService (GRID elements).
 */
@Component
public class ColumnRenderer {

    /**
     * Resolves a value from an entity using a dot-separated path.
     * Each segment calls the corresponding getter.
     *
     * Examples:
     *   "name"                     → entity.getName()
     *   "author"                   → entity.getAuthor()
     *   "author.name"              → entity.getAuthor().getName()
     *   "author.publisher"         → entity.getAuthor().getPublisher()
     */
    public Object resolveValue(Object entity, String dotPath) {
        String[] segments = dotPath.split("\\.");
        Object current = entity;
        for (String segment : segments) {
            if (current == null) return null;
            current = getProperty(current, segment);
        }
        return current;
    }

    /**
     * Resolves a column value for a cell: a JPA entity gives its id (a
     * renderer column is then drawn by {@link RendererLabels#fillRendererColumns},
     * renderables.md RN7.1, phase 1b-8), a decimal its text with its scale.
     * Returns a display-ready Object.
     */
    public Object resolveForCell(Object entity, String dotPath) {
        Object value = resolveValue(entity, dotPath);
        if (value == null) return null;

        if (isJpaEntity(value.getClass())) {
            return getId(value);
        }
        // A decimal as text, with its scale (12.50, dataForms.md DF2)
        if (value instanceof java.math.BigDecimal d) return FormValues.decimal(d);
        return value;
    }

    public Long getId(Object entity) {
        try {
            return (Long) entity.getClass().getMethod("getId").invoke(entity);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public boolean isJpaEntity(Class<?> clazz) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            if (current.isAnnotationPresent(jakarta.persistence.Entity.class)) return true;
            current = current.getSuperclass();
        }
        return false;
    }

    public Class<?> resolveEntityClass(Object entity) {
        Class<?> current = entity.getClass();
        while (current != null && current != Object.class) {
            if (current.isAnnotationPresent(jakarta.persistence.Entity.class)) return current;
            current = current.getSuperclass();
        }
        return entity.getClass();
    }

    private Object getProperty(Object entity, String fieldName) {
        String getterName = "get" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        for (Method method : entity.getClass().getMethods()) {
            if (method.getName().equals(getterName) && method.getParameterCount() == 0) {
                try {
                    return method.invoke(entity);
                } catch (ReflectiveOperationException e) {
                    return null;
                }
            }
        }
        return null;
    }
}

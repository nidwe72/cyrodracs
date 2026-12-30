package sciens.cyrodracs.expression;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Map;

@Component
public class EditorEntityBuilder {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(EditorEntityBuilder.class);

    private final EntityManager entityManager;

    public EditorEntityBuilder(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * Build a transient entity from form state.
     * Scalar fields: set from formState values, type-converted.
     * @ManyToOne fields: formState contains the related entity's ID;
     * the related entity is loaded from DB via entityManager.find().
     * A value that cannot be converted leaves its attribute empty.
     */
    public <T> T buildFromFormState(Class<T> entityClass, Long entityId,
                                     Map<String, String> formState) {
        try {
            T entity = entityClass.getDeclaredConstructor().newInstance();

            if (entityId != null) {
                setProperty(entity, "id", entityId);
            }

            EntityType<?> entityType = entityManager.getMetamodel().entity(entityClass);

            for (var attr : entityType.getSingularAttributes()) {
                String attrName = attr.getName();
                if ("id".equals(attrName)) continue;

                String formValue = formState.get(attrName);
                if (formValue == null || formValue.isEmpty()) continue;

                // A value of the wrong kind (19.5 in a whole-number field, a
                // bad id) leaves the attribute empty: the rest of the form's
                // evaluation, its selects and tables keep working. The check
                // call and Save report it under the field (FC1, validity.md VR4).
                try {
                    if (attr.isAssociation()) {
                        Class<?> relatedClass = attr.getJavaType();
                        Long relatedId = Long.valueOf(formValue.trim());
                        Object related = entityManager.find(relatedClass, relatedId);
                        setProperty(entity, attrName, related);
                    } else {
                        Object converted = convertValue(formValue, attr.getJavaType());
                        setProperty(entity, attrName, converted);
                    }
                } catch (IllegalArgumentException e) {
                    log.debug("Form value for '{}' left empty: {}", attrName, e.getMessage());
                }
            }

            return entity;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to build entity from form state", e);
        }
    }

    /**
     * The record as the form shows it (renderables.md RN10, RN3.4; phase
     * 3-6): a transient copy of the stored record [entityId] whose
     * attributes named in [formState] carry the form's values (an empty
     * value: empty) and whose other attributes, collections included, keep
     * the stored ones. Display pieces and path rules read it: they may read
     * attributes the form does not edit. Without a stored record (a new
     * one): {@link #buildFromFormState}. The copy is never persisted.
     */
    public <T> T buildOverStored(Class<T> entityClass, Long entityId, Map<String, String> formState) {
        T fromForm = buildFromFormState(entityClass, entityId, formState);
        if (entityId == null) return fromForm;
        T stored = entityManager.find(entityClass, entityId);
        if (stored == null) return fromForm;
        EntityType<?> entityType = entityManager.getMetamodel().entity(entityClass);
        for (Attribute<?, ?> attr : entityType.getAttributes()) {
            String name = attr.getName();
            if ("id".equals(name) || formState.containsKey(name)) continue;
            Object value = getProperty(stored, name);
            if (value != null) setProperty(fromForm, name, value);
        }
        return fromForm;
    }

    private static Object getProperty(Object entity, String name) {
        String suffix = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        for (String getter : new String[] {"get" + suffix, "is" + suffix}) {
            try {
                Method m = entity.getClass().getMethod(getter);
                if (m.getParameterCount() == 0) return m.invoke(entity);
            } catch (NoSuchMethodException e) {
                // next form
            } catch (ReflectiveOperationException e) {
                return null;
            }
        }
        return null;
    }

    private void setProperty(Object entity, String name, Object value) {
        try {
            String setter = "set" + Character.toUpperCase(name.charAt(0)) + name.substring(1);
            for (Method m : entity.getClass().getMethods()) {
                if (m.getName().equals(setter) && m.getParameterCount() == 1) {
                    m.invoke(entity, value);
                    return;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to set property " + name, e);
        }
    }

    private Object convertValue(String value, Class<?> targetType) {
        return sciens.cyrodracs.appconfig.value.ValueConverter.convert(value, targetType);
    }
}

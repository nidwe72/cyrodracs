package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sciens.cyrodracs.appconfig.value.FormValues;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormData;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.ParentLink;
import sciens.cyrodracs.appconfig.PendingChild;
import sciens.cyrodracs.expression.ExpressionContext;

import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.lang.reflect.Method;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class DataFormPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(DataFormPersistenceService.class);

    private final AppConfigStore appConfigStore;
    private final EntityManager entityManager;
    private final FilterExecutor filterExecutor;
    private final ColumnRenderer columnRenderer;

    private sciens.cyrodracs.expression.ExpressionResolver expressionResolver;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setExpressionResolver(sciens.cyrodracs.expression.ExpressionResolver expressionResolver) {
        this.expressionResolver = expressionResolver;
    }

    private final GridSurfaceResolver gridSurfaces;

    public DataFormPersistenceService(AppConfigStore appConfigStore, EntityManager entityManager,
                                      FilterExecutor filterExecutor, ColumnRenderer columnRenderer,
                                      GridSurfaceResolver gridSurfaces) {
        this.gridSurfaces = gridSurfaces;
        this.appConfigStore = appConfigStore;
        this.entityManager = entityManager;
        this.filterExecutor = filterExecutor;
        this.columnRenderer = columnRenderer;
    }

    @Transactional
    public DataFormData saveWithChildren(DataFormData data) {
        DataFormData saved = save(data);
        Long parentId = saved.getEntityId();

        if (data.getPendingChildren() != null) {
            for (PendingChild child : data.getPendingChildren()) {
                DataFormData childData = new DataFormData();
                childData.setDataFormCode(child.getDataFormCode());
                childData.setValues(new java.util.LinkedHashMap<>(child.getValues()));
                // The table names the reference: the server sets it (G9)
                ParentLink link = new ParentLink(data.getDataFormCode(), child.getSourceElementCode(), parentId);
                requireParentReference(link);
                childData.setParent(link);
                // Recursive: child may have its own pending children
                childData.setPendingChildren(child.getPendingChildren());
                saveWithChildren(childData);
            }
        }

        return saved;
    }

    @Transactional
    public DataFormData save(DataFormData data) {
        DataForm form = resolveDataForm(data.getDataFormCode());
        Class<?> entityClass = resolveEntityClass(form);

        Object entity;
        if (data.getEntityId() != null) {
            entity = entityManager.find(entityClass, data.getEntityId());
            if (entity == null) {
                throw new IllegalArgumentException("Entity not found: " + entityClass.getSimpleName()
                        + " id=" + data.getEntityId());
            }
        } else {
            try {
                entity = entityClass.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("Cannot instantiate " + entityClass.getName(), e);
            }
        }

        String parentReference = parentReferenceOf(data.getParent());
        applyValues(entity, form, withoutParentReference(form, data.getValues(), parentReference));
        if (parentReference != null) {
            setProperty(entity, parentReference, parentRecord(data.getParent()));
        }
        checkMandatoryFields(entity, form);
        // The filtered selects were checked before, by checkBeforeSave
        checkUniqueConstraints(entity, entityClass, data.getEntityId());
        entity = entityManager.merge(entity);

        Long persistedId = getId(entity);
        data.setEntityId(persistedId);
        return data;
    }

    /**
     * Checks the selected values of filtered selects before a save, in its
     * own read-only transaction (bug-fix plan B4): the filter expressions
     * get a temporary record built from the form values, never the record
     * that is saved, and cannot change data. Pending child rows are
     * checked too, with the (unsaved) parent as their bound value. Called
     * by {@link DataFormSaveService} before {@link #save} /
     * {@link #saveWithChildren}; a second transaction inside the save is
     * not possible with the single SQLite connection.
     */
    @Transactional(readOnly = true)
    public void checkBeforeSave(DataFormData data) {
        try {
            String parentReference = parentReferenceOf(data.getParent());
            checkRecord(data.getDataFormCode(), data.getEntityId(), data.getValues(),
                    data.getPendingChildren(), parentReference,
                    parentReference == null ? null : parentRecord(data.getParent()));
        } finally {
            // Nothing of the temporary records may stay in the context
            entityManager.clear();
        }
    }

    private static Object newInstance(Class<?> entityClass) {
        try {
            return entityClass.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Cannot instantiate " + entityClass.getName(), e);
        }
    }

    private void checkRecord(String formCode, Long entityId, Map<String, Object> values,
                             List<PendingChild> children, String boundField, Object boundParent) {
        DataForm form = resolveDataForm(formCode);
        Class<?> entityClass = resolveEntityClass(form);
        Object entity;
        if (entityId != null) {
            entity = entityManager.find(entityClass, entityId);
            if (entity == null) return; // reported by the save
            // The form values are applied to the loaded record (lazy relations
            // keep working). It is never written: the transaction is read-only
            // (no flush) and the context is cleared afterwards.
        } else {
            entity = newInstance(entityClass);
        }
        if (values != null) {
            // Editability rules see the stored record; a new record (a
            // pending grid row too) has none, so they see it as the form
            // values would make it, like the form's evaluation does.
            Object ruleRecord = entity;
            if (entityId == null) {
                ruleRecord = newInstance(entityClass);
                Map<String, Object> asTyped = new java.util.LinkedHashMap<>(values);
                if (boundField != null) asTyped.put(boundField, boundParent);
                applyValues(ruleRecord, form, asTyped);
            }
            dropValuesOfLockedElements(form, ruleRecord, values);
        }
        Map<String, Object> effective = new java.util.LinkedHashMap<>(
                withoutParentReference(form, values == null ? Map.of() : values, boundField));
        if (boundField != null) effective.put(boundField, boundParent);
        applyValues(entity, form, effective);
        checkFilteredEntitySelectValues(entity, form, effective);
        if (children != null) {
            for (PendingChild child : children) {
                String ref = requireParentReference(new ParentLink(formCode, child.getSourceElementCode(), null));
                checkRecord(child.getDataFormCode(), null, child.getValues(), child.getPendingChildren(),
                        ref, entity);
            }
        }
    }

    @Transactional(readOnly = true)
    public DataFormData load(String dataFormCode, Long entityId) {
        DataForm form = resolveDataForm(dataFormCode);
        Class<?> entityClass = resolveEntityClass(form);

        Object entity = entityManager.find(entityClass, entityId);
        if (entity == null) {
            throw new IllegalArgumentException("Entity not found: " + entityClass.getSimpleName()
                    + " id=" + entityId);
        }

        DataFormData data = new DataFormData();
        data.setDataFormCode(dataFormCode);
        data.setEntityId(entityId);

        for (var entry : form.getElements().entrySet()) {
            // Skip GRID elements — they don't bind to entity fields
            if (entry.getValue().getType() == DataFormElementType.GRID) continue;
            // A dotted path (producer.company.foundedYear) is read through the
            // relation; an empty step gives null.
            String fieldCode = entry.getKey();
            Object value = FormValues.toClient(
                    columnRenderer.resolveValue(entity, entry.getValue().bindingPath()));
            data.getValues().put(fieldCode, value);
        }
        return data;
    }

    private DataForm resolveDataForm(String dataFormCode) {
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) {
            throw new IllegalStateException("AppConfig not loaded");
        }
        DataForm form = config.getDataForms().get(dataFormCode);
        if (form == null) {
            throw new IllegalArgumentException("DataForm not found: " + dataFormCode);
        }
        return form;
    }

    private Class<?> resolveEntityClass(DataForm form) {
        if (form.getEntity() == null) {
            throw new IllegalStateException("DataForm '" + form.getCode() + "' has no entity type configured");
        }
        try {
            return Class.forName(form.getEntity().getFqcn());
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("Entity class not found: " + form.getEntity().getFqcn(), e);
        }
    }

    private void applyValues(Object entity, DataForm form, Map<String, Object> values) {
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            DataFormElement element = form.getElements().get(entry.getKey());
            // Not writable (GRID, dotted binding): dropped. The frontend never
            // sends such fields; an old or foreign client might.
            if (element != null && !element.canWrite()) {
                log.debug("Form '{}': value for read-only element '{}' ignored",
                        form.getCode(), entry.getKey());
                continue;
            }
            if (element == null && entry.getKey().contains(".")) {
                log.debug("Form '{}': value for dotted key '{}' ignored", form.getCode(), entry.getKey());
                continue;
            }
            String bindingPath = resolveBindingPath(form, entry.getKey());
            Object value = FormValues.isBlank(entry.getValue()) ? null : entry.getValue();
            setProperty(entity, bindingPath, value);
        }
    }

    /**
     * Validates that all mandatory DataFormElements have non-null values on the entity.
     */
    private void checkMandatoryFields(Object entity, DataForm form) {
        for (var entry : form.getElements().entrySet()) {
            DataFormElement element = entry.getValue();
            if (!element.isMandatory()) continue;
            if (!element.canWrite()) continue;

            String bindingPath = resolveBindingPath(form, entry.getKey());
            Object value = getProperty(entity, bindingPath);
            if (FormValues.isBlank(value)) {
                throw new IllegalArgumentException(
                        "Field '" + entry.getKey() + "' is mandatory and must not be empty");
            }
        }
    }

    /**
     * Elements with an editability rule (F1): the rule decides for this
     * record (an existing one as stored, before the form values are
     * applied; a new one as the form values make it). A value sent
     * for an element that is not editable is dropped from {@code values},
     * so the save that follows does not write it (debug log only).
     */
    private void dropValuesOfLockedElements(DataForm form, Object storedRecord, Map<String, Object> values) {
        for (DataFormElement element : form.getElements().values()) {
            if (element.getEditabilityRule() == null || !values.containsKey(element.getCode())) continue;
            String ref = element.getEditabilityRule().getExpressionRef();
            boolean editable = false;
            if (ref != null && expressionResolver != null) {
                ExpressionContext context = new ExpressionContext();
                context.put("editor", storedRecord);
                context.put("formState", formState(values));
                editable = Boolean.TRUE.equals(expressionResolver.resolveBoolean(ref, context));
            }
            if (!editable) {
                log.debug("Form '{}': value for element '{}' dropped, not editable for this record",
                        form.getCode(), element.getCode());
                values.remove(element.getCode());
            }
        }
    }

    /**
     * For each ENTITY_SELECT element whose entity provider filters by an
     * expression, checks that the selected record is among the provider's
     * rows for this record: one query with the selected id added to the
     * filter. Skips an empty value (mandatory is checked separately) and a
     * value that is the unsaved parent of a pending row.
     */
    private void checkFilteredEntitySelectValues(Object entity, DataForm form, Map<String, Object> values) {
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) return;

        for (var entry : form.getElements().entrySet()) {
            DataFormElement element = entry.getValue();
            if (element.getType() != DataFormElementType.ENTITY_SELECT) continue;
            if (!element.canWrite()) continue;
            if (element.getEntityProviderRef() == null) continue;

            EntityProvider provider = config.getEntityProviders().get(element.getEntityProviderRef());
            if (provider == null || !ConfigIntegrityChecker.usesExpression(provider)) continue;

            String bindingPath = resolveBindingPath(form, entry.getKey());
            Object selectedId = getProperty(entity, bindingPath);
            if (selectedId == null) continue;

            ExpressionContext context = new ExpressionContext();
            context.put("editor", entity);
            context.put("formState", formState(values));

            Class<?> providerEntityClass;
            try {
                providerEntityClass = Class.forName(provider.getEntityType().getFqcn());
            } catch (ClassNotFoundException e) {
                continue;
            }

            FilterNode isSelected = new FilterNode();
            isSelected.setType(FilterNodeType.COMPARISON);
            isSelected.setField("id");
            isSelected.setOperator(FilterOperator.EQUALS);
            isSelected.setValue(selectedId.toString());

            long found = filterExecutor.executePagedQuery(provider, providerEntityClass, 0, 1,
                    context, isSelected, null).totalCount();
            if (found == 0) {
                throw new IllegalArgumentException(
                        "Selected value for '" + entry.getKey()
                        + "' is not valid for the current context");
            }
        }
    }

    /** The form values as text, as expressions read them ({@code getFormValue}). */
    private static Map<String, String> formState(Map<String, Object> values) {
        Map<String, String> state = new java.util.LinkedHashMap<>();
        values.forEach((k, v) -> {
            if (v == null) return;
            Object plain = FormValues.toClient(v);
            if (plain != null) state.put(k, plain.toString());
        });
        return state;
    }

    /**
     * Application-level unique constraint enforcement. Checks @UniqueConstraint annotations
     * on the entity class and queries the DB via JPQL to verify no duplicate exists.
     * Needed because SQLite with ddl-auto=update cannot add constraints to existing tables.
     */
    private void checkUniqueConstraints(Object entity, Class<?> entityClass, Long existingId) {
        Table tableAnn = entityClass.getAnnotation(Table.class);
        if (tableAnn == null) return;
        for (UniqueConstraint uc : tableAnn.uniqueConstraints()) {
            String[] columnNames = uc.columnNames();
            if (columnNames.length == 0) continue;

            List<String> fieldNames = new ArrayList<>();
            List<Object> paramValues = new ArrayList<>();
            boolean allResolved = true;

            for (String colName : columnNames) {
                String fieldName = mapColumnToField(entityClass, colName);
                if (fieldName == null) { allResolved = false; break; }

                Object value = getProperty(entity, fieldName);
                if (value == null) { allResolved = false; break; }

                // For @ManyToOne relationships, the getter returns the entity or its ID.
                // Extract the ID for comparison.
                boolean isRelationship = false;
                try {
                    java.lang.reflect.Field f = entityClass.getDeclaredField(fieldName);
                    isRelationship = f.isAnnotationPresent(jakarta.persistence.ManyToOne.class);
                } catch (NoSuchFieldException ignored) {}

                if (isRelationship) {
                    // value might be a JPA entity or a raw Long (depending on timing)
                    Object refId = (value instanceof Long) ? value : getId(value);
                    fieldNames.add(fieldName + ".id");
                    paramValues.add(refId);
                } else {
                    fieldNames.add(fieldName);
                    paramValues.add(value);
                }
            }

            if (!allResolved) continue;

            // Build JPQL: SELECT COUNT(e) FROM Entity e WHERE e.field1 = :p0 AND e.field2 = :p1 ...
            StringBuilder jpql = new StringBuilder("SELECT COUNT(e) FROM ")
                    .append(entityClass.getSimpleName()).append(" e WHERE ");
            for (int i = 0; i < fieldNames.size(); i++) {
                if (i > 0) jpql.append(" AND ");
                jpql.append("e.").append(fieldNames.get(i)).append(" = :p").append(i);
            }
            if (existingId != null) {
                jpql.append(" AND e.id <> :existingId");
            }

            var query = entityManager.createQuery(jpql.toString(), Long.class);
            for (int i = 0; i < paramValues.size(); i++) {
                query.setParameter("p" + i, paramValues.get(i));
            }
            if (existingId != null) {
                query.setParameter("existingId", existingId);
            }

            Long count = query.getSingleResult();
            if (count > 0) {
                // Build user-friendly field names (strip .id suffix)
                List<String> labels = fieldNames.stream()
                        .map(f -> f.endsWith(".id") ? f.substring(0, f.length() - 3) : f)
                        .toList();
                throw new IllegalArgumentException(
                        "Duplicate: an entry with the same " +
                        String.join(" and ", labels) + " already exists");
            }
        }
    }

    private String mapColumnToField(Class<?> entityClass, String columnName) {
        for (java.lang.reflect.Field field : entityClass.getDeclaredFields()) {
            jakarta.persistence.JoinColumn jc = field.getAnnotation(jakarta.persistence.JoinColumn.class);
            if (jc != null && columnName.equals(jc.name())) return field.getName();
            jakarta.persistence.Column col = field.getAnnotation(jakarta.persistence.Column.class);
            if (col != null && columnName.equals(col.name())) return field.getName();
        }
        return null;
    }

    /**
     * The {@code parentReference} of the table a form was opened from, or
     * null (no table, or a table without one). An unknown form or element
     * is an error: the client named it.
     */
    private String parentReferenceOf(ParentLink link) {
        if (link == null || link.getDataFormCode() == null || link.getElementCode() == null) return null;
        String ref = gridSurfaces.resolve(link.getDataFormCode(), link.getElementCode())
                .element().getParentReference();
        return ref == null || ref.isBlank() ? null : ref;
    }

    /**
     * The parent reference of the table a pending row was added in. Without
     * one the row could not be linked to its parent and would be saved
     * where no table shows it: refused (checked before anything is saved).
     */
    private String requireParentReference(ParentLink link) {
        if (link.getElementCode() == null) {
            throw new IllegalArgumentException("A pending row of form '" + link.getDataFormCode()
                    + "' does not name the table it was added in");
        }
        String ref = parentReferenceOf(link);
        if (ref == null) {
            throw new IllegalArgumentException("Table '" + link.getElementCode() + "' of form '"
                    + link.getDataFormCode() + "' has no parent reference: its new rows cannot be linked");
        }
        return ref;
    }

    /** The edited record a table's new row belongs to; it must exist. */
    private Object parentRecord(ParentLink link) {
        if (link.getEntityId() == null) {
            throw new IllegalArgumentException("A row of table '" + link.getElementCode()
                    + "' needs a saved record of form '" + link.getDataFormCode() + "'");
        }
        DataForm parentForm = resolveDataForm(link.getDataFormCode());
        return resolveRelatedEntity(resolveEntityClass(parentForm), link.getEntityId());
    }

    /**
     * The values without the one for the parent reference: the server sets
     * it, a value from the browser is ignored (G9). Matches the element
     * whose binding is the reference, and a key named like it.
     */
    private Map<String, Object> withoutParentReference(DataForm form, Map<String, Object> values,
                                                       String parentReference) {
        if (parentReference == null || values == null) return values;
        Map<String, Object> kept = new java.util.LinkedHashMap<>();
        values.forEach((key, value) -> {
            if (parentReference.equals(key) || parentReference.equals(resolveBindingPath(form, key))) {
                log.debug("Form '{}': value for parent reference '{}' ignored", form.getCode(), key);
            } else {
                kept.put(key, value);
            }
        });
        return kept;
    }

    private String resolveBindingPath(DataForm form, String elementCode) {
        DataFormElement element = form.getElements().get(elementCode);
        if (element != null
                && element.getDataBinding() != null
                && !element.getDataBinding().isEmpty()) {
            return element.getDataBinding();
        }
        return elementCode;
    }

    private void setProperty(Object entity, String fieldName, Object value) {
        int dot = fieldName.lastIndexOf('.');
        if (dot > 0) {
            // An editable dotted binding writes through to the related record
            // (F1); with an empty step there is nothing to write to.
            Object owner = columnRenderer.resolveValue(entity, fieldName.substring(0, dot));
            if (owner == null) {
                log.debug("No related record for '{}': value not written", fieldName);
                return;
            }
            setProperty(owner, fieldName.substring(dot + 1), value);
            return;
        }
        String setterName = "set" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        for (Method method : entity.getClass().getMethods()) {
            if (method.getName().equals(setterName) && method.getParameterCount() == 1) {
                try {
                    Class<?> paramType = method.getParameterTypes()[0];
                    Object converted;
                    if (isJpaEntity(paramType)) {
                        // Relationship: value is the referenced entity's ID
                        converted = resolveRelatedEntity(paramType, value);
                    } else {
                        converted = convertValue(value, paramType);
                    }
                    method.invoke(entity, converted);
                    return;
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException("Failed to set " + fieldName + " on " + entity.getClass().getSimpleName(), e);
                }
            }
        }
        throw new IllegalArgumentException("No setter found for field '" + fieldName
                + "' on " + entity.getClass().getSimpleName());
    }

    private Object getProperty(Object entity, String fieldName) {
        if (fieldName.contains(".")) {
            return FormValues.toClient(columnRenderer.resolveValue(entity, fieldName));
        }
        String getterName = "get" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        for (Method method : entity.getClass().getMethods()) {
            if (method.getName().equals(getterName) && method.getParameterCount() == 0) {
                try {
                    Object result = method.invoke(entity);
                    // If the result is a JPA entity (relationship), extract its ID
                    if (result != null && isJpaEntity(result.getClass())) {
                        return getId(result);
                    }
                    return result;
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException("Failed to get " + fieldName + " from " + entity.getClass().getSimpleName(), e);
                }
            }
        }
        throw new IllegalArgumentException("No getter found for field '" + fieldName
                + "' on " + entity.getClass().getSimpleName());
    }

    private boolean isJpaEntity(Class<?> clazz) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            if (current.isAnnotationPresent(jakarta.persistence.Entity.class)) {
                return true;
            }
            current = current.getSuperclass();
        }
        return false;
    }

    private Object resolveRelatedEntity(Class<?> entityClass, Object idValue) {
        if (idValue == null) return null;
        // A record itself (the unsaved parent of a pending row, in the check)
        if (entityClass.isInstance(idValue)) return idValue;
        Long id = Long.valueOf(idValue.toString());
        Object related = entityManager.find(entityClass, id);
        if (related == null) {
            throw new IllegalArgumentException("Related entity not found: "
                    + entityClass.getSimpleName() + " id=" + id);
        }
        return related;
    }

    private Long getId(Object entity) {
        try {
            Method getter = entity.getClass().getMethod("getId");
            return (Long) getter.invoke(entity);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Cannot read id from " + entity.getClass().getSimpleName(), e);
        }
    }

    private Object convertValue(Object value, Class<?> targetType) {
        return sciens.cyrodracs.appconfig.value.ValueConverter.convert(value, targetType);
    }
}

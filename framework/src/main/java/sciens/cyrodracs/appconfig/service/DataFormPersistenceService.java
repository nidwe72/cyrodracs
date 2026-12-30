package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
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
import sciens.cyrodracs.appconfig.ValidityResult;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.value.InvalidValueException;
import sciens.cyrodracs.expression.ValidityOutcome;
import sciens.cyrodracs.expression.ExpressionContext;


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
    private final GridRowCounter gridRowCounter;

    /** Refuses deleting a removed FormRef child that other rows still point at (phase 3-10); optional. */
    private ReferenceGuard referenceGuard;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setReferenceGuard(ReferenceGuard referenceGuard) {
        this.referenceGuard = referenceGuard;
    }

    private final EntityTypeRegistry entityTypes;
    private final UniqueRules uniqueRules;

    public DataFormPersistenceService(AppConfigStore appConfigStore, EntityManager entityManager,
                                      FilterExecutor filterExecutor, ColumnRenderer columnRenderer,
                                      GridSurfaceResolver gridSurfaces, GridRowCounter gridRowCounter,
                                      EntityTypeRegistry entityTypes, UniqueRules uniqueRules) {
        this.entityTypes = entityTypes;
        this.uniqueRules = uniqueRules;
        this.gridSurfaces = gridSurfaces;
        this.gridRowCounter = gridRowCounter;
        this.appConfigStore = appConfigStore;
        this.entityManager = entityManager;
        this.filterExecutor = filterExecutor;
        this.columnRenderer = columnRenderer;
    }

    @Transactional
    public DataFormData saveWithChildren(DataFormData data) {
        return saveWithChildren(data, CheckedRecord.NONE);
    }

    /**
     * Saves a record and its pending rows; {@code check} is what
     * {@link #checkBeforeSave} found for each of them (hidden elements).
     */
    @Transactional
    public DataFormData saveWithChildren(DataFormData data, CheckedRecord check) {
        DataFormData saved = save(data, check);
        Long parentId = saved.getEntityId();

        if (data.getPendingChildren() != null) {
            int i = 0;
            for (PendingChild child : data.getPendingChildren()) {
                CheckedRecord checked = check.child(i++);
                if (checked.dropped()) {
                    // Its table is hidden for this record (gridElement.md G9.8.2)
                    log.debug("Form '{}': pending row of hidden table '{}' dropped",
                            data.getDataFormCode(), child.getSourceElementCode());
                    continue;
                }
                DataFormData childData = new DataFormData();
                childData.setDataFormCode(child.getDataFormCode());
                childData.setValues(new java.util.LinkedHashMap<>(child.getValues()));
                // The table names the reference: the server sets it (G9)
                ParentLink link = new ParentLink(data.getDataFormCode(), child.getSourceElementCode(), parentId);
                String ref = requireParentReference(link);
                if (child.getEntityId() != null) {
                    // a stored child of a FormRef (phase 3-10): changed or removed with this save
                    Object stored = requireStoredChild(link, ref, child);
                    if (child.removes()) {
                        if (referenceGuard != null) referenceGuard.checkNotReferenced(stored);
                        entityManager.remove(stored);
                        continue;
                    }
                    childData.setEntityId(child.getEntityId());
                }
                childData.setParent(link);
                // Recursive: child may have its own pending children
                childData.setPendingChildren(child.getPendingChildren());
                saveWithChildren(childData, checked);
            }
        }

        return saved;
    }

    @Transactional
    public DataFormData save(DataFormData data) {
        return save(data, CheckedRecord.NONE);
    }

    /**
     * Writes one record. {@code check} names the elements the check before
     * the save found hidden: their value was set empty there and they are
     * not mandatory (FC1, `validity.md` VR5; expressions cannot run here,
     * in the write transaction).
     */
    @Transactional
    public DataFormData save(DataFormData data, CheckedRecord check) {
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
        checkMandatoryFields(entity, form, check.hiddenElements());
        // The filtered selects and the validity rules were checked before, by checkBeforeSave
        checkUniqueConstraints(entity, entityClass, data.getEntityId());
        entity = entityManager.merge(entity);

        Long persistedId = getId(entity);
        data.setEntityId(persistedId);
        return data;
    }

    /**
     * What the check before a save found out for one record that the write
     * step needs: the elements hidden by their visibility rule (saved
     * empty, not mandatory), and the same for each pending row, in the
     * order of {@code pendingChildren}; {@code dropped}: a pending row of a
     * table that is hidden for its parent, not saved (`gridElement.md`
     * G9.8.2). Not part of the GraphQL types.
     */
    public record CheckedRecord(java.util.Set<String> hiddenElements, List<CheckedRecord> children,
                                boolean dropped) {
        public static final CheckedRecord NONE = new CheckedRecord(java.util.Set.of(), List.of(), false);
        static final CheckedRecord DROPPED = new CheckedRecord(java.util.Set.of(), List.of(), true);

        CheckedRecord child(int index) {
            return index < children.size() ? children.get(index) : NONE;
        }
    }

    /**
     * The check before a save, in its own read-only transaction (bug-fix
     * plan B4; FC1): the stored record with the form values applied, as it
     * would be saved, never written. It drops the values of locked
     * elements, works out which elements are hidden and empties them, then
     * reports wrong kinds of values, visibility rules that cannot decide,
     * broken validity rules and selected values a filtered select does
     * not offer. Pending rows are checked too, with the (unsaved) parent as
     * their bound value. Throws at the first problem. Called by
     * {@link DataFormSaveService} before {@link #save} /
     * {@link #saveWithChildren}; a second transaction inside the save is
     * not possible with the single SQLite connection.
     *
     * @return the hidden elements, for the save that follows
     */
    @Transactional(readOnly = true)
    public CheckedRecord checkBeforeSave(DataFormData data) {
        return checkData(data, new ThrowingProblems(""));
    }

    /**
     * The check call (query {@code checkDataForm}, FC1, `validity.md` VR3):
     * the same check as before a save, without saving, collecting every
     * message instead of stopping at the first. One code path, so a rule
     * cannot pass here and fail on Save.
     */
    @Transactional(readOnly = true)
    public List<ValidityResult> check(DataFormData data) {
        List<ValidityResult> results = new ArrayList<>();
        checkData(data, new CollectingProblems(results, null, ""));
        return results;
    }

    private CheckedRecord checkData(DataFormData data, Problems problems) {
        try {
            String parentReference = parentReferenceOf(data.getParent());
            return checkRecord(data.getDataFormCode(), data.getEntityId(), data.getValues(),
                    data.getPendingChildren(), parentReference,
                    parentReference == null ? null : parentRecord(data.getParent()), problems);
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

    /** Message of a rule that failed or gave no answer (FC1, R3-8, R6-2). */
    static final String NOT_CHECKED = "Could not be checked";
    /** Message of a validity rule whose expression has no message of its own. */
    static final String INVALID = "Invalid value";

    private CheckedRecord checkRecord(String formCode, Long entityId, Map<String, Object> values,
                                      List<PendingChild> children, String boundField, Object boundParent,
                                      Problems problems) {
        DataForm form = resolveDataForm(formCode);
        Class<?> entityClass = resolveEntityClass(form);
        Object entity;
        if (entityId != null) {
            entity = entityManager.find(entityClass, entityId);
            if (entity == null) return CheckedRecord.NONE; // reported by the save
            // The form values are applied to the loaded record (lazy relations
            // keep working). It is never written: the transaction is read-only
            // (no flush) and the context is cleared afterwards.
        } else {
            entity = newInstance(entityClass);
        }
        if (values == null) values = new java.util.LinkedHashMap<>();

        // Editability rules see the stored record; a new record (a pending
        // grid row too) has none, so they see it as the form values would
        // make it, like the form's evaluation does.
        Object ruleRecord = entity;
        if (entityId == null) {
            ruleRecord = newInstance(entityClass);
            Map<String, Object> asTyped = new java.util.LinkedHashMap<>(values);
            if (boundField != null) asTyped.put(boundField, boundParent);
            applyValues(ruleRecord, form, asTyped, null);
        }
        java.util.Set<String> locked = dropValuesOfLockedElements(form, ruleRecord, values);

        Map<String, Object> effective = new java.util.LinkedHashMap<>(
                withoutParentReference(form, values, boundField));
        if (boundField != null) effective.put(boundField, boundParent);
        // A value of the wrong kind is not set; it is reported below (VR4)
        Map<String, String> wrongValues = new java.util.LinkedHashMap<>();
        // the shared values as before the form values (phase D2a): a value only a non-writer sent is taken back
        List<List<DataFormElement>> twinGroups = Twins.of(form, appConfigStore.getAppConfig());
        Map<String, Object> sharedBefore = new java.util.LinkedHashMap<>();
        for (List<DataFormElement> g : twinGroups) {
            DataFormElement first = g.get(0);
            if (first.getType() != DataFormElementType.GRID) {
                sharedBefore.put(first.getCode(), getProperty(entity, resolveBindingPath(form, first.getCode())));
            }
        }
        applyValues(entity, form, effective, wrongValues);

        // Visibility on the record as it would be saved (VR5, K12 A): a
        // hidden element does not apply, its value is set empty. A rule
        // that cannot decide keeps the value and blocks the save (R6-2).
        java.util.Set<String> hidden = new java.util.LinkedHashSet<>();
        java.util.Set<String> undecided = new java.util.LinkedHashSet<>();
        ExpressionContext visibilityContext = context(entity, values);
        for (DataFormElement element : form.getElements().values()) {
            if (!writable(element, locked) || !hasRules(element)) continue;
            Boolean visible = visible(form, element, entity, visibilityContext);
            if (visible == null) undecided.add(element.getCode());
            else if (!visible) hidden.add(element.getCode());
        }
        // One field, one writer (formDesigner.md DS4.20; FD61 B, FD65 A; phase
        // D2a): of two pieces on one value the first shown one writes; the
        // others' values are ignored (not applied, not checked, their pending
        // children dropped), and the value is emptied only when every one of
        // them is hidden
        java.util.Set<String> ignored = new java.util.LinkedHashSet<>();
        Map<String, String> writers = new java.util.LinkedHashMap<>();
        for (List<DataFormElement> twins : twinGroups) {
            DataFormElement writer = null;
            for (DataFormElement t : twins) {
                if (locked.contains(t.getCode())) continue;
                if (!Boolean.FALSE.equals(hasRules(t) ? visible(form, t, entity, visibilityContext) : Boolean.TRUE)) {
                    writer = t;
                    break;
                }
            }
            if (writer == null) continue; // all hidden (or locked): each as before
            writers.put(writer.getCode(), null);
            for (DataFormElement t : twins) {
                if (t == writer) continue;
                ignored.add(t.getCode());
                hidden.remove(t.getCode());
                undecided.remove(t.getCode());
                wrongValues.remove(t.getCode());
                if (values.containsKey(t.getCode())) {
                    log.debug("Form '{}': '{}' is not the writer of its value for this record ('{}' is), its value"
                            + " is ignored", form.getCode(), t.getCode(), writer.getCode());
                    values.remove(t.getCode());
                }
            }
        }
        for (String code : hidden) {
            log.debug("Form '{}': element '{}' is hidden for this record, saved empty", form.getCode(), code);
            values.put(code, null);
            setProperty(entity, resolveBindingPath(form, code), null);
            wrongValues.remove(code);
        }
        // the writer's value again (a further piece's value was put on the
        // record before the decision), else the value as it was
        for (List<DataFormElement> g : twinGroups) {
            DataFormElement first = g.get(0);
            String writer = g.stream().map(DataFormElement::getCode).filter(writers::containsKey).findFirst().orElse(null);
            if (writer == null || first.getType() == DataFormElementType.GRID) continue;
            if (values.containsKey(writer)) {
                Map<String, Object> one = new java.util.LinkedHashMap<>();
                one.put(writer, values.get(writer));
                applyValues(entity, form, one, wrongValues);
            } else {
                setProperty(entity, resolveBindingPath(form, first.getCode()), sharedBefore.get(first.getCode()));
            }
        }

        // Every rule of an element that applies, on the final record (VR3)
        ExpressionContext validityContext = context(entity, values);
        for (DataFormElement element : form.getElements().values()) {
            String code = element.getCode();
            if (wrongValues.containsKey(code)) {
                problems.report(code, wrongValues.get(code));
            } else if (undecided.contains(code)) {
                problems.report(code, NOT_CHECKED);
            } else if (writable(element, locked) && appliesTo(element, hidden) && !ignored.contains(code)
                    && element.getValidityRule() != null && element.getValidityRule().getExpressionRef() != null) {
                ValidityOutcome outcome = runRule(form, element, "validity",
                        () -> expressionResolver.resolveValidity(element.getValidityRule().getExpressionRef(),
                                validityContext));
                if (outcome == null || outcome.valid() == null) {
                    problems.report(code, NOT_CHECKED);
                } else if (!outcome.valid()) {
                    String message = outcome.message();
                    problems.report(code, message == null || message.isBlank() ? INVALID : message);
                }
            }
        }
        checkFilteredEntitySelectValues(entity, form, effective, problems);

        // A table hidden for this record drops its pending rows: they are
        // neither checked nor saved (gridElement.md G9.8.2, LB4). Its rule
        // sees the stored row count, as on the screen. Kept apart from
        // `hidden`: a table has no value to set empty.
        java.util.Set<String> hiddenGrids = hiddenGridsWithPendingRows(form, entityId, entity, values, children);

        List<CheckedRecord> checkedChildren = new ArrayList<>();
        Map<String, Integer> perFormRef = new java.util.HashMap<>();
        if (children != null) {
            int row = 0;
            for (PendingChild child : children) {
                row++;
                String ref = requireParentReference(new ParentLink(formCode, child.getSourceElementCode(), null));
                if (hiddenGrids.contains(child.getSourceElementCode()) || ignored.contains(child.getSourceElementCode())) {
                    // (or a table / inline form that is not the writer of its link, phase D2a)
                    // a hidden table drops its new rows; a hidden FormRef keeps its children untouched (3-10)
                    checkedChildren.add(CheckedRecord.DROPPED);
                    continue;
                }
                DataFormElement source = form.getElements().get(child.getSourceElementCode());
                boolean embedded = source != null && source.embedsForm();
                if (embedded) perFormRef.merge(child.getSourceElementCode(), 1, Integer::sum);
                if (child.getEntityId() != null && !embedded) {
                    throw new IllegalArgumentException("Table '" + child.getSourceElementCode() + "' of form '" + formCode
                            + "' takes new rows only; stored rows are changed in their own form");
                }
                if (child.removes()) {
                    checkedChildren.add(CheckedRecord.NONE);
                    continue;
                }
                Problems rowProblems = embedded
                        ? problems.forChild(child.getSourceElementCode(), perFormRef.get(child.getSourceElementCode()))
                        : problems.forRow(child.getSourceElementCode(), row);
                checkedChildren.add(checkRecord(child.getDataFormCode(), child.getEntityId(), child.getValues(),
                        child.getPendingChildren(), ref, entity, rowProblems));
            }
        }
        java.util.Set<String> unchecked = new java.util.LinkedHashSet<>(hiddenGrids);
        unchecked.addAll(ignored);
        checkFormRefLimits(form, entityId, entity, values, children, unchecked, problems);
        // the pieces that are not the writer are not mandatory either (their value is the writer's)
        java.util.Set<String> notApplying = new java.util.LinkedHashSet<>(hidden);
        notApplying.addAll(ignored);
        return new CheckedRecord(java.util.Set.copyOf(notApplying), checkedChildren, false);
    }

    /**
     * {@code min} and {@code max} of the FormRefs (renderables.md RN15.16
     * "3-10 built"; phase 3-10, P135 A): the stored children, minus the ones
     * removed, plus the new ones sent, must lie within the limits, like a
     * mandatory field ("needs at least 1 entry (Phone number)"). A hidden or
     * read-only FormRef is not checked (its children stay untouched).
     */
    private void checkFormRefLimits(DataForm form, Long entityId, Object entity, Map<String, Object> values,
                                    List<PendingChild> children, java.util.Set<String> hiddenGrids, Problems problems) {
        for (DataFormElement element : form.getElements().values()) {
            sciens.cyrodracs.form.FormRef ref = element.embeddedForm();
            if (ref == null || !element.isEditable() || hiddenGrids.contains(element.getCode())) continue;
            int min = ref.minOrZero();
            Integer max = ref.maxOrNull();
            if (min == 0 && max == null) continue;
            if (hasRules(element)) {
                Boolean visible = visible(form, element, entity, gridRowCounter.visibilityContext(
                        context(entity, values), form.getCode(), element, entityId));
                if (Boolean.FALSE.equals(visible)) continue;
            }
            int count = entityId == null ? 0 : storedChildren(form.getCode(), element, entityId);
            if (children != null) {
                for (PendingChild child : children) {
                    if (!element.getCode().equals(child.getSourceElementCode())) continue;
                    if (child.removes()) count--;
                    else if (child.getEntityId() == null) count++;
                }
            }
            String what = childWord(element);
            if (count < min) {
                problems.report(element.getCode(), "needs at least " + min + (min == 1 ? " entry" : " entries") + " (" + what + ")");
            } else if (max != null && count > max) {
                problems.report(element.getCode(), "allows at most " + max + (max == 1 ? " entry" : " entries") + " (" + what + ")");
            }
        }
    }

    /** The embedded form's label, else its code: the word of a FormRef's children. */
    private String childWord(DataFormElement element) {
        DataForm embedded = appConfigStore.getAppConfig() == null ? null
                : appConfigStore.getAppConfig().getDataForms().get(element.getDataFormRef());
        if (embedded != null && embedded.getLabel() != null && !embedded.getLabel().isBlank()) return embedded.getLabel();
        return element.getDataFormRef();
    }

    /** How many stored children record {@code parentId} has in the FormRef {@code element} of form {@code formCode} (by its link). */
    private int storedChildren(String formCode, DataFormElement element, Long parentId) {
        GridSurfaceResolver.GridSurface surface = gridSurfaces.resolve(formCode, element.getCode());
        String entityName = entityManager.getMetamodel().entity(surface.entityClass()).getName();
        Long n = entityManager.createQuery("SELECT COUNT(e) FROM " + entityName + " e WHERE e."
                + element.getParentReference() + ".id = :pid", Long.class)
                .setParameter("pid", parentId).getSingleResult();
        return n.intValue();
    }

    /**
     * The tables with a visibility rule that pending rows name and that the
     * rule hides for this record. A rule that cannot decide keeps the
     * table (its rows are checked and saved).
     */
    private java.util.Set<String> hiddenGridsWithPendingRows(DataForm form, Long entityId, Object entity,
                                                            Map<String, Object> values, List<PendingChild> children) {
        java.util.Set<String> result = new java.util.LinkedHashSet<>();
        if (children == null || children.isEmpty()) return result;
        java.util.Set<String> named = new java.util.LinkedHashSet<>();
        for (PendingChild child : children) named.add(child.getSourceElementCode());
        ExpressionContext ctx = context(entity, values);
        for (String code : named) {
            DataFormElement grid = code == null ? null : form.getElements().get(code);
            if (grid == null || grid.getType() != DataFormElementType.GRID || !hasRules(grid)) continue;
            Boolean visible = visible(form, grid, entity, gridRowCounter.visibilityContext(ctx, form.getCode(), grid, entityId));
            if (Boolean.FALSE.equals(visible)) {
                log.debug("Form '{}': table '{}' is hidden for this record, its pending rows are dropped",
                        form.getCode(), code);
                result.add(code);
            }
        }
        return result;
    }

    /** True when the element or a container around it has a visibility rule (phase 3-6). */
    private static boolean hasRules(DataFormElement element) {
        return element.getVisibilityRule() != null || !element.getContainerRules().isEmpty();
    }

    /**
     * Is the element shown for the record as it would be saved (VR5;
     * renderables.md RN3.4, RN10; phase 3-6; since phase D2a read by the
     * shared {@link VisibilityEvaluator})? Its own rule, in the expression
     * or the path form, and the rules of the containers around it (a hidden
     * container hides everything inside it): false when one says hidden, null
     * when one cannot decide (the save is blocked), else true. A rule with no
     * way or both ways is not evaluated (the checker reports it).
     */
    private Boolean visible(DataForm form, DataFormElement element, Object entity, ExpressionContext ctx) {
        return visibility().visible(form, element, entity, ctx);
    }

    /** The shared visibility rule (phase D2a): the injected evaluator, else one on this service's resolver. */
    private VisibilityEvaluator visibility() {
        return visibilityEvaluator != null ? visibilityEvaluator : new VisibilityEvaluator(expressionResolver);
    }

    private VisibilityEvaluator visibilityEvaluator;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVisibilityEvaluator(VisibilityEvaluator visibilityEvaluator) {
        this.visibilityEvaluator = visibilityEvaluator;
    }

    /**
     * Does the element apply to this record? A field hidden by its
     * visibility rule does not: its rule is skipped, it is saved empty and
     * it is not mandatory (VE2.4: later, a field with a ValueExpression
     * will apply although hidden; that condition goes here).
     */
    private static boolean appliesTo(DataFormElement element, java.util.Set<String> hidden) {
        return !hidden.contains(element.getCode());
    }

    /** May the form write this element for this record (not GRID, not locked)? */
    private static boolean writable(DataFormElement element, java.util.Set<String> locked) {
        return element.canWrite() && !locked.contains(element.getCode());
    }

    private static ExpressionContext context(Object record, Map<String, Object> values) {
        ExpressionContext context = new ExpressionContext();
        context.put("editor", record);
        context.put("formState", formState(values));
        return context;
    }

    /** Runs a rule's expression; a failure counts as "no answer" (null), logged with its cause. */
    private <T> T runRule(DataForm form, DataFormElement element, String kind,
                          java.util.function.Supplier<T> rule) {
        if (expressionResolver == null) return null;
        try {
            return rule.get();
        } catch (RuntimeException e) {
            log.warn("Form '{}', element '{}': {} rule could not be checked: {}",
                    form.getCode(), element.getCode(), kind, e.getMessage());
            return null;
        }
    }

    /**
     * Where the check reports a problem (FC1, `validity.md` VR3): before a
     * save the first one refuses the save; the check call collects them.
     * {@link #forRow} gives the reporter of a pending row, which names the
     * table and the row.
     */
    private interface Problems {
        void report(String element, String message);
        Problems forRow(String table, int row);
        /** The reporter of a FormRef's child {@code n} (phase 3-10). */
        Problems forChild(String formRef, int n);
    }

    /** Before a save: "Field 'x': …", a row "Table 't' row 2: field 'x': …". */
    private record ThrowingProblems(String prefix) implements Problems {
        @Override
        public void report(String element, String message) {
            throw new IllegalArgumentException(prefix + (prefix.isEmpty() ? "Field '" : "field '")
                    + element + "': " + message);
        }

        @Override
        public Problems forRow(String table, int row) {
            return new ThrowingProblems(prefix + (prefix.isEmpty() ? "Table '" : "table '")
                    + table + "' row " + row + ": ");
        }

        @Override
        public Problems forChild(String formRef, int n) {
            return new ThrowingProblems(prefix + "'" + formRef + "' entry " + n + ": ");
        }
    }

    /** The check call: every message; a row's message belongs to its table element. */
    private record CollectingProblems(List<ValidityResult> out, String table, String prefix) implements Problems {
        @Override
        public void report(String element, String message) {
            if (table == null) out.add(new ValidityResult(element, message));
            else out.add(new ValidityResult(table, prefix + "field '" + element + "': " + message));
        }

        @Override
        public Problems forRow(String rowTable, int row) {
            return table == null
                    ? new CollectingProblems(out, rowTable, "Row " + row + ": ")
                    : new CollectingProblems(out, table, prefix + "table '" + rowTable + "' row " + row + ": ");
        }

        @Override
        public Problems forChild(String formRef, int n) {
            return table == null
                    ? new CollectingProblems(out, formRef, "Entry " + n + ": ")
                    : new CollectingProblems(out, table, prefix + "'" + formRef + "' entry " + n + ": ");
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
        putValues(form, entity, data);
        return data;
    }

    /**
     * The values a new record of the form starts with (FB2, `dataForms.md`
     * DF1.1): the entity's own defaults, read from a fresh instance (no-arg
     * constructor) the same way {@link #load} reads a stored record. A field
     * without a default is null. Nothing is persisted.
     */
    @Transactional(readOnly = true)
    public DataFormData loadDefaults(String dataFormCode) {
        DataForm form = resolveDataForm(dataFormCode);
        Object entity = newInstance(resolveEntityClass(form));
        DataFormData data = new DataFormData();
        data.setDataFormCode(dataFormCode);
        putValues(form, entity, data);
        return data;
    }

    /** The form's values of a record, by element code; GRID elements have none. */
    private void putValues(DataForm form, Object entity, DataFormData data) {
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
        return entityTypes.classOf(form.getEntity());
    }

    private void applyValues(Object entity, DataForm form, Map<String, Object> values) {
        applyValues(entity, form, values, THROW);
    }

    /** Marker for {@link #applyValues}: a value of the wrong kind throws. */
    private static final Map<String, String> THROW = Map.of();

    /**
     * Puts the form values on the record. A value of the wrong kind (19.5
     * in a whole-number field, FC1 `validity.md` VR4) is not set: with
     * {@code wrongValues} {@link #THROW} it throws, with a map it is
     * recorded there (element code → text for the field), with null it is
     * skipped silently.
     */
    private void applyValues(Object entity, DataForm form, Map<String, Object> values,
                             Map<String, String> wrongValues) {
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
            if (wrongValues == THROW) {
                setProperty(entity, bindingPath, value);
                continue;
            }
            try {
                setProperty(entity, bindingPath, value);
            } catch (IllegalArgumentException e) {
                if (wrongValues != null) {
                    wrongValues.put(entry.getKey(), e instanceof InvalidValueException invalid
                            ? invalid.getFieldMessage() : e.getMessage());
                }
            }
        }
    }

    /**
     * Validates that all mandatory DataFormElements have non-null values on
     * the entity, except those the check before the save found hidden.
     */
    private void checkMandatoryFields(Object entity, DataForm form, java.util.Set<String> hidden) {
        for (var entry : form.getElements().entrySet()) {
            DataFormElement element = entry.getValue();
            if (!element.isMandatory()) continue;
            if (!element.canWrite()) continue;
            // A hidden field does not apply: it is saved empty (FC1, VR5)
            if (!appliesTo(element, hidden)) continue;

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
     * so the save that follows does not write it (debug log only). Also
     * decided for elements with a visibility or validity rule, whose rules
     * are skipped when locked (FC1, R3-9).
     *
     * @return the codes of the elements locked for this record
     */
    private java.util.Set<String> dropValuesOfLockedElements(DataForm form, Object storedRecord,
                                                             Map<String, Object> values) {
        java.util.Set<String> locked = new java.util.HashSet<>();
        for (DataFormElement element : form.getElements().values()) {
            if (element.getEditabilityRule() == null) continue;
            if (!values.containsKey(element.getCode()) && element.getValidityRule() == null
                    && element.getVisibilityRule() == null) continue;
            String ref = element.getEditabilityRule().getExpressionRef();
            boolean editable = false;
            if (ref != null && expressionResolver != null) {
                ExpressionContext context = new ExpressionContext();
                context.put("editor", storedRecord);
                context.put("formState", formState(values));
                editable = Boolean.TRUE.equals(expressionResolver.resolveBoolean(ref, context));
            }
            if (!editable) {
                locked.add(element.getCode());
                if (values.containsKey(element.getCode())) {
                    log.debug("Form '{}': value for element '{}' dropped, not editable for this record",
                            form.getCode(), element.getCode());
                    values.remove(element.getCode());
                }
            }
        }
        return locked;
    }

    /**
     * For each ENTITY_SELECT element whose entity provider filters by an
     * expression, checks that the selected record is among the provider's
     * rows for this record: one query with the selected id added to the
     * filter. Skips an empty value (mandatory is checked separately) and a
     * value that is the unsaved parent of a pending row.
     */
    private void checkFilteredEntitySelectValues(Object entity, DataForm form, Map<String, Object> values,
                                                 Problems problems) {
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

            if (!entityTypes.contains(provider.getEntityType())) continue;
            Class<?> providerEntityClass = entityTypes.classOf(provider.getEntityType());

            FilterNode isSelected = new FilterNode();
            isSelected.setType(FilterNodeType.COMPARISON);
            isSelected.setField("id");
            isSelected.setOperator(FilterOperator.EQUALS);
            isSelected.setValue(selectedId.toString());

            long found = filterExecutor.executePagedQuery(provider, providerEntityClass, 0, 1,
                    context, isSelected, null).totalCount();
            if (found == 0) {
                problems.report(entry.getKey(), "Selected value is not valid for the current context");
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
     * Application-level unique check before a save (`gridElement.md`
     * G9.8.1, G9.8.6; FB4): every unique rule of the entity
     * ({@link UniqueRules}: unique constraints, unique indexes, unique
     * columns, mapped through the metamodel) is counted against the stored
     * records; a match answers "Duplicate: …" instead of the database's
     * raw constraint error. A rule with an empty value is skipped (SQLite:
     * NULLs are distinct). Pending rows of one save are written one after
     * the other before the next is checked (IDENTITY inserts at once), so
     * the count of a later row sees the earlier ones.
     */
    private void checkUniqueConstraints(Object entity, Class<?> entityClass, Long existingId) {
        for (UniqueRules.Rule rule : uniqueRules.of(entityClass).rules()) {
            List<String> fieldNames = new ArrayList<>();
            List<Object> paramValues = new ArrayList<>();
            boolean allResolved = true;

            for (int a = 0; a < rule.attributes().size(); a++) {
                String fieldName = rule.attributes().get(a);
                Object value = getProperty(entity, fieldName);
                if (value == null) { allResolved = false; break; }
                if (rule.references().get(a)) {
                    // getProperty gives the referenced record's id (or a raw id)
                    Object refId = (value instanceof Long) ? value : getId(value);
                    if (refId == null) { allResolved = false; break; }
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
                    .append(entityManager.getMetamodel().entity(entityClass).getName()).append(" e WHERE ");
            for (int i = 0; i < fieldNames.size(); i++) {
                if (i > 0) jpql.append(" AND ");
                jpql.append("e.").append(fieldNames.get(i)).append(" = :p").append(i);
            }
            if (existingId != null) {
                jpql.append(" AND e.id <> :existingId");
            }

            var query = entityManager.createQuery(jpql.toString(), Long.class);
            // An edited record is managed and already changed: an AUTO flush
            // would write it before the count and the database would refuse
            // it before this check could answer. The count needs only the
            // other records, which the DB holds as they are (gridElement.md
            // G9.8.1, LB1). Keep any query before this check flush-free too.
            query.setFlushMode(FlushModeType.COMMIT);
            for (int i = 0; i < paramValues.size(); i++) {
                query.setParameter("p" + i, paramValues.get(i));
            }
            if (existingId != null) {
                query.setParameter("existingId", existingId);
            }

            Long count = query.getSingleResult();
            if (count > 0) {
                throw new IllegalArgumentException(
                        "Duplicate: an entry with the same " +
                        String.join(" and ", rule.attributes()) + " already exists");
            }
        }
    }

    /**
     * The {@code parentReference} of the table a form was opened from, or
     * null (no table, or a table without one). An unknown form or element
     * is an error: the client named it.
     */
    private String parentReferenceOf(ParentLink link) {
        if (link == null || link.getDataFormCode() == null || link.getElementCode() == null) return null;
        DataFormElement table = gridSurfaces.resolve(link.getDataFormCode(), link.getElementCode()).element();
        // A read-only table only shows its rows: none is added or edited
        // through it, pending or not (gridElement.md G9.8.4)
        if (table.readOnlyGrid()) {
            throw new IllegalArgumentException("Table '" + link.getElementCode() + "' of form '"
                    + link.getDataFormCode() + "' is read-only");
        }
        String ref = table.getParentReference();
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

    /**
     * A stored child named by a pending entry (phase 3-10): only a FormRef
     * sends them, and only children of the edited record (its link points to
     * {@code link}'s record). Returns the child; refuses anything else.
     */
    private Object requireStoredChild(ParentLink link, String ref, PendingChild child) {
        DataFormElement element = gridSurfaces.resolve(link.getDataFormCode(), link.getElementCode()).element();
        if (!element.embedsForm()) {
            throw new IllegalArgumentException("Table '" + link.getElementCode() + "' of form '" + link.getDataFormCode()
                    + "' takes new rows only; stored rows are changed in their own form");
        }
        if (link.getEntityId() == null) {
            throw new IllegalArgumentException("FormRef '" + link.getElementCode() + "' of form '" + link.getDataFormCode()
                    + "': a new record has no stored children (child id " + child.getEntityId() + ")");
        }
        Class<?> childClass = resolveEntityClass(resolveDataForm(child.getDataFormCode()));
        Object stored = entityManager.find(childClass, child.getEntityId());
        Object parentId = stored == null ? null : getProperty(stored, ref);
        if (stored == null || parentId == null || !String.valueOf(parentId).equals(String.valueOf(link.getEntityId()))) {
            throw new IllegalArgumentException("FormRef '" + link.getElementCode() + "' of form '" + link.getDataFormCode()
                    + "': record " + child.getEntityId() + " is no child of record " + link.getEntityId());
        }
        return stored;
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

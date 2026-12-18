package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.*;
import sciens.cyrodracs.appconfig.value.FormValues;
import sciens.cyrodracs.expression.EditorEntityBuilder;
import sciens.cyrodracs.expression.ExpressionContext;
import sciens.cyrodracs.expression.ExpressionResolver;

import java.util.*;

@Service
public class DataFormEvaluationService {

    private final AppConfigStore appConfigStore;
    private final ExpressionResolver expressionResolver;
    private final EntitySelectService entitySelectService;
    private final EditorEntityBuilder editorEntityBuilder;
    private final EntityManager entityManager;
    private final ColumnRenderer columnRenderer;
    private final GridSurfaceResolver gridSurfaces;
    private final FilterExecutor filterExecutor;

    public DataFormEvaluationService(AppConfigStore appConfigStore,
                                     ExpressionResolver expressionResolver,
                                     EntitySelectService entitySelectService,
                                     EditorEntityBuilder editorEntityBuilder,
                                     EntityManager entityManager,
                                     ColumnRenderer columnRenderer,
                                     GridSurfaceResolver gridSurfaces,
                                     FilterExecutor filterExecutor) {
        this.columnRenderer = columnRenderer;
        this.gridSurfaces = gridSurfaces;
        this.filterExecutor = filterExecutor;
        this.appConfigStore = appConfigStore;
        this.expressionResolver = expressionResolver;
        this.entitySelectService = entitySelectService;
        this.editorEntityBuilder = editorEntityBuilder;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public Map<String, ElementState> evaluate(String dataFormCode, Long entityId,
                                               String changedElement,
                                               Map<String, String> formState) {
        return evaluate(dataFormCode, entityId, changedElement, formState, Set.of());
    }

    /**
     * @param lockedElements element codes the client shows locked for a
     *        reason only it knows (bound to the parent row); selects that
     *        are not editable by configuration or by their rule are locked
     *        without being listed. A locked select gets a label, no options
     *        (`filteredEntitySelect.md` F8).
     */
    @Transactional(readOnly = true)
    public Map<String, ElementState> evaluate(String dataFormCode, Long entityId,
                                               String changedElement,
                                               Map<String, String> formState,
                                               Set<String> lockedElements) {
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) {
            throw new IllegalStateException("AppConfig not loaded");
        }

        DataForm form = config.getDataForms().get(dataFormCode);
        if (form == null) {
            throw new IllegalArgumentException("DataForm not found: " + dataFormCode);
        }

        List<DataFormElement> toEvaluate;
        if (changedElement == null) {
            // Initial load: evaluate all elements with visibility or provider
            toEvaluate = form.getElements().values().stream()
                    .filter(el -> el.getVisibilityRule() != null
                               || el.getEditabilityRule() != null
                               || el.getEntityProviderRef() != null
                               || isDottedValue(el))
                    .toList();
        } else {
            toEvaluate = resolveAffectedElements(form, changedElement);
        }

        // Build editor entity from formState (same as EntitySelectService)
        Object editorEntity = null;
        if (form.getEntity() != null) {
            Class<?> editorEntityClass = resolveClass(form.getEntity().getFqcn());
            if (formState != null && !formState.isEmpty()) {
                editorEntity = editorEntityBuilder.buildFromFormState(
                        editorEntityClass, entityId, formState);
            } else if (entityId != null) {
                editorEntity = entityManager.find(editorEntityClass, entityId);
            }
        }

        ExpressionContext ctx = new ExpressionContext();
        ctx.put("editor", editorEntity);
        ctx.put("formState", formState != null ? formState : Map.of());

        Map<String, ElementState> result = new LinkedHashMap<>();
        Object storedEditor = null;
        ExpressionContext storedCtx = new ExpressionContext();
        storedCtx.put("formState", formState != null ? formState : Map.of());

        for (DataFormElement el : toEvaluate) {
            ElementState state = new ElementState();

            // Visibility
            if (el.getVisibilityRule() != null && el.getVisibilityRule().getExpressionRef() != null) {
                Boolean visible = expressionResolver.resolveBoolean(
                        el.getVisibilityRule().getExpressionRef(), visibilityContext(ctx, dataFormCode, el, entityId));
                state.setVisible(visible != null && visible);
            }

            // Editability decided per record (F1), as the check before a
            // save decides it: an existing record as stored, a new one as
            // the form values make it
            if (el.getEditabilityRule() != null && el.getEditabilityRule().getExpressionRef() != null) {
                if (storedEditor == null && entityId != null && form.getEntity() != null) {
                    storedEditor = entityManager.find(resolveClass(form.getEntity().getFqcn()), entityId);
                    storedCtx.put("editor", storedEditor);
                }
                Boolean editable = expressionResolver.resolveBoolean(
                        el.getEditabilityRule().getExpressionRef(), entityId != null ? storedCtx : ctx);
                state.setEditable(editable != null && editable);
            }

            // A locked select (F8): the bound record as text, no options
            if (el.getEntityProviderRef() != null && el.getEntityRendererRef() != null
                    && isLocked(el, state, lockedElements)) {
                Long id = lockedSelectValue(el, form, entityId, formState);
                if (id != null) {
                    var label = entitySelectService.renderOne(
                            el.getEntityProviderRef(), el.getEntityRendererRef(), id);
                    if (label.isPresent()) state.setLabel(label.get());
                    else state.setMissing(true);
                }
            } else
            // Options (for ENTITY_SELECT elements with a provider); above
            // the threshold the field is searchable instead (F9): the count
            // and the current value's text, the matches come as the user types
            if (el.getEntityProviderRef() != null && el.getEntityRendererRef() != null) {
                EntitySelectCandidates first = entitySelectService.candidates(
                        el.getEntityProviderRef(), el.getEntityRendererRef(),
                        dataFormCode, entityId, formState, null, EntitySelectService.SEARCH_THRESHOLD);
                if (first.getTotalCount() <= EntitySelectService.SEARCH_THRESHOLD) {
                    state.setOptions(first.getItems());
                } else {
                    state.setSearchable(true);
                    state.setTotalCount(first.getTotalCount());
                    Long id = el.bindingPath() == null ? null : lockedSelectValue(el, form, entityId, formState);
                    if (id != null) {
                        var label = entitySelectService.renderOne(
                                el.getEntityProviderRef(), el.getEntityRendererRef(), id);
                        if (label.isPresent()) state.setLabel(label.get());
                        else state.setMissing(true);
                    }
                }
            }

            // Value of a dotted element, read from the editor entity built
            // from the form state: follows a changed related select at once.
            if (isDottedValue(el)) {
                state.setValue(editorEntity == null ? null
                        : FormValues.toClient(columnRenderer.resolveValue(editorEntity, el.bindingPath())));
            }

            result.put(el.getCode(), state);
        }
        return result;
    }

    /**
     * The context of a visibility rule: for a GRID also its stored row count
     * ({@link sciens.cyrodracs.expression.InjectionContext#getGridRowCount()}),
     * counted here because expressions run without the database (BG1).
     */
    private ExpressionContext visibilityContext(ExpressionContext ctx, String dataFormCode,
                                                DataFormElement el, Long entityId) {
        if (el.getType() != DataFormElementType.GRID) return ctx;
        long rows;
        try {
            GridSurfaceResolver.GridSurface surface = gridSurfaces.resolveRows(dataFormCode, el.getCode(), entityId);
            rows = surface.noRows() ? 0
                    : filterExecutor.countMatching(surface.provider(), surface.entityClass(), ctx);
        } catch (RuntimeException e) {
            return ctx; // a table that cannot be read: the rule gets no count (null)
        }
        ExpressionContext gridCtx = new ExpressionContext();
        ctx.getAll().forEach(gridCtx::put);
        gridCtx.put(ExpressionContext.GRID_ROW_COUNT, rows);
        return gridCtx;
    }

    private static boolean isLocked(DataFormElement el, ElementState state, Set<String> lockedElements) {
        if (lockedElements != null && lockedElements.contains(el.getCode())) return true;
        if (el.getEditabilityRule() != null) return Boolean.FALSE.equals(state.getEditable());
        return !el.isEditable();
    }

    /**
     * The id a locked select shows: the form's value if the client sent it
     * (a value bound to the parent row), else the stored record's (a
     * non-editable field is not part of the form state).
     */
    private Long lockedSelectValue(DataFormElement el, DataForm form, Long entityId,
                                   Map<String, String> formState) {
        String sent = formState == null ? null : formState.get(el.bindingPath());
        if (sent != null && !sent.isBlank()) {
            try { return Long.valueOf(sent.trim()); } catch (NumberFormatException e) { return null; }
        }
        if (entityId == null || form.getEntity() == null) return null;
        Object stored = entityManager.find(resolveClass(form.getEntity().getFqcn()), entityId);
        if (stored == null) return null;
        Object related = columnRenderer.resolveValue(stored, el.bindingPath());
        if (related == null) return null;
        Object id = entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(related);
        return id instanceof Number n ? n.longValue() : null;
    }

    /**
     * A read-only element showing an attribute of a related record: its
     * value follows the related select. An editable one keeps what the
     * user types.
     */
    private static boolean isDottedValue(DataFormElement el) {
        return el.getType() != DataFormElementType.GRID && el.bindingPath().contains(".")
                && !el.isEditable() && el.getEditabilityRule() == null;
    }

    /**
     * Resolves the transitive closure of elements affected by a change,
     * returned in topological (BFS) order.
     */
    List<DataFormElement> resolveAffectedElements(DataForm form, String changedElement) {
        // Build adjacency map: dependency code → list of dependent elements
        Map<String, List<DataFormElement>> dependents = new HashMap<>();
        for (DataFormElement el : form.getElements().values()) {
            if (el.getReloadOnChangeOf() != null) {
                for (String dep : el.getReloadOnChangeOf()) {
                    dependents.computeIfAbsent(dep, k -> new ArrayList<>()).add(el);
                }
            }
        }

        // BFS from changedElement
        List<DataFormElement> result = new ArrayList<>();
        Set<String> visited = new LinkedHashSet<>();
        Queue<String> queue = new LinkedList<>();
        queue.add(changedElement);
        visited.add(changedElement);

        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (DataFormElement dep : dependents.getOrDefault(current, List.of())) {
                if (visited.add(dep.getCode())) {
                    result.add(dep);
                    queue.add(dep.getCode());
                }
            }
        }
        return result;
    }

    private Class<?> resolveClass(String fqcn) {
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Entity class not found: " + fqcn, e);
        }
    }
}

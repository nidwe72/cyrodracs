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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sciens.cyrodracs.form.FormPiece;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Group;
import sciens.cyrodracs.renderer.IPiece;
import sciens.cyrodracs.renderer.JpaRecordLoader;
import sciens.cyrodracs.renderer.RenderResult;
import sciens.cyrodracs.renderer.RenderService;

@Service
public class DataFormEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(DataFormEvaluationService.class);

    private final AppConfigStore appConfigStore;
    private final ExpressionResolver expressionResolver;
    private final EntitySelectService entitySelectService;
    private final EditorEntityBuilder editorEntityBuilder;
    private final EntityManager entityManager;
    private final ColumnRenderer columnRenderer;
    private final GridRowCounter gridRowCounter;

    private final EntityTypeRegistry entityTypes;
    private final RenderService renderService;

    private VisibilityEvaluator visibilityEvaluator;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVisibilityEvaluator(VisibilityEvaluator visibilityEvaluator) {
        this.visibilityEvaluator = visibilityEvaluator;
    }

    /** The shared visibility rule (phase D2a): the injected evaluator, else one on this service's resolver. */
    private VisibilityEvaluator visibility() {
        return visibilityEvaluator != null ? visibilityEvaluator : new VisibilityEvaluator(expressionResolver);
    }

    public DataFormEvaluationService(AppConfigStore appConfigStore,
                                     ExpressionResolver expressionResolver,
                                     EntitySelectService entitySelectService,
                                     EditorEntityBuilder editorEntityBuilder,
                                     EntityManager entityManager,
                                     ColumnRenderer columnRenderer,
                                     GridRowCounter gridRowCounter,
                                     EntityTypeRegistry entityTypes,
                                     RenderService renderService) {
        this.entityTypes = entityTypes;
        this.renderService = renderService;
        this.columnRenderer = columnRenderer;
        this.gridRowCounter = gridRowCounter;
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
        List<FormPiece> piecesToEvaluate;
        if (changedElement == null) {
            // Initial load: evaluate all elements with visibility or provider
            toEvaluate = form.getElements().values().stream()
                    .filter(el -> el.getVisibilityRule() != null
                               || el.getEditabilityRule() != null
                               || el.getEntityProviderRef() != null
                               || isDottedValue(el))
                    .toList();
            // and every piece the form answers for (phase 3-6)
            piecesToEvaluate = List.copyOf(form.getPieces().values());
        } else {
            toEvaluate = resolveAffectedElements(form, changedElement);
            piecesToEvaluate = affectedPieces(form, changedElement, toEvaluate);
        }

        // One field, one writer (formDesigner.md DS4.20; phase D2a): every
        // piece on a shared value is answered, so the view knows which writes
        List<List<DataFormElement>> twins = Twins.of(form, config);
        if (!twins.isEmpty()) {
            java.util.LinkedHashSet<DataFormElement> all = new java.util.LinkedHashSet<>(toEvaluate);
            for (List<DataFormElement> g : twins) all.addAll(g);
            toEvaluate = List.copyOf(all);
        }

        // Build editor entity from formState (same as EntitySelectService)
        Object editorEntity = null;
        if (form.getEntity() != null) {
            Class<?> editorEntityClass = resolveClass(form.getEntity());
            if (formState != null && !formState.isEmpty()) {
                editorEntity = editorEntityBuilder.buildFromFormState(
                        editorEntityClass, entityId, formState);
            } else if (entityId != null) {
                editorEntity = entityManager.find(editorEntityClass, entityId);
            }
        }

        // What path rules and display pieces read (phase 3-6): the stored
        // record with the form's values over it, since they may read
        // attributes the form does not edit (expression rules keep the editor)
        Object shownRecord = editorEntity;
        if (form.getEntity() != null && entityId != null && formState != null && !formState.isEmpty()) {
            shownRecord = editorEntityBuilder.buildOverStored(resolveClass(form.getEntity()), entityId, formState);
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

            // Visibility: the expression form, or the path form on the record as
            // the form state makes it (renderables.md RN3.4; phase 3-6)
            if (el.getVisibilityRule() != null && el.getVisibilityRule().getExpressionRef() != null) {
                Boolean visible = expressionResolver.resolveBoolean(
                        el.getVisibilityRule().getExpressionRef(), visibilityContext(ctx, dataFormCode, el, entityId));
                state.setVisible(visible != null && visible);
            } else if (el.getVisibilityRule() != null && el.getVisibilityRule().getPath() != null) {
                state.setVisible(pathHolds(el.getVisibilityRule(), shownRecord));
            }

            // Editability decided per record (F1), as the check before a
            // save decides it: an existing record as stored, a new one as
            // the form values make it
            if (el.getEditabilityRule() != null && el.getEditabilityRule().getExpressionRef() != null) {
                if (storedEditor == null && entityId != null && form.getEntity() != null) {
                    storedEditor = entityManager.find(resolveClass(form.getEntity()), entityId);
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

        // The writer of each shared value: the first piece shown for this
        // record, by its own and its containers' rules (VisibilityEvaluator);
        // the others are written by it. All hidden: nobody writes.
        for (List<DataFormElement> g : twins) {
            DataFormElement writer = null;
            for (DataFormElement t : g) {
                if (!Boolean.FALSE.equals(visibility().visible(form, t, shownRecord, ctx))) { writer = t; break; }
            }
            if (writer == null) continue;
            for (DataFormElement t : g) {
                if (t != writer && result.get(t.getCode()) != null) result.get(t.getCode()).setWrittenBy(writer.getCode());
            }
        }

        // The pieces (renderables.md RN10, RN15.4; phase 3-6): visibility by
        // the same rules as the fields; a display unit's filled tree, a
        // container's filled title. An element's answer wins over a piece's
        // of the same code (the checker warns DUPLICATE_CODE).
        for (FormPiece piece : piecesToEvaluate) {
            if (result.containsKey(piece.code())) continue;
            ElementState state = new ElementState();
            VisibilityRule rule = piece.rule();
            if (rule != null && rule.getExpressionRef() != null && rule.getPath() == null) {
                Boolean visible = expressionResolver.resolveBoolean(rule.getExpressionRef(), ctx);
                state.setVisible(visible != null && visible);
            } else if (rule != null && rule.getPath() != null && rule.getExpressionRef() == null) {
                state.setVisible(pathHolds(rule, shownRecord));
            }
            if (state.isVisible() && shownRecord != null) state.setFilled(fill(form, piece, shownRecord));
            result.put(piece.code(), state);
        }
        return result;
    }

    /**
     * The path form of a rule on the record (RN3.2): an unknown path or no
     * record count as "not set" (the checker reports an unknown path).
     */
    static boolean pathHolds(VisibilityRule rule, Object record) {
        if (record == null) return Boolean.TRUE.equals(rule.getNegate());
        try {
            return rule.pathHolds(record);
        } catch (RuntimeException e) {
            return Boolean.TRUE.equals(rule.getNegate());
        }
    }

    /**
     * A piece rendered for the record (context page, the render service's
     * transport shape): a display unit itself, a container its Group title
     * (null without one). A failure gives no tree and a log line.
     */
    private Object fill(DataForm form, FormPiece piece, Object record) {
        IPiece toRender = piece.piece();
        if (piece.holdsFields()) {
            if (!(toRender instanceof Group g) || g.getTitle() == null || g.getTitle().getChildren().isEmpty()) return null;
            Box title = new Box();
            title.setCode(g.getTitle().getCode() != null ? g.getTitle().getCode() : g.getCode() + "_title");
            title.setLayout(g.getTitle().layoutOrDefault());
            title.getChildren().addAll(g.getTitle().getChildren());
            toRender = title;
        }
        try {
            RenderResult result = renderService.renderFormPiece(toRender, form.getEntity(), record,
                    Locale.getDefault(Locale.Category.FORMAT), new JpaRecordLoader(entityManager));
            return result.toTransportJson();
        } catch (RuntimeException e) {
            log.warn("Form '{}': piece '{}' could not be rendered: {}", form.getCode(), piece.code(), e.toString());
            return null;
        }
    }

    /**
     * The pieces a change affects (phase 3-6): those whose reload entries
     * (stored and computed, {@link FormPiece#reloadOnChangeOf()}) name the
     * changed element or an element the change affects.
     */
    List<FormPiece> affectedPieces(DataForm form, String changedElement, List<DataFormElement> affected) {
        Set<String> changed = new HashSet<>();
        changed.add(changedElement);
        for (DataFormElement el : affected) changed.add(el.getCode());
        List<FormPiece> out = new ArrayList<>();
        for (FormPiece piece : form.getPieces().values()) {
            if (piece.reloadOnChangeOf().stream().anyMatch(changed::contains)) out.add(piece);
        }
        return out;
    }

    /** The context of a visibility rule: for a GRID also its stored row count (BG1, {@link GridRowCounter}). */
    private ExpressionContext visibilityContext(ExpressionContext ctx, String dataFormCode,
                                                DataFormElement el, Long entityId) {
        return gridRowCounter.visibilityContext(ctx, dataFormCode, el, entityId);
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
        Object stored = entityManager.find(resolveClass(form.getEntity()), entityId);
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
     * returned in topological (BFS) order. A changed GRID (a row was
     * deleted, gridElement.md G9.8.3) comes first itself: its visibility
     * may follow its row count.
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
        DataFormElement changed = form.getElements().get(changedElement);
        if (changed != null && changed.getType() == DataFormElementType.GRID) result.add(changed);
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

    /** The entity class of an entity type, from the {@link EntityTypeRegistry} (separation S2a2). */
    private Class<?> resolveClass(String entityType) {
        return entityTypes.classOf(entityType);
    }
}

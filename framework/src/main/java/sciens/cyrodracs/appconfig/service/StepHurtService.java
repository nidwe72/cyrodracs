package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.StepHurt;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.expression.ExpressionContext;
import sciens.cyrodracs.form.FormPiece;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.PathValues;
import sciens.cyrodracs.renderer.RenderContext;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * "Stored records a step would hurt" (formDesigner.md DS4.19; FD48 A, FD49 A,
 * D2-confirm 3, FD60 A, FD65 A, FD66 A; phase D2a, item a6): the one query
 * behind the designer's visibility question (a move, an add, a container's
 * new rule) and later D4's limit question.
 *
 * <ol>
 *   <li>The rules the step puts on the fields: those of the target place and
 *       every container above it, or the container's new rule.</li>
 *   <li>A rule a field has already (its own or a container's, same expression
 *       or path and same "not") is not new (D2-7); no new rule: the empty answer.</li>
 *   <li>The stored records of the form's entity with a value in one of the
 *       fields, read through the app's data access ({@link FilterExecutor},
 *       FD60 A), in pages of 200, at most {@link StepHurt#CAP} counted.</li>
 *   <li>A record counts when a field is shown for it today, has a value, the
 *       new rules hide it, and no other piece on the same value stays shown
 *       (FD65 A: a twin that stays shown keeps the value).</li>
 *   <li>The example is the first counted record by id, labelled by the
 *       entity's first renderer, else "#id".</li>
 * </ol>
 * Read-only: values are never applied to the records. "Only a record the
 * admin may see" (FD60 A): the framework has no permission model yet; the
 * records come through the data access an app may restrict
 * ({@link #visibleToAdmin} is the hook).
 */
@Service
public class StepHurtService {

    static final int PAGE = 200;

    private final AppConfigStore store;
    private final AppConfigObjectRepository objectRepo;
    private final FilterExecutor filterExecutor;
    private final EntityTypeRegistry entityTypes;
    private final RendererLabels rendererLabels;
    private final VisibilityEvaluator visibility;

    public StepHurtService(AppConfigStore store, AppConfigObjectRepository objectRepo, FilterExecutor filterExecutor,
                           EntityTypeRegistry entityTypes, RendererLabels rendererLabels, VisibilityEvaluator visibility) {
        this.store = store;
        this.objectRepo = objectRepo;
        this.filterExecutor = filterExecutor;
        this.entityTypes = entityTypes;
        this.rendererLabels = rendererLabels;
        this.visibility = visibility;
    }

    /** The question's input (GraphQL {@code StepHurtInput}). */
    public record Input(String formCode, List<Long> nodeIds, List<String> bindings, Long parentId, String slot,
                        Long containerId, String expressionRef, String path, Boolean not,
                        Long formRefId, Integer min, Integer max) {

        /** The visibility mode (phase D2a). */
        public Input(String formCode, List<Long> nodeIds, List<String> bindings, Long parentId, String slot,
                     Long containerId, String expressionRef, String path, Boolean not) {
            this(formCode, nodeIds, bindings, parentId, slot, containerId, expressionRef, path, not, null, null, null);
        }
    }

    /** A field the step concerns: an Input of the form, or a binding of a piece being added (element null). */
    private record Target(String name, String binding, DataFormElement element, List<VisibilityRule> newRules) {}

    @Transactional(readOnly = true)
    public StepHurt recordsAStepWouldHurt(Input in) {
        AppConfig config = store.getAppConfig();
        DataForm form = config == null || in.formCode() == null ? null : config.getDataForms().get(in.formCode());
        if (form == null) throw new IllegalArgumentException("Unknown form '" + in.formCode() + "'");
        if (in.formRefId() != null) return outsideLimits(config, form, in.formRefId(), in.min(), in.max());
        Map<Long, VisibilityRule> ruleOfRow = rulesByRowId(form);
        Map<Long, DataFormElement> elementById = new HashMap<>();
        for (DataFormElement e : form.getElements().values()) if (e.getId() != null) elementById.put(e.getId(), e);

        // (1) the rules the step brings, and the fields it concerns
        List<VisibilityRule> brought = new ArrayList<>();
        List<DataFormElement> elements = new ArrayList<>();
        List<String> addedBindings = new ArrayList<>();
        VisibilityRule replaced = null;
        if (in.containerId() != null) {
            VisibilityRule rule = new VisibilityRule();
            rule.setExpressionRef(blankToNull(in.expressionRef()));
            rule.setPath(blankToNull(in.path()));
            rule.setNegate(Boolean.TRUE.equals(in.not()));
            if (VisibilityEvaluator.evaluable(rule)) brought.add(rule);
            replaced = ruleOfRow.get(in.containerId());
            elements.addAll(elementsBelow(in.containerId(), elementById));
        } else {
            if (in.parentId() != null) brought.addAll(rulesAbove(in.parentId(), ruleOfRow));
            for (Long id : in.nodeIds() == null ? List.<Long>of() : in.nodeIds()) {
                DataFormElement e = elementById.get(id);
                if (e != null) elements.add(e);
                else elements.addAll(elementsBelow(id, elementById));
            }
            if (in.bindings() != null) addedBindings.addAll(in.bindings());
        }

        // (2) per field the rules it does not have already (D2-7)
        List<Target> targets = new ArrayList<>();
        for (DataFormElement e : new LinkedHashSet<>(elements)) {
            if (!e.canWrite() || e.getType() == DataFormElementType.GRID || e.getDataBinding() == null) continue;
            List<VisibilityRule> has = new ArrayList<>(e.getContainerRules());
            if (e.getVisibilityRule() != null) has.add(e.getVisibilityRule());
            final VisibilityRule old = replaced;
            has.removeIf(r -> r == old);
            List<VisibilityRule> fresh = brought.stream().filter(r -> has.stream().noneMatch(h -> same(h, r))).toList();
            if (!fresh.isEmpty()) targets.add(new Target(e.getCode(), e.getDataBinding(), e, fresh));
        }
        for (String b : addedBindings) {
            if (!brought.isEmpty()) targets.add(new Target(b, b, null, List.copyOf(brought)));
        }
        if (targets.isEmpty()) return StepHurt.NONE;
        Set<String> ruleNames = new LinkedHashSet<>();
        for (Target t : targets) for (VisibilityRule r : t.newRules()) ruleNames.add(name(r));

        // (3) the stored records with a value in one of the fields
        Class<?> entityClass = entityTypes.classOf(form.getEntity());
        EntityProvider records = new EntityProvider();
        records.setCode("stepHurt:" + form.getCode());
        records.setEntityType(form.getEntity());
        FilterNode filter = anyValue(targets);
        int count = 0;
        boolean capped = false;
        Object example = null;
        for (int offset = 0; !capped; offset += PAGE) {
            FilterExecutor.PagedResult page = filterExecutor.executePagedQuery(records, entityClass, offset, PAGE, filter, null);
            if (page.items().isEmpty()) break;
            for (Object record : page.items()) {
                if (!visibleToAdmin(record) || !hurts(form, record, targets)) continue;
                if (count == StepHurt.CAP) { capped = true; break; }
                count++;
                if (example == null) example = record;
            }
            if (page.items().size() < PAGE) break;
        }
        Long exampleId = example == null ? null : idOf(example);
        return new StepHurt(List.copyOf(ruleNames), targets.stream().map(Target::name).toList(), count, capped,
                exampleId, example == null ? null : label(config, form.getEntity(), example, exampleId));
    }

    /**
     * The limit mode (formDesigner.md DS4.21; FD60 A, FD66 A; phase D4a, K5):
     * the stored records of the form's entity whose number of child records
     * through inline forms {@code formRefId}'s link is above {@code max} or
     * below {@code min} (a record without children counts for {@code min > 0}).
     * The children are read through the app's data access on the embedded
     * form's entity (link IS_NOT_NULL, pages of 200) and grouped by their
     * parent's id, the parents likewise; at most {@link StepHurt#CAP} counted;
     * the example is the first counted record by id with its child count.
     * Both limits null: the empty answer.
     */
    private StepHurt outsideLimits(AppConfig config, DataForm form, Long formRefId, Integer min, Integer max) {
        sciens.cyrodracs.form.FormRef ref = null;
        for (Object n : form.getContent() == null ? List.of()
                : sciens.cyrodracs.renderer.RendererChecks.nodesBelow(form.getContent())) {
            if (n instanceof sciens.cyrodracs.form.FormRef r && Objects.equals(r.getId(), formRefId)) ref = r;
        }
        if (ref == null) throw new IllegalArgumentException("Form '" + form.getCode() + "' has no inline forms with id " + formRefId);
        if (min == null && max == null) return StepHurt.NONE;
        DataForm embedded = ref.getForm() == null ? null : config.getDataForms().get(ref.getForm());
        if (embedded == null || embedded.getEntity() == null || ref.getLink() == null) return StepHurt.NONE;
        // the children per parent id
        Map<Long, Integer> children = new HashMap<>();
        FilterNode linked = new FilterNode();
        linked.setType(FilterNodeType.COMPARISON);
        linked.setField(ref.getLink());
        linked.setOperator(FilterOperator.IS_NOT_NULL);
        EntityProvider childRecords = new EntityProvider();
        childRecords.setCode("stepHurt:" + embedded.getCode());
        childRecords.setEntityType(embedded.getEntity());
        Class<?> childClass = entityTypes.classOf(embedded.getEntity());
        for (int offset = 0; ; offset += PAGE) {
            FilterExecutor.PagedResult page = filterExecutor.executePagedQuery(childRecords, childClass, offset, PAGE, linked, null);
            for (Object child : page.items()) {
                Object parent = PathValues.valueAt(child, ref.getLink());
                if (parent != null) children.merge(idOf(parent), 1, Integer::sum);
            }
            if (page.items().size() < PAGE) break;
        }
        // the parents outside the limits
        EntityProvider records = new EntityProvider();
        records.setCode("stepHurt:" + form.getCode());
        records.setEntityType(form.getEntity());
        Class<?> entityClass = entityTypes.classOf(form.getEntity());
        java.util.TreeMap<Long, Object> counted = new java.util.TreeMap<>();
        boolean capped = false;
        for (int offset = 0; !capped; offset += PAGE) {
            FilterExecutor.PagedResult page = filterExecutor.executePagedQuery(records, entityClass, offset, PAGE, null, null);
            for (Object record : page.items()) {
                if (!visibleToAdmin(record)) continue;
                int n = children.getOrDefault(idOf(record), 0);
                if ((max == null || n <= max) && (min == null || n >= min)) continue;
                if (counted.size() == StepHurt.CAP) { capped = true; break; }
                counted.put(idOf(record), record);
            }
            if (page.items().size() < PAGE) break;
        }
        if (counted.isEmpty()) return new StepHurt(List.of(), List.of(ref.getCode()), 0, false, null, null, null);
        Map.Entry<Long, Object> first = counted.firstEntry();
        return new StepHurt(List.of(), List.of(ref.getCode()), counted.size(), capped, first.getKey(),
                label(config, form.getEntity(), first.getValue(), first.getKey()),
                children.getOrDefault(first.getKey(), 0));
    }

    /** The hook of FD60 A: may the admin see this record? Every record while the framework has no permissions. */
    protected boolean visibleToAdmin(Object record) {
        return true;
    }

    /** (4) a field shown today, with a value, hidden by its new rules, and no twin left shown (FD65 A). */
    private boolean hurts(DataForm form, Object record, List<Target> targets) {
        ExpressionContext ctx = new ExpressionContext();
        ctx.put("editor", record);
        ctx.put("formState", Map.of());
        for (Target t : targets) {
            Object value;
            try {
                value = PathValues.valueAt(record, t.binding());
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (!hasValue(value)) continue;
            if (t.element() != null
                    && Boolean.FALSE.equals(visibility.visible(form, t.element(), record, ctx))) continue;
            if (!Boolean.FALSE.equals(visibility.allHold(t.newRules(), record, ctx, form.getCode(), t.name()))) continue;
            boolean twinShown = false;
            for (DataFormElement twin : form.getElements().values()) {
                if (twin == t.element() || !twin.canWrite() || !Objects.equals(twin.getDataBinding(), t.binding())) continue;
                if (targets.stream().anyMatch(o -> o.element() == twin)) continue;
                if (!Boolean.FALSE.equals(visibility.visible(form, twin, record, ctx))) { twinShown = true; break; }
            }
            if (!twinShown) return true;
        }
        return false;
    }

    private static boolean hasValue(Object value) {
        if (value == null) return false;
        if (value instanceof String s) return !s.isBlank();
        if (value instanceof Collection<?> c) return !c.isEmpty();
        return true;
    }

    /** One IS_NOT_NULL per plain binding (a path through a link is read per record), OR-ed; null: no filter. */
    private static FilterNode anyValue(List<Target> targets) {
        List<FilterNode> parts = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Target t : targets) {
            if (t.binding().contains(".")) return null;
            if (!seen.add(t.binding())) continue;
            FilterNode n = new FilterNode();
            n.setType(FilterNodeType.COMPARISON);
            n.setField(t.binding());
            n.setOperator(FilterOperator.IS_NOT_NULL);
            parts.add(n);
        }
        if (parts.size() == 1) return parts.get(0);
        FilterNode or = new FilterNode();
        or.setType(FilterNodeType.OR_GROUP);
        or.setChildren(parts);
        return or;
    }

    /** The visibility rule of every piece of the form by its row id (Inputs, Tables, Groups, Boxes, Tabs …). */
    private static Map<Long, VisibilityRule> rulesByRowId(DataForm form) {
        Map<Long, VisibilityRule> out = new HashMap<>();
        for (DataFormElement e : form.getElements().values()) {
            if (e.getId() != null && e.getVisibilityRule() != null) out.put(e.getId(), e.getVisibilityRule());
        }
        for (FormPiece p : form.getPieces().values()) {
            if (p.piece() instanceof AbstractPiece a && a.getId() != null && a.getVisibilityRule() != null) {
                out.put(a.getId(), a.getVisibilityRule());
            }
        }
        return out;
    }

    /** The rules of the row {@code id} (a place or a piece) and of every row above it, up to the form. */
    private List<VisibilityRule> rulesAbove(Long id, Map<Long, VisibilityRule> ruleOfRow) {
        List<VisibilityRule> out = new ArrayList<>();
        AppConfigObjectEntity row = objectRepo.findById(id).orElse(null);
        for (AppConfigObjectEntity r = row; r != null; r = r.getParentObject()) {
            if (r.getType() != null && "DataForm".equals(r.getType().getCode())) break;
            VisibilityRule rule = ruleOfRow.get(r.getId());
            if (rule != null && VisibilityEvaluator.evaluable(rule)) out.add(rule);
        }
        return out;
    }

    /** The Inputs and Tables stored below row {@code id} (or the row itself). */
    private List<DataFormElement> elementsBelow(Long id, Map<Long, DataFormElement> elementById) {
        List<DataFormElement> out = new ArrayList<>();
        if (elementById.containsKey(id)) out.add(elementById.get(id));
        AppConfigObjectEntity row = objectRepo.findById(id).orElse(null);
        if (row != null) below(row, elementById, out);
        return out;
    }

    private void below(AppConfigObjectEntity row, Map<Long, DataFormElement> elementById, List<DataFormElement> out) {
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(row)) {
            DataFormElement e = elementById.get(c.getId());
            if (e != null) out.add(e);
            below(c, elementById, out);
        }
    }

    /** The same rule: same expression or path and the same "not" (D2-7). */
    static boolean same(VisibilityRule a, VisibilityRule b) {
        return Objects.equals(a.getExpressionRef(), b.getExpressionRef()) && Objects.equals(a.getPath(), b.getPath())
                && Boolean.TRUE.equals(a.getNegate()) == Boolean.TRUE.equals(b.getNegate());
    }

    static String name(VisibilityRule r) {
        if (r.getExpressionRef() != null) return r.getExpressionRef();
        return (Boolean.TRUE.equals(r.getNegate()) ? "not " : "") + r.getPath();
    }

    private String label(AppConfig config, String entityType, Object record, Long id) {
        EntityRenderer renderer = RecordPickerService.rendererFor(config, entityType, null);
        if (renderer != null) {
            List<String> labels = rendererLabels.plain(renderer, List.of(record), RenderContext.PLAIN);
            if (!labels.isEmpty() && labels.get(0) != null && !labels.get(0).isBlank()) return labels.get(0);
        }
        return "#" + id;
    }

    private static Long idOf(Object entity) {
        try {
            Object id = entity.getClass().getMethod("getId").invoke(entity);
            return id == null ? null : ((Number) id).longValue();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read id from " + entity.getClass().getSimpleName(), e);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

}

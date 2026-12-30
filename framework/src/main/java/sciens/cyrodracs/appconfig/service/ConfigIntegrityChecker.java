package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.PluralAttribute;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.*;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.form.FormChecks;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.expression.ExpressionResolver;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.renderer.RendererChecks;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Integrity checks of the stored configuration (bug-fix plan B3). Warnings
 * only: nothing is skipped or rejected, the problems are listed in the
 * Admin tab ({@code configIssues}) and logged. Run after every build.
 *
 * <p>Checks: a single-value field stored more than once, rows whose parent
 * is missing or of the wrong type, references to elements that do not
 * exist, data bindings and column keys that name no attribute, views
 * without a type, and list views whose provider filters by expression
 * (list views ignore expression filters), unique rules of an entity
 * that the save check cannot map (UNIQUE_RULE_UNMAPPED), provider or
 * renderer codes with the reserved prefix {@code cy:} and form codes with
 * the prefix {@code cyConfig_} of the editor's coded forms (RESERVED_PREFIX),
 * display elements made editable (DISPLAY_EDITABLE) and tones on other
 * elements (TONE_WITHOUT_DISPLAY), type rows of annotated kinds that differ
 * from their descriptors (TYPE_ROW_MISMATCH, metamodel.md MM7), the
 * renderer trees ({@link RendererChecks}: GROUP_WITHOUT_VALUE, INVALID_PATTERN,
 * UNKNOWN_FORMAT, VISIBILITY_*, REF_*, NOT_DRAWN_YET, FIELD_OUTSIDE_CONTENT) and the visibility rules
 * of form elements and form pieces (VISIBILITY_NO_WAY, VISIBILITY_TWO_WAYS, VISIBILITY_PATH_UNKNOWN; the path form is
 * taken in forms since phase 3-6, renderables.md RN3.4, P7 A lifted).
 */
@Service
public class ConfigIntegrityChecker {

    /**
     * The prefix of the config editor's coded forms (`widgetLibrary.md`
     * WG6, in the web library, never stored): a configured form with it
     * would share their test IDs.
     */
    public static final String CODED_FORM_PREFIX = "cyConfig_";

    private final AppConfigObjectRepository objectRepo;
    private final AppConfigTypeRepository typeRepo;
    private final EntityManager entityManager;

    private final EntityTypeRegistry entityTypes;
    private final UniqueRules uniqueRules;
    private final MetamodelRegistry metamodel;

    public ConfigIntegrityChecker(AppConfigObjectRepository objectRepo, AppConfigTypeRepository typeRepo,
                                  EntityManager entityManager,
                                  EntityTypeRegistry entityTypes, UniqueRules uniqueRules,
                                  MetamodelRegistry metamodel) {
        this.metamodel = metamodel;
        this.entityTypes = entityTypes;
        this.uniqueRules = uniqueRules;
        this.objectRepo = objectRepo;
        this.typeRepo = typeRepo;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public List<ConfigIssue> check(AppConfig config) {
        List<ConfigIssue> issues = new ArrayList<>();
        checkRows(issues);
        if (config != null) checkReferences(config, issues);
        checkUniqueRules(issues);
        checkTypeRows(issues);
        return issues;
    }

    /**
     * Type rows of annotated kinds against their descriptors (metamodel.md
     * MM7, S0-3): a row that is missing or differs (parent type, field_name,
     * collection, enum, java_type). The seeder logs the same at start as an
     * ERROR; listed here so it shows in the issue list.
     */
    private void checkTypeRows(List<ConfigIssue> issues) {
        TypeRowCheck.differences(metamodel, typeRepo.findAll()).forEach(d -> issues.add(ConfigIssue.warning(
                TypeRowCheck.ISSUE_CODE, null, "Configuration " + d
                        + "; a migration script must bring the rows in line with the descriptors")));
    }

    /**
     * A unique rule of an entity that the save check cannot map to its
     * attributes (`gridElement.md` G9.8.6, FB4): not checked before a save,
     * the database refuses a duplicate with its own error.
     */
    private void checkUniqueRules(List<ConfigIssue> issues) {
        uniqueRules.unmapped().forEach((entityClass, rules) -> rules.forEach(u ->
                issues.add(ConfigIssue.warning("UNIQUE_RULE_UNMAPPED", null, "Entity "
                        + entityClass.getSimpleName() + ": the unique rule '" + u.name() + "' names the column '"
                        + u.column() + "', which no attribute maps; the save check skips it (the database"
                        + " still refuses a duplicate with its own error)"))));
    }

    // ── Rows ─────────────────────────────────────────────────────────

    private void checkRows(List<ConfigIssue> issues) {
        List<AppConfigObjectEntity> rows = objectRepo.findAll(Sort.by("id"));
        Set<String> typeCodes = typeRepo.findAll().stream().map(AppConfigTypeEntity::getCode)
                .collect(Collectors.toSet());
        Map<Long, AppConfigObjectEntity> byId = rows.stream()
                .collect(Collectors.toMap(AppConfigObjectEntity::getId, r -> r));
        Map<Long, List<AppConfigObjectEntity>> byParent = new HashMap<>();

        for (AppConfigObjectEntity row : rows) {
            Long parentId = row.getParentObjectId();
            if (parentId == null || row.getType() == null) continue;
            AppConfigObjectEntity parent = byId.get(parentId);
            if (parent == null) {
                issues.add(ConfigIssue.warning("ORPHAN_ROW", row.getId(), "Row " + row.getId() + " ("
                        + row.getType().getCode() + " '" + row.getCode() + "') points to the missing parent "
                        + parentId));
                continue;
            }
            byParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(row);
            if (parent.getType() != null && !AppConfigMutationService.fitsParent(
                    row.getType(), parent.getType(), typeCodes::contains, metamodel)) {
                issues.add(ConfigIssue.warning("WRONG_PARENT_TYPE", row.getId(), "Row " + row.getId() + " ("
                        + row.getType().getCode() + " '" + row.getCode() + "') does not belong under "
                        + parent.getType().getCode() + " '" + parent.getCode() + "'; ignored"));
            }
        }

        // An Input or Table outside a form's content slot is never drawn (renderables.md RN15.7; since 3-1)
        issues.addAll(FormChecks.fieldsOutsideContent(rows,
                r -> r.getType() == null ? null : r.getType().getCode()));

        // A single-value field stored twice: the newest row is used
        for (var entry : byParent.entrySet()) {
            Map<String, List<AppConfigObjectEntity>> byType = entry.getValue().stream()
                    .filter(r -> isSingleValue(r, byId.get(entry.getKey())))
                    .collect(Collectors.groupingBy(r -> r.getType().getCode()));
            for (var group : byType.entrySet()) {
                if (group.getValue().size() < 2) continue;
                AppConfigObjectEntity parent = byId.get(entry.getKey());
                List<Long> ids = group.getValue().stream().map(AppConfigObjectEntity::getId).toList();
                // a parent without type (MISSING_TYPE) is named by its code only
                issues.add(ConfigIssue.warning("DUPLICATE_VALUE_ROW", ids.get(0),
                        (parent.getType() == null ? "Row" : parent.getType().getCode())
                        + " '" + parent.getCode() + "' stores " + group.getKey() + " " + ids.size()
                        + " times (rows " + ids + "); the newest is used"));
            }
        }
    }

    /** A single-value field: not a list type and not a nested view/filter (same type as parent). */
    private static boolean isSingleValue(AppConfigObjectEntity row, AppConfigObjectEntity parent) {
        if (row.getType().isCollection()) return false;
        return parent == null || parent.getType() == null
                || !row.getType().getCode().equals(parent.getType().getCode());
    }

    // ── References and bindings ──────────────────────────────────────

    private void checkReferences(AppConfig config, List<ConfigIssue> issues) {
        reservedCodes(config, issues);
        for (DataForm form : config.getDataForms().values()) {
            // the form tree (renderables.md RN15.3, RN15.4, P92 A; since 3-1) and, for a flat form,
            // the loader's issues the old builder did not know (non-blocking, FormLoader.FLAT_NOTES)
            issues.addAll(form.getFlatShapeIssues());
            issues.addAll(FormChecks.check(form));
            // FormRefs (phase 3-10): limits, what an embedded form leaves out
            issues.addAll(FormChecks.checkFormRefs(form, config.getDataForms()));
            // Wizards (phase 3-11): the form after Finish
            issues.addAll(FormChecks.checkWizards(form, config.getDataForms()));
            // Two pieces on one value (phase D2a, FD61 B): the first shown one writes
            issues.addAll(Twins.issues(form, config));
            // A form whose fields are all read-only cannot change anything (F1)
            boolean anyEditable = form.getElements().values().stream()
                    .anyMatch(DataFormElement::canWrite);
            if (!form.getElements().isEmpty() && !anyEditable) {
                issues.add(ConfigIssue.hint("FORM_WITHOUT_EDITABLE_FIELD", form.getId(),
                        "Form '" + form.getCode() + "' has no editable field; it can only show values"));
            }
            Class<?> entity = form.getEntity() == null ? null : classOf(form.getEntity());
            for (DataFormElement el : form.getElements().values()) {
                String where = "Form '" + form.getCode() + "', element '" + el.getCode() + "'";
                ref(issues, el.getId(), where, "entity provider", el.getEntityProviderRef(), config.getEntityProviders());
                ref(issues, el.getId(), where, "entity renderer", el.getEntityRendererRef(), config.getEntityRenderers());
                // renderables.md RN3.4: since phase 3-6 form elements take the path form too (P7 A lifted)
                visibilityRuleWay(issues, el.getVisibilityRule(), where, entity);
                if (el.getVisibilityRule() != null) {
                    ref(issues, el.getId(), where, "visibility expression",
                            el.getVisibilityRule().getExpressionRef(), config.getExpressions());
                    booleanExpression(issues, el.getId(), where, "visibility expression",
                            el.getVisibilityRule().getExpressionRef(), config);
                }
                if (el.getEditabilityRule() != null) {
                    ref(issues, el.getId(), where, "editability expression",
                            el.getEditabilityRule().getExpressionRef(), config.getExpressions());
                    booleanExpression(issues, el.getId(), where, "editability expression",
                            el.getEditabilityRule().getExpressionRef(), config);
                }
                // A validity rule (FC1, validity.md VR6): a true/false expression
                if (el.getValidityRule() != null) {
                    String ref = el.getValidityRule().getExpressionRef();
                    if (ref == null || ref.isEmpty()) {
                        issues.add(ConfigIssue.warning("INCOMPLETE_VALIDITY_RULE", el.getValidityRule().getId(),
                                where + ": validity rule '" + el.getValidityRule().getCode()
                                        + "' names no expression; it checks nothing"));
                    }
                    ref(issues, el.getId(), where, "validity expression", ref, config.getExpressions());
                    booleanExpression(issues, el.getId(), where, "validity expression", ref, config);
                }
                displayElement(issues, where, el);
                // Context bindings of a table fill fields of its row form (G9.6)
                DataForm rowForm = el.getDataFormRef() == null ? null : config.getDataForms().get(el.getDataFormRef());
                for (ContextBinding binding : el.getContextBindings()) {
                    if (binding.getTarget() == null || binding.getSource() == null) {
                        issues.add(ConfigIssue.hint("INCOMPLETE_CONTEXT_BINDING", binding.getId(),
                                where + ": context binding '" + binding.getCode() + "' needs a target and a source; it is ignored"));
                    } else if ("ENTITY".equals(binding.getSource())) {
                        // Before G9 "+" filled the target with the edited record's id
                        issues.add(ConfigIssue.warning("CONTEXT_BINDING_ENTITY_UNUSED", binding.getId(),
                                where + ": context binding '" + binding.getCode()
                                        + "' with source ENTITY no longer sets anything; give the table a parent reference instead"));
                    } else if (rowForm != null && !rowForm.getElements().containsKey(binding.getTarget())) {
                        issues.add(ConfigIssue.warning("DANGLING_REFERENCE", binding.getId(),
                                where + ": context binding '" + binding.getCode() + "' names element '"
                                        + binding.getTarget() + "', which form '" + rowForm.getCode() + "' does not have"));
                    }
                }
                if (el.getType() != DataFormElementType.GRID) {
                    // A broken binding is also marked on the element: the form
                    // shows it as broken and never writes it
                    ConfigIssue broken = path(issues, el.getId(), where + ": data binding", entity, el.bindingPath());
                    el.setBindingProblem(broken == null ? null : broken.message());
                    el.setOptions(broken == null ? enumOptions(el, entity) : new ArrayList<>());
                    checkSearchable(issues, where, el, config);
                } else {
                    ref(issues, el.getDataFormRefNodeId(), where, "row form", el.getDataFormRef(), config.getDataForms());
                    checkGridRowForm(issues, where, el, config);
                    GridSurfaceResolver.GridSurface surface = GridSurfaceResolver.resolveOrNull(config, form, el, entityTypes);
                    Class<?> rows = surface == null ? null : surface.entityClass();
                    checkParentReference(issues, where, el, rows, entity, config);
                    checkFormRefOne(issues, where, el, rows);
                    for (TableColumn col : el.getTableColumns()) {
                        path(issues, col.getId(), where + ", column '" + col.getCode() + "': key", rows, col.getKey());
                        ref(issues, col.getId(), where + ", column '" + col.getCode() + "'", "entity renderer",
                                col.getEntityRendererRef(), config.getEntityRenderers());
                    }
                }
            }
        }
        for (EntityProvider provider : config.getEntityProviders().values()) {
            String where = "Provider '" + provider.getCode() + "'";
            ref(issues, provider.getId(), where, "filter expression", provider.getFilterInjectableRef(),
                    config.getExpressions());
            Class<?> entity = provider.getEntityType() == null ? null : classOf(provider.getEntityType());
            checkFilter(issues, where, provider.getFilter(), entity, config);
            for (SortField sort : provider.getSortFields()) {
                path(issues, sort.getId(), where + ", sort field", entity, sort.getField());
            }
        }
        checkViews(issues, config.getViewTree().values(), config);
        // renderer trees (renderables.md RN2.3, RN2.7, RN3; since phase 1a-0)
        for (EntityRenderer renderer : config.getEntityRenderers().values()) {
            issues.addAll(RendererChecks.check(renderer));
            // kinds stored and checked but not drawn yet by the places (renderables.md RN15.3; since 3-0)
            issues.addAll(RendererChecks.notDrawnYet(renderer));
            issues.addAll(RendererChecks.fieldsInRenderer(renderer));
        }
        // Refs over all renderers: targets, types, cycles (renderables.md RN2.4, RN12; since phase 1b-3)
        issues.addAll(RendererChecks.checkRefs(config.getEntityRenderers().values(), this::classOf));
        // Each and reverse paths over all renderers (renderables.md RN2.4, RN3.2; since phase 1b-4)
        issues.addAll(RendererChecks.checkEaches(config.getEntityRenderers().values(), this::classOf));
        // expressions of renderer pieces: Java pieces and expression rules (renderables.md RN3.1, RN6; since 1b-5)
        issues.addAll(RendererChecks.checkExpressions(config.getEntityRenderers().values(), config.getExpressions()));
    }

    private void checkFilter(List<ConfigIssue> issues, String where, FilterNode node, Class<?> entity,
                             AppConfig config) {
        if (node == null) return;
        ref(issues, node.getId(), where + ", filter '" + node.getCode() + "'", "expression",
                node.getExpressionRef(), config.getExpressions());
        checkListValue(issues, where, node, config);
        if (node.getField() != null) {
            path(issues, node.getId(), where + ", filter '" + node.getCode() + "': field", entity, node.getField());
        }
        for (FilterNode child : node.getChildren()) checkFilter(issues, where, child, entity, config);
    }

    /**
     * The operator IN takes the list of a LIST_VALUE expression; every other operator takes one value
     * (bug fix FB8, `expressions.md`). A LIST_VALUE expression on another operator is joined with commas
     * into one value; any other expression on IN gives a list of one value.
     */
    private static void checkListValue(List<ConfigIssue> issues, String where, FilterNode node, AppConfig config) {
        Expression expr = node.getExpressionRef() == null ? null : config.getExpressions().get(node.getExpressionRef());
        if (expr == null || node.getOperator() == null) return;
        boolean list = ExpressionResolver.isListValue(expr);
        String filter = where + ", filter '" + node.getCode() + "'";
        if (list && node.getOperator() != FilterOperator.IN) {
            issues.add(ConfigIssue.warning("LIST_VALUE_WITHOUT_IN", node.getId(), filter + ": the LIST_VALUE expression '"
                    + expr.getCode() + "' gives a list, but the operator " + node.getOperator()
                    + " compares with one value (the list is joined with commas); use IN"));
        } else if (!list && node.getOperator() == FilterOperator.IN) {
            issues.add(ConfigIssue.warning("IN_WITHOUT_LIST_VALUE", node.getId(), filter + ": the operator IN takes a list,"
                    + " but the expression '" + expr.getCode() + "' gives one value (IN then compares with that one"
                    + " value); use a LIST_VALUE expression"));
        }
    }

    private void checkViews(List<ConfigIssue> issues, Collection<ViewNode> views, AppConfig config) {
        for (ViewNode view : views) {
            String where = "View '" + view.getCode() + "'";
            if (view.getType() == null) {
                issues.add(ConfigIssue.warning("VIEW_WITHOUT_TYPE", view.getId(),
                        where + " has no type; it is not shown in the app"));
            }
            ref(issues, view.getId(), where, "entity provider", view.getEntityProviderRef(), config.getEntityProviders());
            ref(issues, view.getId(), where, "form", view.getDataFormRef(), config.getDataForms());
            // the form "+ Add" opens (phase 3-11)
            ref(issues, view.getAddFormRefNodeId() != null ? view.getAddFormRefNodeId() : view.getId(), where,
                    "add form", view.getAddFormRef(), config.getDataForms());
            EntityProvider provider = config.getEntityProviders().get(view.getEntityProviderRef());
            if (view.getType() == ViewNodeType.ENTITY_LIST && provider != null && usesExpression(provider)) {
                issues.add(ConfigIssue.warning("LIST_VIEW_EXPRESSION_FILTER", view.getId(), where
                        + " uses provider '" + provider.getCode()
                        + "', which filters by expression; list views ignore expression filters"));
            }
            Class<?> rows = provider == null || provider.getEntityType() == null ? null
                    : classOf(provider.getEntityType());
            for (TableColumn col : view.getTableColumns()) {
                path(issues, col.getId(), where + ", column '" + col.getCode() + "': key", rows, col.getKey());
                ref(issues, col.getId(), where + ", column '" + col.getCode() + "'", "entity renderer",
                        col.getEntityRendererRef(), config.getEntityRenderers());
            }
            checkViews(issues, view.getChildren(), config);
        }
    }

    /** True when the provider filters by an expression (directly or in a filter node). */
    /**
     * Provider and renderer codes with the prefix of the framework's
     * built-in lists (`widgetLibrary.md` WG5.3, {@link BuiltInLists}): the
     * generic list query answers such a name with the built-in list, so the
     * application's provider or renderer cannot be asked by name. Form
     * codes with the prefix of the coded config forms (WG6,
     * {@link #CODED_FORM_PREFIX}).
     */
    static void reservedCodes(AppConfig config, List<ConfigIssue> issues) {
        for (DataForm form : config.getDataForms().values()) {
            if (form.getCode() != null && form.getCode().startsWith(CODED_FORM_PREFIX)) {
                issues.add(ConfigIssue.warning("RESERVED_PREFIX", form.getId(), "Form '" + form.getCode()
                        + "' starts with '" + CODED_FORM_PREFIX
                        + "', the prefix of the config editor's coded forms; rename it"));
            }
        }
        for (EntityProvider provider : config.getEntityProviders().values()) {
            if (BuiltInLists.isReserved(provider.getCode())) {
                issues.add(ConfigIssue.warning("RESERVED_PREFIX", provider.getId(), "Entity provider '"
                        + provider.getCode() + "' starts with '" + BuiltInLists.PREFIX
                        + "', the prefix of the framework's built-in lists; rename it"));
            }
        }
        for (EntityRenderer renderer : config.getEntityRenderers().values()) {
            if (BuiltInLists.isReserved(renderer.getCode())) {
                issues.add(ConfigIssue.warning("RESERVED_PREFIX", renderer.getId(), "Entity renderer '"
                        + renderer.getCode() + "' starts with '" + BuiltInLists.PREFIX
                        + "', the prefix of the framework's built-in lists; rename it"));
            }
        }
    }

    public static boolean usesExpression(EntityProvider provider) {
        return provider.getFilterInjectableRef() != null || hasExpression(provider.getFilter());
    }

    private static boolean hasExpression(FilterNode node) {
        if (node == null) return false;
        if (node.getExpressionRef() != null) return true;
        return node.getChildren().stream().anyMatch(ConfigIntegrityChecker::hasExpression);
    }

    /**
     * A form element's or a form piece's visibility rule (renderables.md
     * RN3.1, RN3.4; phase 3-6): exactly one way ({@code VISIBILITY_NO_WAY},
     * {@code VISIBILITY_TWO_WAYS}, the codes of a renderer's rules), and a path the form's entity has
     * ({@code VISIBILITY_PATH_UNKNOWN}; the form would hide the field).
     */
    static void visibilityRuleWay(List<ConfigIssue> issues, sciens.cyrodracs.appconfig.VisibilityRule rule,
                                  String where, Class<?> entity) {
        if (rule == null) return;
        var way = rule.way();
        if (way == sciens.cyrodracs.appconfig.VisibilityRule.Way.BOTH
                || way == sciens.cyrodracs.appconfig.VisibilityRule.Way.NONE) {
            issues.add(ConfigIssue.warning(way == sciens.cyrodracs.appconfig.VisibilityRule.Way.BOTH
                    ? "VISIBILITY_TWO_WAYS" : "VISIBILITY_NO_WAY", rule.getId(), where + ": the visibility rule '"
                    + rule.getCode() + "' needs exactly one way, a path or an expression ("
                    + (way == sciens.cyrodracs.appconfig.VisibilityRule.Way.BOTH ? "it has both" : "it has none")
                    + "); it is not evaluated"));
        }
        if (rule.getPath() != null && entity != null
                && sciens.cyrodracs.renderer.PathValues.typeAt(entity, rule.getPath()) == null) {
            issues.add(ConfigIssue.warning("VISIBILITY_PATH_UNKNOWN", rule.getPathNodeId() != null
                    ? rule.getPathNodeId() : rule.getId(), where + ": the visibility rule '" + rule.getCode()
                    + "' reads the path '" + rule.getPath() + "', which " + entity.getSimpleName() + " does not have"));
        }
    }

    private static void ref(List<ConfigIssue> issues, Long nodeId, String where, String kind, String code,
                            Map<String, ?> targets) {
        if (code == null || code.isEmpty() || targets.containsKey(code)) return;
        issues.add(ConfigIssue.warning("DANGLING_REFERENCE", nodeId,
                where + ": the " + kind + " '" + code + "' does not exist"));
    }

    /** Reports a dotted attribute path that does not exist on the entity class. */
    /** Reports an unknown attribute in {@code path}; returns the issue, or null. */
    /**
     * A reference field with more than {@code EntitySelectService.SEARCH_THRESHOLD}
     * candidates becomes searchable (`filteredEntitySelect.md` F9); typing
     * narrows by the renderer's search fields, so a renderer without any
     * leaves the field unusable. Counted over the provider's whole table, an
     * upper bound: a filter with form context only applies in a form.
     */
    private void checkSearchable(List<ConfigIssue> issues, String where, DataFormElement el, AppConfig config) {
        EntityProvider provider = el.getEntityProviderRef() == null ? null
                : config.getEntityProviders().get(el.getEntityProviderRef());
        EntityRenderer renderer = el.getEntityRendererRef() == null ? null
                : config.getEntityRenderers().get(el.getEntityRendererRef());
        if (provider == null || renderer == null || provider.getEntityType() == null
                || !renderer.getSearchFields().isEmpty()) return;
        Class<?> entity = classOf(provider.getEntityType());
        if (entity == null) return;
        Long count = entityManager.createQuery("select count(e) from " + entity.getName() + " e", Long.class)
                .getSingleResult();
        if (count > EntitySelectService.SEARCH_THRESHOLD) {
            issues.add(ConfigIssue.hint("SEARCH_WITHOUT_SEARCH_FIELDS", el.getId(),
                    where + ": up to " + count + " candidates, so the field is searched by typing, but renderer '"
                            + renderer.getCode() + "' has no search fields; typing will not narrow"));
        }
    }

    private ConfigIssue path(List<ConfigIssue> issues, Long nodeId, String where, Class<?> entity, String path) {
        if (entity == null || path == null || path.isEmpty()) return null;
        ManagedType<?> type;
        try {
            type = entityManager.getMetamodel().managedType(entity);
        } catch (IllegalArgumentException e) {
            return null;
        }
        String[] segments = path.split("\\.");
        for (int i = 0; i < segments.length; i++) {
            Attribute<?, ?> attr;
            try {
                attr = type.getAttribute(segments[i]);
            } catch (IllegalArgumentException e) {
                ConfigIssue issue = ConfigIssue.warning("UNKNOWN_ATTRIBUTE", nodeId, where + " '" + path + "': "
                        + type.getJavaType().getSimpleName() + " has no attribute '" + segments[i] + "'");
                issues.add(issue);
                return issue;
            }
            if (i == segments.length - 1) return null;
            Class<?> next = attr instanceof PluralAttribute<?, ?, ?> plural
                    ? plural.getElementType().getJavaType() : attr.getJavaType();
            try {
                type = entityManager.getMetamodel().managedType(next);
            } catch (IllegalArgumentException e) {
                ConfigIssue issue = ConfigIssue.warning("UNKNOWN_ATTRIBUTE", nodeId, where + " '" + path + "': '"
                        + segments[i] + "' is not a related record, so it has no '" + segments[i + 1] + "'");
                issues.add(issue);
                return issue;
            }
        }
        return null;
    }

    /**
     * Display elements (ALERT, BADGE, CHIP, CARD, STATUS_DOT;
     * `widgetLibrary.md` WG8.1) show their value and are never written: an
     * Editable true or an editability rule on one does nothing
     * (DISPLAY_EDITABLE). A tone on any other element does nothing either
     * (TONE_WITHOUT_DISPLAY). Both warnings, like every check here.
     */
    static void displayElement(List<ConfigIssue> issues, String where, DataFormElement el) {
        boolean display = el.getType() != null && el.getType().display();
        if (display && (el.isEditable() || el.getEditabilityRule() != null)) {
            Long node = el.getEditabilityRule() != null ? el.getEditabilityRule().getId()
                    : el.getEditableNodeId() != null ? el.getEditableNodeId() : el.getId();
            issues.add(ConfigIssue.warning("DISPLAY_EDITABLE", node, where + ": a " + el.getType()
                    + " only shows its value; its editability does nothing, set Editable to false"));
        }
        if (!display && el.getTone() != null) {
            issues.add(ConfigIssue.warning("TONE_WITHOUT_DISPLAY", el.getToneNodeId() != null ? el.getToneNodeId()
                    : el.getId(), where + ": the tone " + el.getTone() + " is used by display elements only"
                    + " (ALERT, BADGE, CHIP, CARD, STATUS_DOT); remove it"));
        }
    }

    /**
     * The options of a SELECT or RADIO_GROUP bound to an enum attribute:
     * the names of the enum's constants, in declaration order, as the
     * column filter builds them ({@code ColumnFilterMetadataService}); FC2,
     * `dataForms.md`. Empty for other types, bindings and unresolvable paths.
     */
    private List<String> enumOptions(DataFormElement el, Class<?> entity) {
        List<String> options = new ArrayList<>();
        if (el.getType() != DataFormElementType.SELECT && el.getType() != DataFormElementType.RADIO_GROUP) {
            return options;
        }
        Class<?> leaf = leafType(entity, el.bindingPath());
        if (leaf != null && leaf.isEnum()) {
            for (Object c : leaf.getEnumConstants()) options.add(((Enum<?>) c).name());
        }
        return options;
    }

    /** The Java type of the last attribute of a dotted path, or null when the path does not resolve. */
    private Class<?> leafType(Class<?> entity, String path) {
        if (entity == null || path == null || path.isEmpty()) return null;
        try {
            ManagedType<?> type = entityManager.getMetamodel().managedType(entity);
            String[] segments = path.split("\\.");
            for (int i = 0; ; i++) {
                Attribute<?, ?> attr = type.getAttribute(segments[i]);
                if (i == segments.length - 1) return attr.getJavaType();
                Class<?> next = attr instanceof PluralAttribute<?, ?, ?> plural
                        ? plural.getElementType().getJavaType() : attr.getJavaType();
                type = entityManager.getMetamodel().managedType(next);
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * A GRID's {@code parentReference} (G9) must lead, on the row entity, to
     * one record of the form's own entity type. With an add action it must
     * be a direct reference: the server sets it on new rows and cannot set
     * a dotted path. A context binding that fills the same field is
     * redundant: the server ignores the value.
     */
    private void checkParentReference(List<ConfigIssue> issues, String where, DataFormElement grid,
                                      Class<?> rows, Class<?> parentEntity, AppConfig config) {
        String ref = grid.getParentReference();
        if (ref == null || ref.isBlank() || rows == null) return;
        String what = where + ": parent reference";
        if (path(issues, grid.getParentReferenceNodeId(), what, rows, ref) != null) return;
        Attribute<?, ?> last = lastAttribute(rows, ref);
        if (last == null) return;
        if (last instanceof PluralAttribute<?, ?, ?>
                || (parentEntity != null && !last.getJavaType().isAssignableFrom(parentEntity))) {
            issues.add(ConfigIssue.warning("PARENT_REFERENCE_WRONG_TYPE", grid.getParentReferenceNodeId(),
                    what + " '" + ref + "' does not point to one "
                            + (parentEntity == null ? "parent record" : parentEntity.getSimpleName())
                            + "; the table shows no rows"));
            return;
        }
        // the table's own rule: a read-only table (Editable false, G9.8.4) has no '+' (FB9)
        boolean plus = grid.getDataFormRef() != null && grid.isAllowAdd() && !grid.readOnlyGrid();
        if (ref.contains(".") && plus) {
            issues.add(ConfigIssue.warning("PARENT_REFERENCE_DOTTED_WITH_ADD", grid.getParentReferenceNodeId(),
                    what + " '" + ref + "' is a dotted path; a new row cannot be linked through it, so '+' saves rows that do not show"));
        }
        DataForm target = grid.getDataFormRef() == null ? null : config.getDataForms().get(grid.getDataFormRef());
        if (target == null) return;
        for (ContextBinding binding : grid.getContextBindings()) {
            DataFormElement bound = binding.getTarget() == null ? null : target.getElements().get(binding.getTarget());
            if (bound != null && ref.equals(bound.bindingPath())) {
                issues.add(ConfigIssue.hint("PARENT_REFERENCE_ALSO_BOUND", binding.getId(),
                        where + ": context binding '" + binding.getCode() + "' fills '" + ref
                                + "', which the parent reference already sets; it can be deleted"));
            }
        }
    }

    /**
     * A FormRef with one child (phase 3-10, P135 A) needs a link that is
     * unique on the child's entity (a one-to-one relation or a join column
     * marked unique); otherwise a record may have several children and the
     * form view would show only the first: {@code FORM_REF_ONE_NOT_UNIQUE}.
     */
    private void checkFormRefOne(List<ConfigIssue> issues, String where, DataFormElement el, Class<?> rows) {
        sciens.cyrodracs.form.FormRef ref = el.embeddedForm();
        if (ref == null || !ref.one() || rows == null || ref.getLink() == null || ref.getLink().contains(".")) return;
        Attribute<?, ?> last = lastAttribute(rows, ref.getLink());
        if (last == null) return;
        boolean unique = last.getPersistentAttributeType() == Attribute.PersistentAttributeType.ONE_TO_ONE;
        if (!unique && last.getJavaMember() instanceof java.lang.reflect.Field field) {
            jakarta.persistence.JoinColumn join = field.getAnnotation(jakarta.persistence.JoinColumn.class);
            unique = join != null && join.unique();
        }
        if (!unique) {
            issues.add(ConfigIssue.warning("FORM_REF_ONE_NOT_UNIQUE", ref.getRepeatNodeId() != null
                    ? ref.getRepeatNodeId() : el.getId(), where + ": one child needs a unique link, but '"
                    + ref.getLink() + "' of " + rows.getSimpleName() + " allows several children per record"
                    + " (make it a one-to-one relation, or choose many)"));
        }
    }

    /**
     * A GRID's rows need an entity: from its provider or its row form
     * (G9.6). Both given: they must name the same entity type, or the form
     * would open rows it cannot edit.
     */
    private void checkGridRowForm(List<ConfigIssue> issues, String where, DataFormElement grid, AppConfig config) {
        EntityProvider provider = grid.getEntityProviderRef() == null ? null
                : config.getEntityProviders().get(grid.getEntityProviderRef());
        DataForm rowForm = grid.getDataFormRef() == null ? null : config.getDataForms().get(grid.getDataFormRef());
        if (grid.getEntityProviderRef() == null && grid.getDataFormRef() == null) {
            issues.add(ConfigIssue.warning("GRID_WITHOUT_ROWS", grid.getId(),
                    where + " has neither an entity provider nor a row form; the table shows nothing"));
            return;
        }
        if (provider != null && rowForm != null && provider.getEntityType() != null
                && rowForm.getEntity() != null && !Objects.equals(provider.getEntityType(), rowForm.getEntity())) {
            issues.add(ConfigIssue.warning("GRID_FORM_TYPE_MISMATCH", grid.getDataFormRefNodeId(),
                    where + ": provider '" + provider.getCode() + "' shows " + provider.getEntityType()
                            + ", but row form '" + rowForm.getCode() + "' edits " + rowForm.getEntity()));
        }
    }

    /** The attribute at the end of {@code path} on {@code entity}; null if the path is broken. */
    private Attribute<?, ?> lastAttribute(Class<?> entity, String path) {
        try {
            ManagedType<?> type = entityManager.getMetamodel().managedType(entity);
            String[] segments = path.split("\\.");
            for (int i = 0; ; i++) {
                Attribute<?, ?> attr = type.getAttribute(segments[i]);
                if (i == segments.length - 1) return attr;
                type = entityManager.getMetamodel().managedType(attr.getJavaType());
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The entity class of an entity type, or null when the registry does not know it. */
    private Class<?> classOf(String entityType) {
        if (!entityTypes.contains(entityType)) return null;
        return entityTypes.classOf(entityType);
    }

    /**
     * A visibility, editability or validity rule must name a {@code BOOLEAN_VALUE}
     * expression; with any other kind {@code ExpressionResolver} refuses: the
     * form's evaluation fails, a validity rule gives "Could not be checked".
     */
    private static void booleanExpression(List<ConfigIssue> issues, Long nodeId, String where, String what,
                                          String code, AppConfig config) {
        if (code == null || config.getExpressions() == null) return;
        Expression expr = config.getExpressions().get(code);
        if (expr == null) return; // reported as a dangling reference
        if (expr.getBaseClass() != InjectableBaseClass.BOOLEAN_VALUE) {
            issues.add(ConfigIssue.warning("WRONG_EXPRESSION_KIND", nodeId,
                    where + ": " + what + " '" + code + "' is not a BOOLEAN_VALUE expression"
                            + " (base class " + expr.getBaseClass() + "); evaluating the form fails"));
        }
    }
}

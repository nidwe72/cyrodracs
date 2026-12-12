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
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;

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
 * (list views ignore expression filters).
 */
@Service
public class ConfigIntegrityChecker {

    private final AppConfigObjectRepository objectRepo;
    private final AppConfigTypeRepository typeRepo;
    private final EntityManager entityManager;

    public ConfigIntegrityChecker(AppConfigObjectRepository objectRepo, AppConfigTypeRepository typeRepo,
                                  EntityManager entityManager) {
        this.objectRepo = objectRepo;
        this.typeRepo = typeRepo;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public List<ConfigIssue> check(AppConfig config) {
        List<ConfigIssue> issues = new ArrayList<>();
        checkRows(issues);
        if (config != null) checkReferences(config, issues);
        return issues;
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
                    row.getType(), parent.getType(), typeCodes::contains)) {
                issues.add(ConfigIssue.warning("WRONG_PARENT_TYPE", row.getId(), "Row " + row.getId() + " ("
                        + row.getType().getCode() + " '" + row.getCode() + "') does not belong under "
                        + parent.getType().getCode() + " '" + parent.getCode() + "'; ignored"));
            }
        }

        // A single-value field stored twice: the newest row is used
        for (var entry : byParent.entrySet()) {
            Map<String, List<AppConfigObjectEntity>> byType = entry.getValue().stream()
                    .filter(r -> isSingleValue(r, byId.get(entry.getKey())))
                    .collect(Collectors.groupingBy(r -> r.getType().getCode()));
            for (var group : byType.entrySet()) {
                if (group.getValue().size() < 2) continue;
                AppConfigObjectEntity parent = byId.get(entry.getKey());
                List<Long> ids = group.getValue().stream().map(AppConfigObjectEntity::getId).toList();
                issues.add(ConfigIssue.warning("DUPLICATE_VALUE_ROW", ids.get(0), parent.getType().getCode()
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
        for (DataForm form : config.getDataForms().values()) {
            // A form whose fields are all read-only cannot change anything (F1)
            boolean anyEditable = form.getElements().values().stream()
                    .anyMatch(DataFormElement::canWrite);
            if (!form.getElements().isEmpty() && !anyEditable) {
                issues.add(ConfigIssue.hint("FORM_WITHOUT_EDITABLE_FIELD", form.getId(),
                        "Form '" + form.getCode() + "' has no editable field; it can only show values"));
            }
            Class<?> entity = form.getEntity() == null ? null : classOf(form.getEntity().getFqcn());
            for (DataFormElement el : form.getElements().values()) {
                String where = "Form '" + form.getCode() + "', element '" + el.getCode() + "'";
                ref(issues, el.getId(), where, "entity provider", el.getEntityProviderRef(), config.getEntityProviders());
                ref(issues, el.getId(), where, "entity renderer", el.getEntityRendererRef(), config.getEntityRenderers());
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
                if (el.getAddAction() != null) {
                    AddAction action = el.getAddAction();
                    ref(issues, el.getId(), where, "add action form",
                            action.getTargetDataFormRef(), config.getDataForms());
                    if (action.getTargetDataFormRef() == null) {
                        issues.add(ConfigIssue.hint("INCOMPLETE_ADD_ACTION", action.getId(),
                                where + ": add action '" + action.getCode() + "' has no target form; the grid shows no add button"));
                    }
                    DataForm target = action.getTargetDataFormRef() == null ? null
                            : config.getDataForms().get(action.getTargetDataFormRef());
                    for (ContextBinding binding : action.getContextBindings() == null
                            ? List.<ContextBinding>of() : action.getContextBindings()) {
                        if (binding.getTarget() == null || binding.getSource() == null) {
                            issues.add(ConfigIssue.hint("INCOMPLETE_CONTEXT_BINDING", binding.getId(),
                                    where + ": context binding '" + binding.getCode() + "' needs a target and a source; it is ignored"));
                        } else if (target != null && !target.getElements().containsKey(binding.getTarget())) {
                            issues.add(ConfigIssue.warning("DANGLING_REFERENCE", binding.getId(),
                                    where + ": context binding '" + binding.getCode() + "' names element '"
                                            + binding.getTarget() + "', which form '" + target.getCode() + "' does not have"));
                        }
                    }
                }
                if (el.getType() != DataFormElementType.GRID) {
                    // A broken binding is also marked on the element: the form
                    // shows it as broken and never writes it
                    ConfigIssue broken = path(issues, el.getId(), where + ": data binding", entity, el.bindingPath());
                    el.setBindingProblem(broken == null ? null : broken.message());
                } else {
                    EntityProvider grid = config.getEntityProviders().get(el.getEntityProviderRef());
                    Class<?> rows = grid == null || grid.getEntityType() == null ? null
                            : classOf(grid.getEntityType().getFqcn());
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
            Class<?> entity = provider.getEntityType() == null ? null : classOf(provider.getEntityType().getFqcn());
            checkFilter(issues, where, provider.getFilter(), entity, config);
            for (SortField sort : provider.getSortFields()) {
                path(issues, sort.getId(), where + ", sort field", entity, sort.getField());
            }
        }
        checkViews(issues, config.getViewTree().values(), config);
    }

    private void checkFilter(List<ConfigIssue> issues, String where, FilterNode node, Class<?> entity,
                             AppConfig config) {
        if (node == null) return;
        ref(issues, node.getId(), where + ", filter '" + node.getCode() + "'", "expression",
                node.getExpressionRef(), config.getExpressions());
        if (node.getField() != null) {
            path(issues, node.getId(), where + ", filter '" + node.getCode() + "': field", entity, node.getField());
        }
        for (FilterNode child : node.getChildren()) checkFilter(issues, where, child, entity, config);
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
            EntityProvider provider = config.getEntityProviders().get(view.getEntityProviderRef());
            if (view.getType() == ViewNodeType.ENTITY_LIST && provider != null && usesExpression(provider)) {
                issues.add(ConfigIssue.warning("LIST_VIEW_EXPRESSION_FILTER", view.getId(), where
                        + " uses provider '" + provider.getCode()
                        + "', which filters by expression; list views ignore expression filters"));
            }
            Class<?> rows = provider == null || provider.getEntityType() == null ? null
                    : classOf(provider.getEntityType().getFqcn());
            for (TableColumn col : view.getTableColumns()) {
                path(issues, col.getId(), where + ", column '" + col.getCode() + "': key", rows, col.getKey());
                ref(issues, col.getId(), where + ", column '" + col.getCode() + "'", "entity renderer",
                        col.getEntityRendererRef(), config.getEntityRenderers());
            }
            checkViews(issues, view.getChildren(), config);
        }
    }

    /** True when the provider filters by an expression (directly or in a filter node). */
    public static boolean usesExpression(EntityProvider provider) {
        return provider.getFilterInjectableRef() != null || hasExpression(provider.getFilter());
    }

    private static boolean hasExpression(FilterNode node) {
        if (node == null) return false;
        if (node.getExpressionRef() != null) return true;
        return node.getChildren().stream().anyMatch(ConfigIntegrityChecker::hasExpression);
    }

    private static void ref(List<ConfigIssue> issues, Long nodeId, String where, String kind, String code,
                            Map<String, ?> targets) {
        if (code == null || code.isEmpty() || targets.containsKey(code)) return;
        issues.add(ConfigIssue.warning("DANGLING_REFERENCE", nodeId,
                where + ": the " + kind + " '" + code + "' does not exist"));
    }

    /** Reports a dotted attribute path that does not exist on the entity class. */
    /** Reports an unknown attribute in {@code path}; returns the issue, or null. */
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

    private static Class<?> classOf(String fqcn) {
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    /**
     * A visibility or editability rule must name a {@code BOOLEAN_VALUE}
     * expression; with any other kind {@code ExpressionResolver.resolveBoolean}
     * refuses, and the form's evaluation fails.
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

package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.expression.ExpressionContext;
import sciens.cyrodracs.expression.ExpressionResolver;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.TypedQuery;

/**
 * Shared utility that executes EntityProvider queries with filter and sort
 * using JPA Criteria API.
 */
@Component
public class FilterExecutor {

    private final EntityManager entityManager;
    private ExpressionResolver expressionResolver;

    private final EntityTypeRegistry entityTypes;

    public FilterExecutor(EntityManager entityManager,
                          EntityTypeRegistry entityTypes) {
        this.entityTypes = entityTypes;
        this.entityManager = entityManager;
    }

    /** Setter injection to avoid circular dependency (ExpressionResolver → AppConfigStore → FilterExecutor). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setExpressionResolver(ExpressionResolver expressionResolver) {
        this.expressionResolver = expressionResolver;
    }

    private RendererLabels rendererLabels;

    /**
     * Setter injection, lazily (the labels need the configuration store,
     * which needs this class): the tree paths of renderers, kept per
     * configuration snapshot (renderables.md RN7.1, phase 1b-8).
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRendererLabels(@org.springframework.context.annotation.Lazy RendererLabels rendererLabels) {
        this.rendererLabels = rendererLabels;
    }

    /** Holds a page of results together with the total count across all pages. */
    public record PagedResult(List<?> items, long totalCount) {}

    /**
     * Queries all entities matching the provider's filter and sort configuration.
     */
    public List<?> executeQuery(EntityProvider provider, Class<?> entityClass) {
        return executePagedQuery(provider, entityClass, 0, Integer.MAX_VALUE).items();
    }

    /**
     * Queries a page of entities matching the provider's filter and sort configuration.
     *
     * @param offset zero-based first-result index
     * @param limit  maximum number of results to return
     */
    public PagedResult executePagedQuery(EntityProvider provider, Class<?> entityClass,
                                         int offset, int limit) {
        return executePagedQuery(provider, entityClass, offset, limit, null, null);
    }

    /**
     * Queries a page of entities, AND-merging an optional user-supplied filter
     * onto the provider's configured filter and replacing the provider's sort
     * fields with the user-supplied sort when non-empty. An "id ASC" tiebreaker
     * is always appended for stable pagination.
     */
    public PagedResult executePagedQuery(EntityProvider provider, Class<?> entityClass,
                                         int offset, int limit,
                                         FilterNode userFilter, List<SortField> userSort) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        FilterNode effectiveFilter = mergeFilters(provider.getFilter(), userFilter);
        List<SortField> effectiveSort = (userSort != null && !userSort.isEmpty())
                ? userSort : provider.getSortFields();

        // --- count query ---
        CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
        Root<?> countRoot = countQuery.from(entityClass);
        countQuery.select(cb.count(countRoot));
        if (effectiveFilter != null) {
            Predicate countPredicate = buildPredicate(effectiveFilter, countRoot, cb);
            if (countPredicate != null) {
                countQuery.where(countPredicate);
            }
        }
        long totalCount = entityManager.createQuery(countQuery).getSingleResult();

        // --- data query ---
        CriteriaQuery<Object> dataQuery = cb.createQuery(Object.class);
        Root<?> root = dataQuery.from(entityClass);
        dataQuery.select(root);

        if (effectiveFilter != null) {
            Predicate predicate = buildPredicate(effectiveFilter, root, cb);
            if (predicate != null) {
                dataQuery.where(predicate);
            }
        }

        List<Order> orders = new ArrayList<>();
        for (SortField sf : effectiveSort) {
            Path<?> path = walkPath(root, sf.getField());
            orders.add(sf.getDirection() == SortDirection.DESC ? cb.desc(path) : cb.asc(path));
        }
        // Stable pagination tiebreaker — never visible in the API.
        orders.add(cb.asc(root.get("id")));
        dataQuery.orderBy(orders);

        TypedQuery<Object> typedQuery = entityManager.createQuery(dataQuery);
        typedQuery.setFirstResult(offset);
        typedQuery.setMaxResults(limit);

        return new PagedResult(typedQuery.getResultList(), totalCount);
    }

    /**
     * Execute with dynamic expression context. Merges static filter + injectable filter.
     */
    public PagedResult executePagedQuery(EntityProvider provider, Class<?> entityClass,
                                         int offset, int limit,
                                         ExpressionContext context) {
        return executePagedQuery(provider, entityClass, offset, limit, context, null, null);
    }

    /**
     * Execute with dynamic expression context plus user-supplied filter / sort.
     * Resolution order: static filter + injectable filter → AND-merged with userFilter.
     */
    public PagedResult executePagedQuery(EntityProvider provider, Class<?> entityClass,
                                         int offset, int limit,
                                         ExpressionContext context,
                                         FilterNode userFilter, List<SortField> userSort) {
        FilterNode effectiveFilter = materialiseFilter(provider, context);

        EntityProvider resolvedProvider = new EntityProvider();
        resolvedProvider.setEntityType(provider.getEntityType());
        resolvedProvider.setFilter(effectiveFilter);
        resolvedProvider.setSortFields(provider.getSortFields());

        return executePagedQuery(resolvedProvider, entityClass, offset, limit, userFilter, userSort);
    }

    /**
     * Materialise the provider's <em>row predicate</em> without executing any
     * query: resolves expression refs in the static filter, runs the
     * {@code filterInjectableRef} Janino if present, and AND-merges the two.
     * Returns {@code null} when the provider has no row constraint at all.
     *
     * <p>CF3.4.3 needs this as a discrete step to feed both CF3.4.1's
     * projection and the inner-DISTINCT subquery without re-running Janino.
     * Same logic the row-fetch overload of
     * {@link #executePagedQuery(EntityProvider, Class, int, int, ExpressionContext, FilterNode, List)}
     * uses internally — exposed publicly so the picker query can reuse it.
     */
    public FilterNode materialiseFilter(EntityProvider provider, ExpressionContext context) {
        FilterNode staticFilter = resolveFilterExpressions(provider.getFilter(), context);

        FilterNode injectableFilter = null;
        if (provider.getFilterInjectableRef() != null && expressionResolver != null) {
            injectableFilter = expressionResolver.resolveFilter(
                    provider.getFilterInjectableRef(), context);
        }

        return mergeFilters(staticFilter, injectableFilter);
    }

    /**
     * The row predicate of a provider in a list view: only its fixed
     * conditions. List views (and their column pickers) have no form, so
     * they ignore expression filters (bug-fix plan B4): the provider's
     * filter expression is not run, and conditions whose value comes from
     * an expression are left out (before, such a condition compared with
     * {@code null}). Groups left empty disappear.
     */
    public static FilterNode listViewFilter(EntityProvider provider) {
        return withoutExpressionConditions(provider.getFilter());
    }

    static FilterNode withoutExpressionConditions(FilterNode node) {
        if (node == null || node.getExpressionRef() != null) return null;
        if (node.getType() != FilterNodeType.AND_GROUP && node.getType() != FilterNodeType.OR_GROUP) {
            return node;
        }
        List<FilterNode> kept = node.getChildren() == null ? List.of() : node.getChildren().stream()
                .map(FilterExecutor::withoutExpressionConditions)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (kept.isEmpty()) return null;
        if (node.getChildren() != null && kept.size() == node.getChildren().size()) return node;
        FilterNode copy = new FilterNode();
        copy.setId(node.getId());
        copy.setCode(node.getCode());
        copy.setType(node.getType());
        copy.setChildren(kept);
        return copy;
    }

    /**
     * Count-only query against the provider's effective filter (static +
     * injectable, no user filter). Used by the GRID's row-count baseline
     * (gridElement.md G1.6.9): the badge needs to know how many rows
     * would match if the user cleared their column filters, which is the
     * count over the materialised filter without {@code userFilter}.
     */
    public long countMatching(EntityProvider provider, Class<?> entityClass,
                              ExpressionContext context) {
        FilterNode effectiveFilter = materialiseFilter(provider, context);
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
        Root<?> root = countQuery.from(entityClass);
        countQuery.select(cb.count(root));
        if (effectiveFilter != null) {
            Predicate predicate = buildPredicate(effectiveFilter, root, cb);
            if (predicate != null) {
                countQuery.where(predicate);
            }
        }
        return entityManager.createQuery(countQuery).getSingleResult();
    }

    /**
     * AND-merges two FilterNode trees. Either may be null. Exposed package-wide
     * (was private) so {@link PickerCandidatesService}'s CF3.4.3 path can
     * combine the materialised base filter with the picker's
     * other-user-filters before projecting / building the inner DISTINCT.
     */
    static FilterNode mergeFilters(FilterNode left, FilterNode right) {
        if (left == null && right == null) return null;
        if (left == null) return right;
        if (right == null) return left;

        FilterNode merged = new FilterNode();
        merged.setType(FilterNodeType.AND_GROUP);
        merged.setChildren(List.of(left, right));
        return merged;
    }

    private FilterNode resolveFilterExpressions(FilterNode node, ExpressionContext context) {
        if (node == null || expressionResolver == null) return node;
        if (node.getExpressionRef() != null) {
            FilterNode copy = copyFilterNode(node);
            if (node.getOperator() == FilterOperator.IN) {
                // IN reads the list of values: the expression's list goes there (FB8);
                // null or an empty list matches no row
                List<String> resolved = expressionResolver.resolveList(node.getExpressionRef(), context);
                copy.setValues(resolved == null ? List.of() : resolved);
                copy.setValue(null);
            } else {
                copy.setValue(expressionResolver.resolve(node.getExpressionRef(), context));
            }
            copy.setExpressionRef(null);
            return copy;
        }
        if (node.getChildren() != null && !node.getChildren().isEmpty()) {
            FilterNode copy = copyFilterNode(node);
            copy.setChildren(node.getChildren().stream()
                .map(child -> resolveFilterExpressions(child, context))
                .toList());
            return copy;
        }
        return node;
    }

    private FilterNode copyFilterNode(FilterNode source) {
        FilterNode copy = new FilterNode();
        copy.setId(source.getId());
        copy.setCode(source.getCode());
        copy.setType(source.getType());
        copy.setTypeNodeId(source.getTypeNodeId());
        copy.setField(source.getField());
        copy.setFieldNodeId(source.getFieldNodeId());
        copy.setOperator(source.getOperator());
        copy.setOperatorNodeId(source.getOperatorNodeId());
        copy.setValue(source.getValue());
        copy.setValueNodeId(source.getValueNodeId());
        copy.setValues(source.getValues());
        copy.setExpressionRef(source.getExpressionRef());
        copy.setExpressionRefNodeId(source.getExpressionRefNodeId());
        copy.setChildren(source.getChildren());
        return copy;
    }

    Predicate buildPredicate(FilterNode node, Root<?> root, CriteriaBuilder cb) {
        if (node.getType() == null) return null;

        if (node.getType() == FilterNodeType.COMPARISON) {
            return buildComparison(node, root, cb);
        }

        // AND_GROUP or OR_GROUP
        List<Predicate> childPredicates = node.getChildren().stream()
                .map(child -> buildPredicate(child, root, cb))
                .filter(p -> p != null)
                .toList();

        if (childPredicates.isEmpty()) return null;

        Predicate[] arr = childPredicates.toArray(new Predicate[0]);
        return node.getType() == FilterNodeType.AND_GROUP
                ? cb.and(arr)
                : cb.or(arr);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Predicate buildComparison(FilterNode node, Root<?> root, CriteriaBuilder cb) {
        if (node.getField() == null || node.getOperator() == null) return null;

        Path<?> path = walkPath(root, node.getField());
        Class<?> javaType = path.getJavaType();

        return switch (node.getOperator()) {
            case EQUALS -> cb.equal(path, convertValue(node.getValue(), javaType));
            case NOT_EQUALS -> cb.notEqual(path, convertValue(node.getValue(), javaType));
            case GREATER_THAN -> cb.greaterThan((Path<Comparable>) path,
                    (Comparable) convertValue(node.getValue(), javaType));
            case GREATER_THAN_OR_EQUAL -> cb.greaterThanOrEqualTo((Path<Comparable>) path,
                    (Comparable) convertValue(node.getValue(), javaType));
            case LESS_THAN -> cb.lessThan((Path<Comparable>) path,
                    (Comparable) convertValue(node.getValue(), javaType));
            case LESS_THAN_OR_EQUAL -> cb.lessThanOrEqualTo((Path<Comparable>) path,
                    (Comparable) convertValue(node.getValue(), javaType));
            case IS_NULL -> cb.isNull(path);
            case IS_NOT_NULL -> cb.isNotNull(path);
            // no values (none stored, an expression gave null or an empty list): no row,
            // never an empty "in ()" (FB8)
            case IN -> node.getValues() == null || node.getValues().isEmpty() ? cb.disjunction()
                    : path.in(node.getValues().stream()
                    .map(v -> convertValue(v, javaType))
                    .toList());
            // Backslash escapes a literal % or _ (the column filters send
            // the typed text escaped, bug-fix plan B5)
            case LIKE -> cb.like(
                    cb.lower(path.as(String.class)),
                    node.getValue() == null ? null : node.getValue().toLowerCase(),
                    LIKE_ESCAPE);
        };
    }

    /**
     * Sorting by a column that shows a related record sorts by the text it
     * shows (bug-fix plan B5): a sort field naming such a column (key
     * {@code producer}, renderer {@code producerName} with sort field
     * {@code name}) becomes the renderer's sort fields under the column key
     * ({@code producer.name}). A descending user sort reverses the
     * renderer's directions. A renderer without sort fields orders by the
     * attributes its template shows ({@link #shownTextSortFields}). Other
     * sort fields stay as they are; only a renderer that names neither sort
     * fields nor template attributes leaves the sort by the column key (the
     * related record's id).
     */
    public List<SortField> sortByShownText(List<SortField> userSort, List<TableColumn> columns,
                                           java.util.Map<String, EntityRenderer> renderers) {
        return sortByShownText(userSort, columns, renderers, null);
    }

    /**
     * As {@link #sortByShownText(List, List, java.util.Map)} for rows of
     * {@code rowClass}: a column whose key names no related record (a column
     * that draws the row itself, renderables.md RN7.1, phase 1b-8) keeps the
     * sort by its key, the raw value (O6 A).
     */
    public List<SortField> sortByShownText(List<SortField> userSort, List<TableColumn> columns,
                                           java.util.Map<String, EntityRenderer> renderers, Class<?> rowClass) {
        if (userSort == null || userSort.isEmpty()) return userSort;
        List<SortField> result = new ArrayList<>();
        for (SortField sort : userSort) {
            EntityRenderer renderer = columns.stream()
                    .filter(c -> sort.getField() != null && sort.getField().equals(c.getKey()))
                    .map(c -> c.getEntityRendererRef() == null ? null : renderers.get(c.getEntityRendererRef()))
                    .filter(java.util.Objects::nonNull)
                    .findFirst().orElse(null);
            boolean ownValue = rowClass != null && sort.getField() != null && !isReferencePath(rowClass, sort.getField());
            List<SortField> byShownText = renderer == null || ownValue ? List.of() : shownTextSortFields(renderer);
            if (byShownText.isEmpty()) {
                result.add(sort);
                continue;
            }
            boolean reverse = sort.getDirection() == SortDirection.DESC;
            for (SortField byText : byShownText) {
                SortField expanded = new SortField();
                expanded.setField(sort.getField() + "." + byText.getField());
                SortDirection own = byText.getDirection() == null ? SortDirection.ASC : byText.getDirection();
                expanded.setDirection(reverse
                        ? (own == SortDirection.ASC ? SortDirection.DESC : SortDirection.ASC)
                        : own);
                result.add(expanded);
            }
        }
        return result;
    }

    private static final java.util.regex.Pattern TEMPLATE_VARIABLE =
            java.util.regex.Pattern.compile("\\{\\{\\s*([A-Za-z_][\\w.]*)\\s*}}");

    /**
     * The fields that order records by a renderer's shown text (RN7.1): its
     * sort fields, else the paths of its tree in tree order (Field and Range
     * pieces, the placeholders of Texts and display leaves; renderables.md
     * RN7.1, phase 1b-8, {@link RendererLabels#treePaths}), for a renderer
     * without a tree the attributes its template shows, in the order they
     * appear ({@code {{name}} ({{producer.company.name}})} → name,
     * producer.company.name; section tags such as {@code {{#x}}} are
     * skipped); only paths that name attributes of the renderer's entity
     * (no collection on the way), each once, ascending.
     */
    public List<SortField> shownTextSortFields(EntityRenderer renderer) {
        if (renderer.getSortFields() != null && !renderer.getSortFields().isEmpty()) {
            return renderer.getSortFields();
        }
        List<SortField> fields = new ArrayList<>();
        // no fallback without a known entity class
        if (renderer.getEntityType() == null || !entityTypes.contains(renderer.getEntityType())) return fields;
        Class<?> entity = entityTypes.classOf(renderer.getEntityType());
        List<String> paths;
        if (renderer.isHasTree()) {
            paths = rendererLabels != null ? rendererLabels.treePaths(renderer) : RendererLabels.pathsOf(renderer);
        } else {
            paths = templatePaths(renderer.getTemplate());
        }
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (String path : paths) {
            if (!seen.add(path) || !isAttributePath(entity, path)) continue;
            SortField f = new SortField();
            f.setField(path);
            f.setDirection(SortDirection.ASC);
            fields.add(f);
        }
        return fields;
    }

    /** The variables of a template in the order they appear (section tags skipped). */
    public static List<String> templatePaths(String template) {
        List<String> out = new ArrayList<>();
        if (template == null) return out;
        java.util.regex.Matcher m = TEMPLATE_VARIABLE.matcher(template);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    /** Does {@code path} end at a related record (a field whose type is an entity)? */
    static boolean isReferencePath(Class<?> type, String path) {
        Class<?> current = type;
        for (String segment : path.split("\\.")) {
            java.lang.reflect.Field field = null;
            for (Class<?> c = current; c != null && field == null; c = c.getSuperclass()) {
                try {
                    field = c.getDeclaredField(segment);
                } catch (NoSuchFieldException ignored) {
                    // look in the superclass
                }
            }
            if (field == null) return true; // unknown: as before
            current = field.getType();
        }
        for (Class<?> c = current; c != null && c != Object.class; c = c.getSuperclass()) {
            if (c.isAnnotationPresent(jakarta.persistence.Entity.class)) return true;
        }
        return false;
    }

    /** Does {@code path} name a field chain of {@code type} (fields of superclasses too)? */
    private static boolean isAttributePath(Class<?> type, String path) {
        Class<?> current = type;
        for (String segment : path.split("\\.")) {
            java.lang.reflect.Field field = null;
            for (Class<?> c = current; c != null && field == null; c = c.getSuperclass()) {
                try {
                    field = c.getDeclaredField(segment);
                } catch (NoSuchFieldException ignored) {
                    // look in the superclass
                }
            }
            if (field == null || java.util.Collection.class.isAssignableFrom(field.getType())) return false;
            current = field.getType();
        }
        return true;
    }

        /** Escape character of LIKE patterns. */
    public static final char LIKE_ESCAPE = '\\';

    /** A LIKE pattern that matches {@code text} literally anywhere ({@code %text%}). */
    public static String containsPattern(String text) {
        String escaped = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    /**
     * Walks a dot-separated path through JPA joins.
     * E.g., "producer.name" becomes root.join("producer").get("name").
     */
    Path<?> walkPath(Root<?> root, String dotPath) {
        String[] segments = dotPath.split("\\.");
        if (segments.length == 1) {
            return root.get(segments[0]);
        }

        // Join through relationships for all segments except the last
        Join<?, ?> join = root.join(segments[0], JoinType.LEFT);
        for (int i = 1; i < segments.length - 1; i++) {
            join = join.join(segments[i], JoinType.LEFT);
        }
        return join.get(segments[segments.length - 1]);
    }

    private Object convertValue(String value, Class<?> targetType) {
        return sciens.cyrodracs.appconfig.value.ValueConverter.convert(value, targetType);
    }
}

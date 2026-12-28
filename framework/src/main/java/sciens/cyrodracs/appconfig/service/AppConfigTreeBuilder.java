package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.ViewNodeType;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;
import sciens.cyrodracs.appconfig.ContextBinding;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.appconfig.EditabilityRule;
import sciens.cyrodracs.appconfig.ValidityRule;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.metamodel.ConfigRows;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.ValueSet;

import org.springframework.data.domain.Sort;
import sciens.cyrodracs.appconfig.ConfigIssue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class AppConfigTreeBuilder {

    private final AppConfigObjectRepository objectRepo;
    private final EntityTypeRegistry entityTypes;

    /**
     * The generic loader (metamodel.md MM6) on the framework's metamodel
     * (MM3, the Spring bean of {@link MetamodelConfiguration}); it loads the
     * pilot kind {@link EntityRenderer} (MM9).
     */
    private final ConfigTreeLoader loader;

    public AppConfigTreeBuilder(AppConfigObjectRepository objectRepo, EntityTypeRegistry entityTypes,
                                MetamodelRegistry metamodel) {
        this.objectRepo = objectRepo;
        this.entityTypes = entityTypes;
        this.loader = new ConfigTreeLoader(metamodel, Map.of("entityType", new EntityTypeValueSet()));
    }

    /** The app's entity type names as the value set {@code entityType} (same issue as {@link BuildContext#entityTypeOf}). */
    private final class EntityTypeValueSet implements ValueSet {
        @Override public boolean contains(String value) { return entityTypes.contains(value); }
        @Override public String issueCode() { return "UNKNOWN_ENTITY_TYPE"; }
        @Override public String describe() { return "an entity type of " + entityTypes.modelPackage(); }
    }

    /** Builds the tree; problems are skipped (see {@link #build()} for them). */
    @Transactional(readOnly = true)
    public AppConfig buildTree() {
        return build().config();
    }

    /**
     * Builds the configuration tree from the stored rows, leniently: an
     * unknown enum value, a row without type, a duplicate code or a broken
     * reference is skipped and reported as a {@link ConfigIssue} instead of
     * failing (bug-fix plan B1). Siblings are read in their stored order,
     * for every type: by {@code position}, NULL last, then by id, the order
     * of creation (metamodel.md MM4, parley P67 A; the column since V0069).
     * Rows a script writes without a position so keep their place behind the
     * positioned ones; that is the official order of elements, columns,
     * views and renderer pieces.
     */
    @Transactional(readOnly = true)
    public BuildResult build() {
        List<AppConfigObjectEntity> all = new ArrayList<>(objectRepo.findAll(Sort.by("id")));
        all.sort(AppConfigObjectEntity.SIBLING_ORDER);
        BuildContext ctx = new BuildContext(entityTypes, all.stream()
                .filter(o -> o.getParentObjectId() != null)
                .collect(Collectors.groupingBy(AppConfigObjectEntity::getParentObjectId,
                        LinkedHashMap::new, Collectors.toList())));

        List<AppConfigObjectEntity> roots = all.stream()
                .filter(o -> o.getParentObjectId() == null)
                .toList();
        if (roots.isEmpty()) return new BuildResult(null, ctx.issues);
        AppConfigObjectEntity root = roots.get(0);
        for (AppConfigObjectEntity other : roots.subList(1, roots.size())) {
            ctx.issues.add(ConfigIssue.warning("SEVERAL_ROOTS", other.getId(),
                    "Row " + other.getId() + " ('" + other.getCode() + "', " + ctx.typeOf(other)
                    + ") has no parent; only row " + root.getId() + " is the root, it is ignored"));
        }
        return new BuildResult(buildAppConfig(root, ctx), List.copyOf(ctx.issues));
    }

    /**
     * A built configuration, the problems found while building it (a change
     * may not add new ones) and the integrity check warnings
     * ({@link ConfigIntegrityChecker}; never blocking).
     */
    public record BuildResult(AppConfig config, List<ConfigIssue> issues, List<ConfigIssue> checks) {
        public BuildResult(AppConfig config, List<ConfigIssue> issues) {
            this(config, issues, List.of());
        }

        public BuildResult withChecks(List<ConfigIssue> checks) {
            return new BuildResult(config, issues, List.copyOf(checks));
        }

        /** Problems and warnings together. */
        public List<ConfigIssue> all() {
            List<ConfigIssue> all = new ArrayList<>(issues);
            all.addAll(checks);
            return all;
        }
    }

    private AppConfig buildAppConfig(AppConfigObjectEntity entity, BuildContext ctx) {
        AppConfig config = new AppConfig();
        config.setId(entity.getId());
        config.setCode(entity.getCode());

        Map<String, DataForm> dataForms = new LinkedHashMap<>();
        Map<String, EntityProvider> entityProviders = new LinkedHashMap<>();
        Map<String, EntityRenderer> entityRenderers = new LinkedHashMap<>();
        Map<String, ViewNode> viewTree = new LinkedHashMap<>();
        Map<String, Expression> expressions = new LinkedHashMap<>();

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String typeCode = ctx.typeOf(child);
            if ("DataForm".equals(typeCode)) {
                DataForm form = buildDataForm(child, ctx);
                ctx.putUnique(dataForms, form.getCode(), form, "form", child);
            } else if ("EntityProvider".equals(typeCode)) {
                EntityProvider provider = buildEntityProvider(child, ctx);
                ctx.putUnique(entityProviders, provider.getCode(), provider, "provider", child);
            } else if ("EntityRenderer".equals(typeCode)) {
                EntityRenderer renderer = loadEntityRenderer(child, ctx);
                ctx.putUnique(entityRenderers, renderer.getCode(), renderer, "renderer", child);
            } else if ("ViewNode".equals(typeCode)) {
                // Uniqueness of view codes is checked at every level in buildViewNode
                ViewNode viewNode = buildViewNode(child, ctx);
                viewTree.put(viewNode.getCode(), viewNode);
            } else if ("Expression".equals(typeCode)) {
                Expression expr = buildExpression(child, ctx);
                ctx.putUnique(expressions, expr.getCode(), expr, "expression", child);
            }
        }
        config.setDataForms(dataForms);
        config.setEntityProviders(entityProviders);
        config.setEntityRenderers(entityRenderers);
        config.setViewTree(viewTree);
        config.setExpressions(expressions);
        dropBrokenReloadOnChangeOfReferences(dataForms, ctx);
        return config;
    }

    private DataForm buildDataForm(AppConfigObjectEntity entity,
                                   BuildContext ctx) {
        DataForm form = new DataForm();
        form.setId(entity.getId());
        form.setCode(entity.getCode());

        Map<String, DataFormElement> elements = new LinkedHashMap<>();
        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            if ("DataFormElement".equals(ctx.typeOf(child))) {
                DataFormElement element = buildDataFormElement(child, ctx);
                ctx.putUnique(elements, element.getCode(), element,
                        "element of form '" + entity.getCode() + "'", child);
            } else if ("DataFormEntityType".equals(ctx.typeOf(child)) && child.getEnumValue() != null) {
                form.setEntity(ctx.entityTypeOf(child));
                form.setEntityNodeId(child.getId());
            } else if ("DataFormLabel".equals(ctx.typeOf(child))) {
                form.setLabel(child.getCode());
                form.setLabelNodeId(child.getId());
            }
        }
        form.setElements(elements);
        return form;
    }

    private DataFormElement buildDataFormElement(AppConfigObjectEntity entity,
                                                 BuildContext ctx) {
        DataFormElement element = new DataFormElement();
        element.setId(entity.getId());
        element.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("DataFormElementType".equals(childTypeCode) && child.getEnumValue() != null) {
                element.setType(ctx.enumOf(DataFormElementType.class, child));
                element.setTypeNodeId(child.getId());
            } else if ("DisplayTone".equals(childTypeCode) && child.getEnumValue() != null) {
                // the colour role of a display element (widgetLibrary.md WG8.1)
                element.setTone(ctx.enumOf(DisplayTone.class, child));
                element.setToneNodeId(child.getId());
            } else if ("GridDataFormRef".equals(childTypeCode)) {
                element.setDataFormRef(child.getCode());
                element.setDataFormRefNodeId(child.getId());
            } else if ("GridAllowAdd".equals(childTypeCode)) {
                element.setAllowAdd(!"false".equalsIgnoreCase(child.getCode()));
                element.setAllowAddNodeId(child.getId());
            } else if ("ParentReference".equals(childTypeCode)) {
                element.setParentReference(child.getCode());
                element.setParentReferenceNodeId(child.getId());
            } else if ("DataBinding".equals(childTypeCode)) {
                element.setDataBinding(child.getCode());
                element.setDataBindingNodeId(child.getId());
            } else if ("EntityProviderRef".equals(childTypeCode)) {
                element.setEntityProviderRef(child.getCode());
                element.setEntityProviderRefNodeId(child.getId());
            } else if ("EntityRendererRef".equals(childTypeCode)) {
                element.setEntityRendererRef(child.getCode());
                element.setEntityRendererRefNodeId(child.getId());
            } else if ("GridTableColumn".equals(childTypeCode)) {
                element.getTableColumns().add(buildTableColumn(child, ctx,
                        "GridTableColumnKey", "GridTableColumnHeader", "GridTableColumnRendererRef",
                        "GridTableColumnRestrictByVisibleRows"));
            } else if ("ReloadOnChangeOf".equals(childTypeCode)) {
                element.getReloadOnChangeOf().add(child.getCode());
            } else if ("Mandatory".equals(childTypeCode)) {
                element.setMandatory("true".equalsIgnoreCase(child.getCode()));
                element.setMandatoryNodeId(child.getId());
            } else if ("VisibilityRule".equals(childTypeCode)) {
                element.setVisibilityRule(buildVisibilityRule(child, ctx));
            } else if ("Editable".equals(childTypeCode)) {
                element.setEditable("true".equalsIgnoreCase(child.getCode()));
                element.setEditableNodeId(child.getId());
            } else if ("EditabilityRule".equals(childTypeCode)) {
                EditabilityRule rule = new EditabilityRule();
                rule.setId(child.getId());
                rule.setCode(child.getCode());
                for (AppConfigObjectEntity ref : ctx.childrenOf(child.getId())) {
                    if ("EditabilityExpressionRef".equals(ctx.typeOf(ref))) {
                        rule.setExpressionRef(ref.getCode());
                        rule.setExpressionRefNodeId(ref.getId());
                    }
                }
                element.setEditabilityRule(rule);
            } else if ("ValidityRule".equals(childTypeCode)) {
                ValidityRule rule = new ValidityRule();
                rule.setId(child.getId());
                rule.setCode(child.getCode());
                for (AppConfigObjectEntity ref : ctx.childrenOf(child.getId())) {
                    if ("ValidityExpressionRef".equals(ctx.typeOf(ref))) {
                        rule.setExpressionRef(ref.getCode());
                        rule.setExpressionRefNodeId(ref.getId());
                    }
                }
                element.setValidityRule(rule);
            } else if ("ContextBinding".equals(childTypeCode)) {
                element.getContextBindings().add(buildContextBinding(child, ctx));
            }
        }
        return element;
    }

    private ContextBinding buildContextBinding(AppConfigObjectEntity entity,
                                                BuildContext ctx) {
        ContextBinding binding = new ContextBinding();
        binding.setId(entity.getId());
        binding.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("ContextBindingTarget".equals(childTypeCode)) {
                binding.setTarget(child.getCode());
                binding.setTargetNodeId(child.getId());
            } else if ("ContextBindingSource".equals(childTypeCode)) {
                binding.setSource(child.getCode());
                binding.setSourceNodeId(child.getId());
            }
        }
        return binding;
    }

    private EntityProvider buildEntityProvider(AppConfigObjectEntity entity,
                                               BuildContext ctx) {
        EntityProvider provider = new EntityProvider();
        provider.setId(entity.getId());
        provider.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("EntityProviderEntityType".equals(childTypeCode) && child.getEnumValue() != null) {
                provider.setEntityType(ctx.entityTypeOf(child));
                provider.setEntityTypeNodeId(child.getId());
            } else if ("FilterNode".equals(childTypeCode)) {
                provider.setFilter(buildFilterNode(child, ctx));
            } else if ("FilterInjectableRef".equals(childTypeCode)) {
                provider.setFilterInjectableRef(child.getCode());
                provider.setFilterInjectableRefNodeId(child.getId());
            } else if ("SortField".equals(childTypeCode)) {
                provider.getSortFields().add(buildSortField(child, ctx));
            }
        }
        return provider;
    }

    private FilterNode buildFilterNode(AppConfigObjectEntity entity,
                                        BuildContext ctx) {
        FilterNode node = new FilterNode();
        node.setId(entity.getId());
        node.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("FilterNodeType".equals(childTypeCode) && child.getEnumValue() != null) {
                node.setType(ctx.enumOf(FilterNodeType.class, child));
                node.setTypeNodeId(child.getId());
            } else if ("FilterField".equals(childTypeCode)) {
                node.setField(child.getCode());
                node.setFieldNodeId(child.getId());
            } else if ("FilterOperator".equals(childTypeCode) && child.getEnumValue() != null) {
                node.setOperator(ctx.enumOf(FilterOperator.class, child));
                node.setOperatorNodeId(child.getId());
            } else if ("FilterValue".equals(childTypeCode)) {
                node.setValue(child.getCode());
                node.setValueNodeId(child.getId());
            } else if ("FilterValueItem".equals(childTypeCode)) {
                node.getValues().add(child.getCode());
            } else if ("FilterExpressionRef".equals(childTypeCode)) {
                node.setExpressionRef(child.getCode());
                node.setExpressionRefNodeId(child.getId());
            } else if ("FilterNode".equals(childTypeCode)) {
                // Recursive: child FilterNodes for AND_GROUP / OR_GROUP
                FilterNode condition = buildFilterNode(child, ctx);
                condition.setParentId(node.getId());
                node.getChildren().add(condition);
            }
        }
        return node;
    }

    /** A provider's sort field (a renderer's are loaded by the generic loader, MM9). */
    private SortField buildSortField(AppConfigObjectEntity entity,
                                      BuildContext ctx) {
        SortField sortField = new SortField();
        sortField.setId(entity.getId());
        sortField.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("SortFieldField".equals(childTypeCode)) {
                sortField.setField(child.getCode());
                sortField.setFieldNodeId(child.getId());
            } else if ("SortDirection".equals(childTypeCode) && child.getEnumValue() != null) {
                sortField.setDirection(ctx.enumOf(SortDirection.class, child));
                sortField.setDirectionNodeId(child.getId());
            }
        }
        return sortField;
    }

    /**
     * A renderer loaded by the generic loader (metamodel.md MM6, MM9: the
     * pilot, since S0-2 its only loader); its issues go to the context.
     */
    private EntityRenderer loadEntityRenderer(AppConfigObjectEntity entity, BuildContext ctx) {
        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, entity, ctx.rows());
        ctx.issues.addAll(loaded.issues());
        return loaded.root();
    }

    private ViewNode buildViewNode(AppConfigObjectEntity entity,
                                    BuildContext ctx) {
        ViewNode node = new ViewNode();
        node.setId(entity.getId());
        node.setCode(entity.getCode());
        // View codes are unique in the whole tree: menus and test IDs use them
        if (!ctx.viewCodes.add(entity.getCode())) {
            ctx.issues.add(ConfigIssue.warning("DUPLICATE_CODE", entity.getId(),
                    "Two views have the code '" + entity.getCode() + "'; row " + entity.getId()
                    + " hides the earlier one"));
        }

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("ViewNodeType".equals(childTypeCode) && child.getEnumValue() != null) {
                node.setType(ctx.enumOf(ViewNodeType.class, child));
                node.setTypeNodeId(child.getId());
            } else if ("ViewNodeLabel".equals(childTypeCode)) {
                node.setLabel(child.getCode());
                node.setLabelNodeId(child.getId());
            } else if ("ViewNodeProviderRef".equals(childTypeCode)) {
                node.setEntityProviderRef(child.getCode());
                node.setEntityProviderRefNodeId(child.getId());
            } else if ("ViewNodeDataFormRef".equals(childTypeCode)) {
                node.setDataFormRef(child.getCode());
                node.setDataFormRefNodeId(child.getId());
            } else if ("ViewNodeContent".equals(childTypeCode)) {
                node.setContent(child.getCode());
                node.setContentNodeId(child.getId());
            } else if ("ViewNodeAllowAdd".equals(childTypeCode)) {
                node.setAllowAdd(!"false".equalsIgnoreCase(child.getCode()));
                node.setAllowAddNodeId(child.getId());
            } else if ("ViewNode".equals(childTypeCode)) {
                // Recursive: child ViewNodes (GROUP children)
                ViewNode nested = buildViewNode(child, ctx);
                nested.setParentId(node.getId());
                node.getChildren().add(nested);
            } else if ("TableColumn".equals(childTypeCode)) {
                node.getTableColumns().add(buildTableColumn(child, ctx,
                        "TableColumnKey", "TableColumnHeader", "TableColumnRendererRef",
                        "TableColumnRestrictByVisibleRows"));
            }
        }
        return node;
    }

    private TableColumn buildTableColumn(AppConfigObjectEntity entity,
                                          BuildContext ctx,
                                          String keyTypeCode, String headerTypeCode,
                                          String rendererRefTypeCode,
                                          String restrictByVisibleRowsTypeCode) {
        TableColumn column = new TableColumn();
        column.setId(entity.getId());
        column.setCode(entity.getCode());
        // CF3.4.5 — restrictByVisibleRows defaults to true (set on the field
        // initialiser in TableColumn). Only flipped here when an explicit
        // child node is present.

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if (keyTypeCode.equals(childTypeCode)) {
                column.setKey(child.getCode());
                column.setKeyNodeId(child.getId());
            } else if (headerTypeCode.equals(childTypeCode)) {
                column.setHeader(child.getCode());
                column.setHeaderNodeId(child.getId());
            } else if (rendererRefTypeCode.equals(childTypeCode)) {
                column.setEntityRendererRef(child.getCode());
                column.setEntityRendererRefNodeId(child.getId());
            } else if (restrictByVisibleRowsTypeCode.equals(childTypeCode)) {
                column.setRestrictByVisibleRows(Boolean.parseBoolean(child.getCode()));
                column.setRestrictByVisibleRowsNodeId(child.getId());
            }
        }
        return column;
    }

    private Expression buildExpression(AppConfigObjectEntity entity,
                                       BuildContext ctx) {
        Expression expr = new Expression();
        expr.setId(entity.getId());
        expr.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("ExpressionType".equals(childTypeCode) && child.getEnumValue() != null) {
                expr.setType(ctx.enumOf(ExpressionType.class, child));
                expr.setTypeNodeId(child.getId());
            } else if ("ExpressionBody".equals(childTypeCode)) {
                expr.setExpression(child.getCode());
                expr.setExpressionNodeId(child.getId());
            } else if ("InjectableBaseClass".equals(childTypeCode) && child.getEnumValue() != null) {
                expr.setBaseClass(ctx.enumOf(InjectableBaseClass.class, child));
                expr.setBaseClassNodeId(child.getId());
            } else if ("ExpressionDescription".equals(childTypeCode)) {
                expr.setDescription(child.getCode());
                expr.setDescriptionNodeId(child.getId());
            }
        }
        return expr;
    }

    private VisibilityRule buildVisibilityRule(AppConfigObjectEntity entity,
                                               BuildContext ctx) {
        VisibilityRule rule = new VisibilityRule();
        rule.setId(entity.getId());
        rule.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("VisibilityExpressionRef".equals(childTypeCode)) {
                rule.setExpressionRef(child.getCode());
                rule.setExpressionRefNodeId(child.getId());
            } else if ("VisibilityRulePath".equals(childTypeCode)) {
                // the path form is read only so the checker can refuse it on a
                // form element (renderables.md RN3.4, P7 A); forms evaluate the
                // expression form only until step 3
                rule.setPath(child.getCode());
                rule.setPathNodeId(child.getId());
            } else if ("VisibilityRuleNegate".equals(childTypeCode)) {
                rule.setNegate(Boolean.parseBoolean(child.getCode() == null ? null : child.getCode().strip()));
                rule.setNegateNodeId(child.getId());
            }
        }
        return rule;
    }


    /**
     * A reloadOnChangeOf entry must name a sibling element of the same form.
     * A broken entry is dropped and reported (deleting an element removes
     * the entries naming it, see AppConfigMutationService.deleteNode).
     */
    private void dropBrokenReloadOnChangeOfReferences(Map<String, DataForm> dataForms, BuildContext ctx) {
        for (var formEntry : dataForms.entrySet()) {
            Map<String, DataFormElement> elements = formEntry.getValue().getElements();
            for (var elEntry : elements.entrySet()) {
                DataFormElement element = elEntry.getValue();
                element.getReloadOnChangeOf().removeIf(ref -> {
                    if (elements.containsKey(ref)) return false;
                    ctx.issues.add(ConfigIssue.warning("BROKEN_RELOAD_ON_CHANGE_OF", element.getId(),
                            "Form '" + formEntry.getKey() + "', element '" + elEntry.getKey()
                            + "': reloadOnChangeOf names '" + ref
                            + "', which is not an element of this form; ignored"));
                    return true;
                });
            }
        }
    }

    /** State of one build: the rows by parent and the problems found. */
    static final class BuildContext {
        private final EntityTypeRegistry entityTypes;
        private final Map<Long, List<AppConfigObjectEntity>> childrenByParentId;
        final List<ConfigIssue> issues = new ArrayList<>();
        final java.util.Set<String> viewCodes = new java.util.HashSet<>();
        /** Rows already reported as MISSING_TYPE: a row can pass typeOf several times (FB11). */
        final java.util.Set<Long> missingTypeReported = new java.util.HashSet<>();

        BuildContext(EntityTypeRegistry entityTypes, Map<Long, List<AppConfigObjectEntity>> childrenByParentId) {
            this.entityTypes = entityTypes;
            this.childrenByParentId = childrenByParentId;
        }

        List<AppConfigObjectEntity> childrenOf(Long parentId) {
            return childrenByParentId.getOrDefault(parentId, List.of());
        }

        /** The rows as the generic loader reads them; a row without type is reported here (MISSING_TYPE). */
        ConfigRows rows() {
            return new ConfigRows() {
                @Override public List<AppConfigObjectEntity> childrenOf(Long parentId) { return BuildContext.this.childrenOf(parentId); }
                @Override public String typeOf(AppConfigObjectEntity row) { return BuildContext.this.typeOf(row); }
            };
        }

        /** The row's type code, or "" (reported once per row) when the type row is missing. */
        String typeOf(AppConfigObjectEntity row) {
            if (row.getType() == null || row.getType().getCode() == null) {
                if (missingTypeReported.add(row.getId())) {
                    issues.add(ConfigIssue.warning("MISSING_TYPE", row.getId(),
                            "Row " + row.getId() + " ('" + row.getCode() + "') has no type; ignored"));
                }
                return "";
            }
            return row.getType().getCode();
        }

        /** The row's enum value as {@code type}, or null (reported) when unknown. */
        <E extends Enum<E>> E enumOf(Class<E> type, AppConfigObjectEntity row) {
            try {
                return Enum.valueOf(type, row.getEnumValue());
            } catch (IllegalArgumentException e) {
                issues.add(ConfigIssue.warning("UNKNOWN_ENUM_VALUE", row.getId(),
                        "Row " + row.getId() + " (" + typeOf(row) + "): '" + row.getEnumValue()
                        + "' is not a value of " + type.getSimpleName() + "; ignored"));
                return null;
            }
        }

        /**
         * The row's entity type name, or null (reported) when the registry does
         * not know it (separation S2c: the names are text, checked against
         * {@link EntityTypeRegistry} instead of an enum).
         */
        String entityTypeOf(AppConfigObjectEntity row) {
            String name = row.getEnumValue();
            if (entityTypes.contains(name)) return name;
            issues.add(ConfigIssue.warning("UNKNOWN_ENTITY_TYPE", row.getId(),
                    "Row " + row.getId() + " (" + typeOf(row) + "): '" + name
                    + "' is not an entity type of " + entityTypes.modelPackage() + "; ignored"));
            return null;
        }

        /** Puts by code; a second entry with the same code is reported (the later one wins). */
        <T> void putUnique(Map<String, T> map, String code, T value, String kind,
                           AppConfigObjectEntity row) {
            if (map.containsKey(code)) {
                issues.add(ConfigIssue.warning("DUPLICATE_CODE", row.getId(),
                        "Two " + kind + "s have the code '" + code + "'; row " + row.getId()
                        + " hides the earlier one"));
            }
            map.put(code, value);
        }
    }
}

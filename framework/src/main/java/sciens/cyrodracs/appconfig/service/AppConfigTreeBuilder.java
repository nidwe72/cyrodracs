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
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.NodeIds;
import sciens.cyrodracs.metamodel.PropertyDescriptor;
import sciens.cyrodracs.metamodel.ValueSet;

import org.springframework.data.domain.Sort;
import sciens.cyrodracs.appconfig.ConfigIssue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AppConfigTreeBuilder {

    private final AppConfigObjectRepository objectRepo;
    private final EntityTypeRegistry entityTypes;

    /**
     * The metamodel's kinds (metamodel.md MM3); for now only the pilot
     * (MM9), listed by hand until classpath scanning (MM11).
     */
    static final MetamodelRegistry METAMODEL = MetamodelRegistry.of(EntityRenderer.class, SortField.class);

    /** The generic loader (MM6); the pilot is still loaded by {@link #buildEntityRenderer} in production. */
    private final ConfigTreeLoader loader;

    public AppConfigTreeBuilder(AppConfigObjectRepository objectRepo, EntityTypeRegistry entityTypes) {
        this.objectRepo = objectRepo;
        this.entityTypes = entityTypes;
        this.loader = new ConfigTreeLoader(METAMODEL, Map.of("entityType", new EntityTypeValueSet()));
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
     * failing (bug-fix plan B1). Rows are read in id order, the order of
     * creation, which is the official order of elements, columns and views.
     */
    @Transactional(readOnly = true)
    public BuildResult build() {
        List<AppConfigObjectEntity> all = objectRepo.findAll(Sort.by("id"));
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
                EntityRenderer renderer = buildEntityRenderer(child, ctx);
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

    private SortField buildSortField(AppConfigObjectEntity entity,
                                      BuildContext ctx) {
        return buildSortField(entity, ctx, "SortFieldField", "SortDirection");
    }

    private SortField buildSortField(AppConfigObjectEntity entity,
                                      BuildContext ctx,
                                      String fieldTypeCode,
                                      String directionTypeCode) {
        SortField sortField = new SortField();
        sortField.setId(entity.getId());
        sortField.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if (fieldTypeCode.equals(childTypeCode)) {
                sortField.setField(child.getCode());
                sortField.setFieldNodeId(child.getId());
            } else if (directionTypeCode.equals(childTypeCode) && child.getEnumValue() != null) {
                sortField.setDirection(ctx.enumOf(SortDirection.class, child));
                sortField.setDirectionNodeId(child.getId());
            }
        }
        return sortField;
    }

    private EntityRenderer buildEntityRenderer(AppConfigObjectEntity entity,
                                                BuildContext ctx) {
        EntityRenderer renderer = new EntityRenderer();
        renderer.setId(entity.getId());
        renderer.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("EntityRendererEntityType".equals(childTypeCode) && child.getEnumValue() != null) {
                renderer.setEntityType(ctx.entityTypeOf(child));
                renderer.setEntityTypeNodeId(child.getId());
            } else if ("EntityRendererTemplate".equals(childTypeCode)) {
                renderer.setTemplate(child.getCode());
                renderer.setTemplateNodeId(child.getId());
            } else if ("EntityRendererSearchField".equals(childTypeCode)) {
                renderer.getSearchFields().add(child.getCode());
            } else if ("EntityRendererSortField".equals(childTypeCode)) {
                renderer.getSortFields().add(buildSortField(
                        child, ctx,
                        "EntityRendererSortFieldField",
                        "EntityRendererSortFieldDirection"));
            }
        }
        return renderer;
    }

    /**
     * The pilot loaded by the generic loader (metamodel.md MM9) from the same
     * rows as {@link #buildEntityRenderer}; its issues go to the context.
     * Not used in production yet: the acceptance test compares the two.
     */
    LoadedTree<EntityRenderer> loadEntityRendererGenerically(AppConfigObjectEntity entity, BuildContext ctx) {
        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, entity, ctx.rows());
        ctx.issues.addAll(loaded.issues());
        return loaded;
    }

    /** One renderer loaded both ways, each with the issues of its own load. */
    record RendererLoads(EntityRenderer handWritten, List<ConfigIssue> handWrittenIssues,
                         EntityRenderer generic, NodeIds genericNodeIds, List<ConfigIssue> genericIssues) {}

    /**
     * Every renderer row among {@code all} loaded with {@link #buildEntityRenderer}
     * and with the generic loader, each on a fresh context (acceptance test
     * of MM9). {@code all} are the stored rows in id order.
     */
    List<RendererLoads> loadEntityRenderersBothWays(List<AppConfigObjectEntity> all) {
        Map<Long, List<AppConfigObjectEntity>> byParent = all.stream()
                .filter(o -> o.getParentObjectId() != null)
                .collect(Collectors.groupingBy(AppConfigObjectEntity::getParentObjectId,
                        LinkedHashMap::new, Collectors.toList()));
        List<RendererLoads> result = new ArrayList<>();
        for (AppConfigObjectEntity row : all) {
            if (row.getType() == null || !"EntityRenderer".equals(row.getType().getCode())) continue;
            BuildContext handCtx = new BuildContext(entityTypes, byParent);
            EntityRenderer hand = buildEntityRenderer(row, handCtx);
            BuildContext genericCtx = new BuildContext(entityTypes, byParent);
            LoadedTree<EntityRenderer> generic = loadEntityRendererGenerically(row, genericCtx);
            result.add(new RendererLoads(hand, List.copyOf(handCtx.issues),
                    generic.root(), generic.nodeIds(), List.copyOf(genericCtx.issues)));
        }
        return result;
    }

    /**
     * Public hook of the acceptance check (metamodel.md MM9, parley P63 A):
     * one line per difference between the hand-written and the generic load
     * of every stored renderer (fields compared one by one into every
     * registered kind, node ids and the generic side map included, issues
     * too); empty when both agree. Apps call it by name from a guard test
     * until {@link #buildEntityRenderer} is deleted, then it goes too.
     */
    @Transactional(readOnly = true)
    public List<String> genericLoadDifferences() {
        return differences(loadEntityRenderersBothWays(objectRepo.findAll(Sort.by("id"))));
    }

    /**
     * Companion of {@link #genericLoadDifferences()}: how many stored
     * renderers the comparison covers, so an app's check can require that it
     * compared something (called by name like the hook).
     */
    @Transactional(readOnly = true)
    public int genericLoadComparedRenderers() {
        return loadEntityRenderersBothWays(objectRepo.findAll(Sort.by("id"))).size();
    }

    static List<String> differences(List<RendererLoads> loads) {
        List<String> out = new ArrayList<>();
        for (RendererLoads load : loads) {
            String where = "renderer " + load.handWritten().getCode();
            compareFields(load.handWritten(), load.generic(), load.genericNodeIds(), where, out);
            if (!load.handWrittenIssues().equals(load.genericIssues())) {
                out.add(where + ": issues " + load.handWrittenIssues() + " vs " + load.genericIssues());
            }
        }
        return out;
    }

    static void compareFields(Object expected, Object actual, String where, List<String> out) {
        compareFields(expected, actual, null, where, out);
    }

    /**
     * Compares two objects field by field, recursing into values of any
     * registered kind (single or in a list). With {@code nodeIds} (the side
     * map of the generic load, whose objects are {@code actual}'s), it also
     * checks for every property of a kind that the side map agrees with the
     * expected object: the expected {@code …NodeId} field for a single value,
     * one id per value for a multi-valued property.
     */
    static void compareFields(Object expected, Object actual, NodeIds nodeIds, String where, List<String> out) {
        if (actual == null || expected.getClass() != actual.getClass()) {
            out.add(where + ": " + expected + " vs " + actual);
            return;
        }
        for (java.lang.reflect.Field f : expected.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            f.setAccessible(true);
            Object e;
            Object a;
            try {
                e = f.get(expected);
                a = f.get(actual);
            } catch (IllegalAccessException ex) {
                out.add(where + "." + f.getName() + ": not readable");
                continue;
            }
            String at = where + "." + f.getName();
            if (e instanceof List<?> el && a instanceof List<?> al) {
                if (el.size() != al.size()) {
                    out.add(at + ": size " + el.size() + " vs " + al.size());
                    continue;
                }
                for (int i = 0; i < el.size(); i++) {
                    compareValue(el.get(i), al.get(i), nodeIds, at + "[" + i + "]", out);
                }
            } else {
                compareValue(e, a, nodeIds, at, out);
            }
        }
        if (nodeIds != null) compareSideMap(expected, actual, nodeIds, where, out);
    }

    private static void compareValue(Object e, Object a, NodeIds nodeIds, String at, List<String> out) {
        if (e != null && METAMODEL.kindOf(e.getClass()).isPresent()) {
            compareFields(e, a, nodeIds, at, out);
        } else if (!java.util.Objects.equals(e, a)) {
            out.add(at + ": " + e + " vs " + a);
        }
    }

    private static void compareSideMap(Object expected, Object actual, NodeIds nodeIds, String where, List<String> out) {
        Optional<KindDescriptor> kind = METAMODEL.kindOf(actual.getClass());
        if (kind.isEmpty()) return;
        for (PropertyDescriptor p : kind.get().properties()) {
            String at = where + " side map " + p.name();
            if (p.multiValued()) {
                Object values = readField(actual, p.name());
                int size = values instanceof List<?> l ? l.size() : 0;
                int ids = nodeIds.all(actual, p.name()).size();
                if (size != ids) out.add(at + ": " + size + " values vs " + ids + " node ids");
            } else {
                Object expectedId = readField(expected, p.name() + "NodeId");
                if (expectedId == null && !hasField(expected, p.name() + "NodeId")) continue;
                Long id = nodeIds.of(actual, p.name());
                if (!java.util.Objects.equals(expectedId, id)) out.add(at + ": " + expectedId + " vs " + id);
            }
        }
    }

    private static boolean hasField(Object o, String name) {
        try {
            o.getClass().getDeclaredField(name);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    private static Object readField(Object o, String name) {
        try {
            java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) {
            return null;
        }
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

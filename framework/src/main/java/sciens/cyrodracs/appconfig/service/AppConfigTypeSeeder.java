package sciens.cyrodracs.appconfig.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.TypeRow;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Seeds APP_CONFIG_TYPE rows (the schema) and an initial root APP_CONFIG_OBJECT
 * row if the tables are empty. Runs once at startup before AppConfigStore loads.
 *
 * <p>Types of annotated kinds (metamodel.md MM7, S0-3) come from the
 * descriptors ({@link TypeRowView}): on a fresh database (no type row yet)
 * they are created; otherwise they are only checked, and each difference is
 * an ERROR log line (the integrity checker lists it as {@code TYPE_ROW_MISMATCH}).
 * Their rows reach existing databases through migration scripts. Other types
 * keep {@code ensureType}: a missing row is created, an existing one is left as it is.
 */
@Component
public class AppConfigTypeSeeder {

    private static final Logger log = LoggerFactory.getLogger(AppConfigTypeSeeder.class);

    private final AppConfigTypeRepository typeRepo;
    private final AppConfigObjectRepository objectRepo;
    private final MetamodelRegistry registry;

    /** True while seeding a database that had no type row. */
    private boolean fresh;
    /** Type rows by code, as created or found during one seeding (parents of annotated kinds). */
    private final Map<String, AppConfigTypeEntity> seen = new HashMap<>();
    private final Set<String> seededKinds = new LinkedHashSet<>();

    public AppConfigTypeSeeder(AppConfigTypeRepository typeRepo, AppConfigObjectRepository objectRepo,
                               MetamodelRegistry registry) {
        this.typeRepo = typeRepo;
        this.objectRepo = objectRepo;
        this.registry = registry;
    }

    @PostConstruct
    @Transactional
    public void seedIfNeeded() {
        requirePositionColumn();
        fresh = typeRepo.count() == 0;
        seen.clear();
        seededKinds.clear();
        seedTypes();
        // annotated kinds seedTypes() does not place (new kinds): after the others
        registry.kinds().stream().map(KindDescriptor::code).filter(c -> !seededKinds.contains(c))
                .forEach(this::seedKindTypes);
        if (!fresh) {
            TypeRowCheck.differences(registry, typeRepo.findAll()).forEach(d -> log.error(
                    "Configuration type rows: {} (metamodel.md MM7: a migration script must bring the rows"
                            + " in line with the descriptors)", d));
        }
        seedDefaultRootIfAbsent();
    }

    /**
     * The column {@code position} (V0069, renderables.md phase 1a-0) must
     * exist: every read of the configuration names it. A database that lags
     * behind stops the start here with a message that says what to do,
     * instead of an SQL error in the first configuration build.
     */
    private void requirePositionColumn() {
        try {
            objectRepo.countPositioned();
        } catch (RuntimeException e) {
            throw new IllegalStateException("The configuration table APP_CONFIG_OBJECT has no column 'position':"
                    + " the database lags behind the framework's migration scripts (V0069). Apply them first"
                    + " (tools/apply-migrations.sh <db>), then start again.", e);
        }
    }

    /**
     * The type rows of one annotated kind from the descriptors: created on a
     * fresh database (parents first, in {@link TypeRowView} order), else left
     * to the check in {@link #seedIfNeeded()}. The docs' {@code {config-tree}}
     * shows the kind's rows at the place of this call
     * ({@code cyrodracs_docs/docs/_ext/codefacts.py}).
     */
    private void seedKindTypes(String kindCode) {
        KindDescriptor kind = registry.kind(kindCode).orElseThrow(() -> new IllegalStateException(
                "AppConfigTypeSeeder: no registered kind " + kindCode));
        seededKinds.add(kindCode);
        if (!fresh) return;
        for (TypeRow row : TypeRowView.ofKind(registry, kind)) {
            AppConfigTypeEntity parent = row.parentCode() == null ? null
                    : seen.computeIfAbsent(row.parentCode(), c -> typeRepo.findByCode(c).orElse(null));
            if (row.parentCode() != null && parent == null) {
                throw new IllegalStateException("AppConfigTypeSeeder: type " + row.code()
                        + " needs the parent type " + row.parentCode() + ", which is not seeded");
            }
            ensureType(row.code(), parent, row.fieldName(), row.collection(), row.enumType(), row.javaType());
        }
    }

    private void seedTypes() {
        AppConfigTypeEntity appConfigType = ensureType("AppConfig", null, null, false, false,
                "sciens.cyrodracs.appconfig.AppConfig");

        AppConfigTypeEntity dataFormType = ensureType("DataForm", appConfigType, "dataForms", true, false,
                "sciens.cyrodracs.appconfig.DataForm");

        AppConfigTypeEntity dataFormElementType = ensureType("DataFormElement", dataFormType, "elements", true, false,
                "sciens.cyrodracs.appconfig.DataFormElement");

        ensureType("DataFormElementType", dataFormElementType, "type", false, true,
                "sciens.cyrodracs.appconfig.DataFormElementType");

        ensureType("DataBinding", dataFormElementType, "dataBinding", false, false,
                "java.lang.String");

        // Display elements (ALERT, BADGE, ...): the colour role (widgetLibrary.md
        // WG8.1, phase WB6); type also in migration V0068
        ensureType("DisplayTone", dataFormElementType, "tone", false, true,
                "sciens.cyrodracs.appconfig.DisplayTone");

        // GRID: the form a row opens in, and whether "+" is shown (G9c)
        ensureType("GridDataFormRef", dataFormElementType, "dataFormRef", false, false,
                "java.lang.String");
        ensureType("GridAllowAdd", dataFormElementType, "allowAdd", false, false,
                "java.lang.Boolean");

        // GRID: the row entity's reference to the edited record (G9)
        ensureType("ParentReference", dataFormElementType, "parentReference", false, false,
                "java.lang.String");

        ensureType("EntityProviderRef", dataFormElementType, "entityProviderRef", false, false,
                "java.lang.String");

        ensureType("EntityRendererRef", dataFormElementType, "entityRendererRef", false, false,
                "java.lang.String");

        // The form's title for people (G9c): "+" tooltips, breadcrumbs
        ensureType("DataFormLabel", dataFormType, "label", false, false,
                "java.lang.String");

        ensureType("DataFormEntityType", dataFormType, "entity", false, true,
                "java.lang.String"); // entity type name, checked by EntityTypeRegistry (S2c, V0067)

        // EntityProvider types
        AppConfigTypeEntity entityProviderType = ensureType("EntityProvider", appConfigType, "entityProviders", true, false,
                "sciens.cyrodracs.appconfig.EntityProvider");

        ensureType("EntityProviderEntityType", entityProviderType, "entityType", false, true,
                "java.lang.String"); // entity type name, checked by EntityTypeRegistry (S2c, V0067)

        // FilterNode types (child of EntityProvider)
        AppConfigTypeEntity filterNodeType = ensureType("FilterNode", entityProviderType, "filter", false, false,
                "sciens.cyrodracs.appconfig.FilterNode");

        ensureType("FilterNodeType", filterNodeType, "type", false, true,
                "sciens.cyrodracs.appconfig.FilterNodeType");

        ensureType("FilterField", filterNodeType, "field", false, false,
                "java.lang.String");

        ensureType("FilterOperator", filterNodeType, "operator", false, true,
                "sciens.cyrodracs.appconfig.FilterOperator");

        ensureType("FilterValue", filterNodeType, "value", false, false,
                "java.lang.String");

        ensureType("FilterValueItem", filterNodeType, "values", true, false,
                "java.lang.String");

        // FilterNode children (recursive: child FilterNodes for AND_GROUP / OR_GROUP)
        ensureType("FilterNodeChildren", filterNodeType, "children", true, false,
                "sciens.cyrodracs.appconfig.FilterNode");

        // SortField: an annotated kind (metamodel.md MM7, S0-3): its rows come
        // from the descriptors, here so a fresh database gets them in the old order
        seedKindTypes("SortField");

        // EntityRenderer (with its relation copy EntityRendererSortField): an
        // annotated kind, rows from the descriptors (metamodel.md MM7, S0-3)
        seedKindTypes("EntityRenderer");

        // ViewTree types
        AppConfigTypeEntity viewNodeType = ensureType("ViewNode", appConfigType, "viewTree", true, false,
                "sciens.cyrodracs.appconfig.ViewNode");

        ensureType("ViewNodeType", viewNodeType, "type", false, true,
                "sciens.cyrodracs.appconfig.ViewNodeType");

        ensureType("ViewNodeLabel", viewNodeType, "label", false, false,
                "java.lang.String");

        ensureType("ViewNodeProviderRef", viewNodeType, "entityProviderRef", false, false,
                "java.lang.String");

        ensureType("ViewNodeDataFormRef", viewNodeType, "dataFormRef", false, false,
                "java.lang.String");

        ensureType("ViewNodeContent", viewNodeType, "content", false, false,
                "java.lang.String");

        // "+" on a list view (V5): "false" hides it; no row means true
        ensureType("ViewNodeAllowAdd", viewNodeType, "allowAdd", false, false,
                "java.lang.Boolean");

        // ViewNode children (recursive: parent is ViewNode, child type is also ViewNode)
        ensureType("ViewNodeChildren", viewNodeType, "children", true, false,
                "sciens.cyrodracs.appconfig.ViewNode");

        // TableColumn types
        AppConfigTypeEntity tableColumnType = ensureType("TableColumn", viewNodeType, "tableColumns", true, false,
                "sciens.cyrodracs.appconfig.TableColumn");

        ensureType("TableColumnKey", tableColumnType, "key", false, false,
                "java.lang.String");

        ensureType("TableColumnHeader", tableColumnType, "header", false, false,
                "java.lang.String");

        ensureType("TableColumnRendererRef", tableColumnType, "entityRendererRef", false, false,
                "java.lang.String");

        // CF3.4.5 — opt-out flag for restrict-by-visible-rows behaviour on
        // ENUM dropdowns and ENTITY_REF pickers. Default true at tree-build
        // time; admin can set false explicitly via the admin editor checkbox.
        ensureType("TableColumnRestrictByVisibleRows", tableColumnType, "restrictByVisibleRows", false, false,
                "java.lang.Boolean");

        // GRID TableColumns on DataFormElement (reuses TableColumn model)
        AppConfigTypeEntity gridTableColumnType = ensureType("GridTableColumn", dataFormElementType, "tableColumns", true, false,
                "sciens.cyrodracs.appconfig.TableColumn");

        ensureType("GridTableColumnKey", gridTableColumnType, "key", false, false,
                "java.lang.String");

        ensureType("GridTableColumnHeader", gridTableColumnType, "header", false, false,
                "java.lang.String");

        ensureType("GridTableColumnRendererRef", gridTableColumnType, "entityRendererRef", false, false,
                "java.lang.String");

        // CF3.4.5 — same flag for GridTableColumn (parent: GridTableColumn).
        ensureType("GridTableColumnRestrictByVisibleRows", gridTableColumnType, "restrictByVisibleRows", false, false,
                "java.lang.Boolean");

        // ContextBinding on a GRID element: pre-fills a field of a new row
        // (G9.6; moved here from the former add action in G9c2, migration V0006)
        AppConfigTypeEntity contextBindingType = ensureType("ContextBinding", dataFormElementType, "contextBindings", true, false,
                "sciens.cyrodracs.appconfig.ContextBinding");

        ensureType("ContextBindingTarget", contextBindingType, "target", false, false,
                "java.lang.String");

        ensureType("ContextBindingSource", contextBindingType, "source", false, false,
                "java.lang.String");

        // ReloadOnChangeOf on DataFormElement (collection of sibling element codes)
        ensureType("ReloadOnChangeOf", dataFormElementType, "reloadOnChangeOf", true, false,
                "java.lang.String");

        // Mandatory on DataFormElement
        ensureType("Mandatory", dataFormElementType, "mandatory", false, false,
                "java.lang.Boolean");

        // VisibilityRule on DataFormElement: an annotated kind since phase 1a-0
        // (renderables.md RN3.1; legacy place P69 A), its rows from the descriptors
        seedKindTypes("VisibilityRule");

        // Editability (F1): a stored value per element, or a rule. The seeder
        // only makes sure the types exist; Editable rows are data and come from
        // migration scripts (V0001, framework phase A1).
        ensureType("Editable", dataFormElementType, "editable", false, false,
                "java.lang.Boolean");
        AppConfigTypeEntity editabilityRuleType = ensureType("EditabilityRule", dataFormElementType,
                "editabilityRule", false, false, "sciens.cyrodracs.appconfig.EditabilityRule");
        ensureType("EditabilityExpressionRef", editabilityRuleType, "expressionRef", false, false,
                "java.lang.String");

        // Validity (FC1, validity.md VR1): one rule per element, a
        // BOOLEAN_VALUE expression; types also in migration V0016
        AppConfigTypeEntity validityRuleType = ensureType("ValidityRule", dataFormElementType,
                "validityRule", false, false, "sciens.cyrodracs.appconfig.ValidityRule");
        ensureType("ValidityExpressionRef", validityRuleType, "expressionRef", false, false,
                "java.lang.String");

        // FilterNode.expressionRef
        ensureType("FilterExpressionRef", filterNodeType, "expressionRef", false, false,
                "java.lang.String");

        // EntityProvider.filterInjectableRef
        ensureType("FilterInjectableRef", entityProviderType, "filterInjectableRef", false, false,
                "java.lang.String");

        // Expression types
        AppConfigTypeEntity expressionType = ensureType("Expression", appConfigType, "expressions", true, false,
                "sciens.cyrodracs.appconfig.Expression");

        ensureType("ExpressionType", expressionType, "type", false, true,
                "sciens.cyrodracs.appconfig.ExpressionType");

        ensureType("ExpressionBody", expressionType, "expression", false, false,
                "java.lang.String");

        ensureType("InjectableBaseClass", expressionType, "baseClass", false, true,
                "sciens.cyrodracs.appconfig.InjectableBaseClass");

        ensureType("ExpressionDescription", expressionType, "description", false, false,
                "java.lang.String");
    }

    private AppConfigTypeEntity ensureType(String code, AppConfigTypeEntity parent,
                                           String fieldName, boolean collection,
                                           boolean enumType, String javaType) {
        AppConfigTypeEntity type = typeRepo.findByCode(code).orElseGet(() -> {
            AppConfigTypeEntity t = new AppConfigTypeEntity();
            t.setCode(code);
            t.setParentType(parent);
            t.setFieldName(fieldName);
            t.setCollection(collection);
            t.setEnumType(enumType);
            t.setJavaType(javaType);
            return typeRepo.save(t);
        });
        seen.put(code, type);
        return type;
    }

    private void seedDefaultRootIfAbsent() {
        if (objectRepo.count() > 0) return;

        AppConfigTypeEntity appConfigType = typeRepo.findByCode("AppConfig")
                .orElseThrow(() -> new IllegalStateException("AppConfig type not found after seeding"));

        AppConfigObjectEntity root = new AppConfigObjectEntity();
        root.setType(appConfigType);
        root.setCode("default");
        objectRepo.save(root);
    }
}

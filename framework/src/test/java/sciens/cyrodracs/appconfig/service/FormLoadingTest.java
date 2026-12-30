package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.form.FormChecks;
import sciens.cyrodracs.form.FormContent;
import sciens.cyrodracs.form.Input;
import sciens.cyrodracs.form.Table;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.renderer.Badge;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

/**
 * Forms load with the generic loader (renderables.md RN15.7, phase 3-1): the
 * derived index equals the old builder's forms field by field on a flat
 * form, the tree shape (as V0073 will store it, converted here in memory)
 * gives the same index, and the checker's form rules (P92, RN15.3, RN15.7).
 */
@ExtendWith(MockitoExtension.class)
class FormLoadingTest {

    @Mock AppConfigObjectRepository objectRepo;
    @Mock EntityTypeRegistry entityTypes;

    AppConfigTreeBuilder builder;
    final Map<String, AppConfigTypeEntity> types = new HashMap<>();
    final List<AppConfigObjectEntity> rows = new ArrayList<>();
    long typeIds = 1;

    @BeforeEach
    void setUp() {
        builder = new AppConfigTreeBuilder(objectRepo, entityTypes, MetamodelConfiguration.frameworkRegistry());
        lenient().when(entityTypes.contains(any())).thenAnswer(a -> Set.of("CONTACT", "ADDRESS").contains(a.getArgument(0)));
        lenient().when(entityTypes.modelPackage()).thenReturn("demo.model");
        lenient().when(objectRepo.findAll(any(Sort.class))).thenAnswer(a -> List.copyOf(rows));
    }

    // ---- rows ----

    AppConfigObjectEntity row(long id, Long parent, String type, String code, String enumValue, Integer position) {
        AppConfigObjectEntity e = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(e, "id", id);
        e.setType(types.computeIfAbsent(type, c -> {
            AppConfigTypeEntity t = new AppConfigTypeEntity();
            ReflectionTestUtils.setField(t, "id", typeIds++);
            t.setCode(c);
            return t;
        }));
        e.setCode(code);
        e.setEnumValue(enumValue);
        e.setPosition(position);
        if (parent != null) e.setParentObject(byId(parent));
        rows.add(e);
        return e;
    }

    AppConfigObjectEntity row(long id, Long parent, String type, String code) {
        return row(id, parent, type, code, null, null);
    }

    AppConfigObjectEntity byId(long id) {
        return rows.stream().filter(r -> r.getId() == id).findFirst().orElseThrow();
    }

    /**
     * A flat contact form as the demo stores it: four Inputs (every kind of
     * property, rules, reload entries, a display element) and two GRIDs (row
     * form, provider, columns with and without positions, allowAdd, a rule).
     */
    void flatContactForm() {
        row(1, null, "AppConfig", "default");
        row(2, 1L, "DataForm", "contactForm", null, 1);
        row(3, 2L, "DataFormEntityType", "contactForm_entity", "CONTACT", null);
        row(4, 2L, "DataFormLabel", "Contact");
        // Input kind: a radio group with a rule and a validity rule
        row(10, 2L, "DataFormElement", "kind", null, 1);
        row(11, 10L, "DataFormElementType", "kind_type", "RADIO_GROUP", null);
        row(12, 10L, "DataBinding", "kind");
        row(13, 10L, "Mandatory", "true");
        row(14, 10L, "Editable", "true");
        row(15, 10L, "VisibilityRule", "kind_visibility");
        row(16, 15L, "VisibilityExpressionRef", "isPerson");
        row(17, 10L, "ValidityRule", "kind_validity");
        row(18, 17L, "ValidityExpressionRef", "kindValid");
        // Input nationality: a select with provider, renderer, two reload entries, an editability rule
        row(20, 2L, "DataFormElement", "nationality", null, 2);
        row(21, 20L, "DataFormElementType", "nationality_type", "ENTITY_SELECT", null);
        row(22, 20L, "DataBinding", "nationality");
        row(23, 20L, "Editable", "false");
        row(24, 20L, "EntityProviderRef", "allCountries");
        row(25, 20L, "EntityRendererRef", "countryCaption");
        row(26, 20L, "ReloadOnChangeOf", "kind", null, 1);
        row(27, 20L, "ReloadOnChangeOf", "addresses", null, 2);
        row(28, 20L, "EditabilityRule", "nationality_editability");
        row(29, 28L, "EditabilityExpressionRef", "canEdit");
        // Input note: a display element with a tone, no Mandatory row
        row(30, 2L, "DataFormElement", "note", null, 3);
        row(31, 30L, "DataFormElementType", "note_type", "ALERT", null);
        row(32, 30L, "DataBinding", "note");
        row(33, 30L, "Editable", "false");
        row(34, 30L, "DisplayTone", "note_tone", "WARNING", null);
        // GRID addresses: row form, provider, editable, reload, a rule, three columns
        row(40, 2L, "DataFormElement", "addresses", null, 4);
        row(41, 40L, "DataFormElementType", "addresses_type", "GRID", null);
        row(42, 40L, "Editable", "true");
        row(43, 40L, "GridDataFormRef", "addressForm");
        row(44, 40L, "ParentReference", "contact");
        row(45, 40L, "EntityProviderRef", "allAddresses");
        row(46, 40L, "ReloadOnChangeOf", "kind", null, 1);
        row(47, 40L, "VisibilityRule", "addresses_visibility");
        row(48, 47L, "VisibilityExpressionRef", "isPerson");
        row(50, 40L, "GridTableColumn", "col_street", null, 1);
        row(51, 50L, "GridTableColumnKey", "street");
        row(52, 50L, "GridTableColumnHeader", "Street");
        row(53, 40L, "GridTableColumn", "col_country", null, 2);
        row(54, 53L, "GridTableColumnKey", "country");
        row(55, 53L, "GridTableColumnRendererRef", "countryCaption");
        row(56, 53L, "GridTableColumnRestrictByVisibleRows", "false");
        // a column a test configuration wrote without a position: no MISSING_POSITION in a flat form
        row(57, 40L, "GridTableColumn", "col_city", null, null);
        row(58, 57L, "GridTableColumnKey", "city");
        // GRID members: the form as its own row form, no provider, no "+"
        row(60, 2L, "DataFormElement", "members", null, 5);
        row(61, 60L, "DataFormElementType", "members_type", "GRID", null);
        row(62, 60L, "Editable", "false");
        row(63, 60L, "GridDataFormRef", "contactForm");
        row(64, 60L, "GridAllowAdd", "false");
        row(65, 60L, "ParentReference", "partOf");
        row(66, 60L, "GridTableColumn", "col_name", null, 1);
        row(67, 66L, "GridTableColumnKey", "name");
        // an element a script wrote without a position: read behind the others, as before
        row(70, 2L, "DataFormElement", "email", null, null);
        row(71, 70L, "DataFormElementType", "email_type", "INPUT_EMAIL", null);
        row(72, 70L, "Editable", "true");
    }

    /**
     * The same rows in the tree shape, as V0073 is to store them (RN15.6): a
     * content slot under the form, every element under it with its position
     * (numbered per form), a GRID as a {@code Table} without its type row and
     * with its retyped Editable/EntityProviderRef/ReloadOnChangeOf rows.
     */
    void convertToTree() {
        AppConfigObjectEntity form = byId(2);
        row(900, 2L, "FormContent", "contactForm_content");
        AppConfigObjectEntity content = byId(900);
        int position = 0;
        List<AppConfigObjectEntity> elements = rows.stream()
                .filter(r -> r.getType().getCode().equals("DataFormElement") && form.getId().equals(r.getParentObjectId()))
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList();
        for (AppConfigObjectEntity element : elements) {
            element.setParentObject(content);
            element.setPosition(++position);
            boolean grid = rows.stream().anyMatch(r -> element.getId().equals(r.getParentObjectId())
                    && r.getType().getCode().equals("DataFormElementType") && "GRID".equals(r.getEnumValue()));
            if (!grid) continue;
            element.setType(type("Table"));
            for (AppConfigObjectEntity child : List.copyOf(rows)) {
                if (!element.getId().equals(child.getParentObjectId())) continue;
                switch (child.getType().getCode()) {
                    case "DataFormElementType" -> rows.remove(child);
                    case "Editable" -> child.setType(type("TableEditable"));
                    case "EntityProviderRef" -> child.setType(type("TableEntityProviderRef"));
                    case "ReloadOnChangeOf" -> child.setType(type("TableReloadOnChangeOf"));
                    default -> { }
                }
            }
        }
        // V0073 numbers the columns too where a position is missing
        rows.stream().filter(r -> r.getType().getCode().equals("GridTableColumn") && r.getPosition() == null)
                .forEach(r -> r.setPosition(99));
    }

    AppConfigTypeEntity type(String code) {
        return types.computeIfAbsent(code, c -> {
            AppConfigTypeEntity t = new AppConfigTypeEntity();
            ReflectionTestUtils.setField(t, "id", typeIds++);
            t.setCode(c);
            return t;
        });
    }

    // ---- a field-by-field dump of forms (old = new, RN15.12) ----

    static String dump(Map<String, DataForm> forms) {
        StringBuilder out = new StringBuilder();
        for (DataForm form : forms.values()) {
            String f = "form " + form.getCode();
            out.append(f).append(" id=").append(form.getId()).append(" entity=").append(form.getEntity())
                    .append('/').append(form.getEntityNodeId()).append(" label=").append(form.getLabel())
                    .append('/').append(form.getLabelNodeId()).append('\n');
            for (var e : form.getElements().entrySet()) dumpObject(out, f + "." + e.getKey(), e.getValue());
        }
        return out.toString();
    }

    private static void dumpObject(StringBuilder out, String path, Object value) {
        // the one known difference: the old builder left a rule's negate null, the kind's default is false
        // (not in the GraphQL schema; forms take only the expression form, RN3.4)
        if (value == null && path.endsWith("visibilityRule.negate")) value = Boolean.FALSE;
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof Enum<?>) {
            out.append(path).append('=').append(value).append('\n');
        } else if (value instanceof List<?> list) {
            out.append(path).append(".size=").append(list.size()).append('\n');
            for (int i = 0; i < list.size(); i++) dumpObject(out, path + "[" + i + "]", list.get(i));
        } else {
            for (Class<?> c = value.getClass(); c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    try {
                        dumpObject(out, path + "." + field.getName(), field.get(value));
                    } catch (IllegalAccessException ex) {
                        throw new IllegalStateException(ex);
                    }
                }
            }
        }
    }

    // ---- tests ----

    @Test
    void aFlatFormLoadsAsTheOldBuilderBuiltIt() {
        flatContactForm();
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        Map<String, DataForm> old = builder.buildFormsWithOldBuilder();
        assertEquals(dump(old), dump(result.config().getDataForms()));
        DataForm form = result.config().getDataForms().get("contactForm");
        assertEquals(List.of("kind", "nationality", "note", "addresses", "members", "email"),
                List.copyOf(form.getElements().keySet()));
        assertEquals(DataFormElementType.GRID, form.getElements().get("addresses").getType());
        assertEquals(41L, form.getElements().get("addresses").getTypeNodeId(), "the GRID row stays editable by id");
        assertEquals(List.of(), form.getFlatShapeIssues());
        // the derived index is made from the tree: a content slot that is not stored
        FormContent content = form.getContent();
        assertNull(content.getId());
        assertEquals("contactForm_content", content.getCode());
        assertInstanceOf(Input.class, content.getChildren().get(0));
        assertInstanceOf(Table.class, content.getChildren().get(3));
        assertEquals(3, ((Table) content.getChildren().get(3)).getTableColumns().size());
    }

    @Test
    void theTreeShapeGivesTheSameDerivedIndex() {
        flatContactForm();
        String flat = dump(builder.build().config().getDataForms());
        convertToTree();
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        assertEquals(900L, form.getContent().getId());
        // the only difference: a Table has no GRID type row any more
        String expected = flat.replace("form contactForm.addresses.typeNodeId=41", "form contactForm.addresses.typeNodeId=null")
                .replace("form contactForm.members.typeNodeId=61", "form contactForm.members.typeNodeId=null");
        assertEquals(expected, dump(result.config().getDataForms()));
        assertEquals(List.of(), FormChecks.check(form));
    }

    /**
     * {@code dataForms.tree} (RN15.9, phase 3-3): the form as one JSON tree in
     * the shape of the descriptors, with node ids and {@code "v": 1}; a row
     * form by its code; the checker's options and binding problem on an
     * Input. A flat form gives the same tree apart from the content slot's
     * id (it is not stored).
     */
    @Test
    @SuppressWarnings("unchecked")
    void theFormTravelsAsOneJsonTree() {
        flatContactForm();
        Map<String, Object> flat = builder.build().config().getDataForms().get("contactForm").getTree();
        convertToTree();
        DataForm form = builder.build().config().getDataForms().get("contactForm");
        form.getElements().get("kind").setOptions(List.of("PERSON", "ORGANISATION"));
        form.getElements().get("email").setBindingProblem("no binding");
        Map<String, Object> tree = form.getTree();

        assertEquals(1, tree.get("v"));
        assertEquals("DataForm", tree.get("kind"));
        assertEquals(2L, tree.get("id"));
        assertEquals("contactForm", tree.get("code"));
        assertEquals("CONTACT", tree.get("entity"));
        assertEquals("Contact", tree.get("label"));
        assertEquals(Map.of("entity", 3L, "label", 4L), tree.get("ids"));
        assertFalse(tree.containsKey("title"), "the title slot is empty (P104 A)");
        Map<String, Object> content = (Map<String, Object>) tree.get("content");
        assertEquals("FormContent", content.get("kind"));
        assertEquals(900L, content.get("id"));
        assertEquals("contactForm_content", content.get("code"));
        assertFalse(content.containsKey("layout"), "the default FormLayout is not stored");
        List<Map<String, Object>> children = (List<Map<String, Object>>) content.get("children");
        assertEquals(List.of("kind", "nationality", "note", "addresses", "members", "email"),
                children.stream().map(c -> c.get("code")).toList());
        assertEquals(List.of("DataFormElement", "DataFormElement", "DataFormElement", "Table", "Table", "DataFormElement"),
                children.stream().map(c -> c.get("kind")).toList());

        Map<String, Object> kind = children.get(0);
        assertEquals(10L, kind.get("id"));
        assertEquals("RADIO_GROUP", kind.get("editor"));
        assertEquals("kind", kind.get("binding"));
        assertEquals(true, kind.get("mandatory"));
        assertEquals(true, kind.get("editable"));
        assertEquals(Map.of("editor", 11L, "binding", 12L, "mandatory", 13L, "editable", 14L), kind.get("ids"));
        assertEquals(Map.of("kind", "VisibilityRule", "id", 15L, "code", "kind_visibility",
                "expressionRef", "isPerson", "negate", false, "ids", Map.of("expressionRef", 16L)),
                kind.get("visibilityRule"));
        assertEquals("kindValid", ((Map<String, Object>) kind.get("validityRule")).get("expressionRef"));
        assertEquals(List.of("PERSON", "ORGANISATION"), kind.get("options"));
        assertFalse(kind.containsKey("bindingProblem"));

        Map<String, Object> nationality = children.get(1);
        assertEquals(List.of("kind", "addresses"), nationality.get("reloadOnChangeOf"));
        assertEquals(false, nationality.get("mandatory"), "no row: the default");
        assertFalse(((Map<String, Object>) nationality.get("ids")).containsKey("mandatory"), "not stored");
        assertEquals("canEdit", ((Map<String, Object>) nationality.get("editabilityRule")).get("expressionRef"));
        assertFalse(nationality.containsKey("options"), "no options: left out");
        assertEquals("WARNING", children.get(2).get("tone"));

        Map<String, Object> addresses = children.get(3);
        assertEquals(40L, addresses.get("id"));
        assertFalse(addresses.containsKey("editor"), "a Table has no editor (no GRID)");
        assertEquals("allAddresses", addresses.get("entityProviderRef"));
        assertEquals(true, addresses.get("editable"));
        assertEquals("addressForm", addresses.get("dataFormRef"));
        assertEquals(true, addresses.get("allowAdd"), "no row: the default");
        assertEquals("contact", addresses.get("parentReference"));
        assertEquals(List.of("kind"), addresses.get("reloadOnChangeOf"));
        assertEquals(Map.of("entityProviderRef", 45L, "editable", 42L, "dataFormRef", 43L, "parentReference", 44L),
                addresses.get("ids"));
        List<Map<String, Object>> columns = (List<Map<String, Object>>) addresses.get("tableColumns");
        assertEquals(List.of("col_street", "col_country", "col_city"), columns.stream().map(c -> c.get("code")).toList());
        assertEquals("TableColumn", columns.get(0).get("kind"));
        assertEquals("street", columns.get(0).get("key"));
        assertEquals("Street", columns.get(0).get("header"));
        assertEquals("countryCaption", columns.get(1).get("entityRendererRef"));
        assertEquals(false, columns.get(1).get("restrictByVisibleRows"));

        Map<String, Object> members = children.get(4);
        assertEquals("contactForm", members.get("dataFormRef"), "a row form is named, never inlined");
        assertEquals(false, members.get("allowAdd"));
        assertEquals(List.of("col_name"), ((List<Map<String, Object>>) members.get("tableColumns")).stream()
                .map(c -> c.get("code")).toList());
        assertEquals("no binding", children.get(5).get("bindingProblem"));

        // the flat shape gives the same tree, without the slot's id and without the checker's values set above
        Map<String, Object> flatContent = new LinkedHashMap<>((Map<String, Object>) flat.get("content"));
        assertNull(flatContent.remove("id"));
        Map<String, Object> treeContent = new LinkedHashMap<>(content);
        treeContent.remove("id");
        List<Map<String, Object>> plain = new ArrayList<>();
        for (Map<String, Object> c : children) {
            Map<String, Object> copy = new LinkedHashMap<>(c);
            copy.remove("options");
            copy.remove("bindingProblem");
            plain.add(copy);
        }
        treeContent.put("children", plain);
        assertEquals(treeContent, flatContent);
    }

    @Test
    void aFlatFormKeepsTheOldLeniencyAsWarnings() {
        flatContactForm();
        // a GRID row on a text field, an unreadable Boolean: the old builder took or ignored them
        row(80, 70L, "GridAllowAdd", "false");
        row(81, 10L, "Mandatory", "yes");
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues(), "no build problem: a change the old builder accepted is accepted");
        DataForm form = result.config().getDataForms().get("contactForm");
        assertEquals(List.of("INVALID_VALUE", "UNKNOWN_CHILD"),
                form.getFlatShapeIssues().stream().map(ConfigIssue::code).sorted().toList());
        assertFalse(form.getElements().get("kind").isMandatory(), "'yes' is not true, as before");
    }

    @Test
    void aDuplicateElementCodeIsReportedAsBefore() {
        flatContactForm();
        row(90, 2L, "DataFormElement", "note", null, 9);
        row(91, 90L, "DataFormElementType", "note_type", "INPUT_STRING", null);
        List<ConfigIssue> issues = builder.build().issues();
        assertEquals(1, issues.size());
        assertEquals("DUPLICATE_CODE", issues.get(0).code());
        assertEquals("Two element of form 'contactForm's have the code 'note'; row 90 hides the earlier one",
                issues.get(0).message());
        assertEquals(DataFormElementType.INPUT_STRING,
                builder.build().config().getDataForms().get("contactForm").getElements().get("note").getType());
    }

    @Test
    void aFieldOutsideTheContentSlotIsLeftOutAndReported() {
        flatContactForm();
        convertToTree();
        row(95, 2L, "DataFormElement", "stray", null, 7);
        row(96, 95L, "DataFormElementType", "stray_type", "INPUT_STRING", null);
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues(), "no UNKNOWN_CHILD: the checker names it");
        assertFalse(result.config().getDataForms().get("contactForm").getElements().containsKey("stray"));
        List<ConfigIssue> checks = FormChecks.fieldsOutsideContent(rows, r -> r.getType().getCode());
        assertEquals(List.of("FIELD_OUTSIDE_CONTENT"), checks.stream().map(ConfigIssue::code).toList());
        assertEquals(95L, checks.get(0).nodeId());
        // a flat form is no such case: its elements are its content
        rows.removeIf(r -> r.getId() == 900L);
        assertEquals(List.of(), FormChecks.fieldsOutsideContent(rows, r -> r.getType().getCode()));
    }

    @Test
    void codesAndKindsNotDrawnInATreeForm() {
        flatContactForm();
        convertToTree();
        // a column code twice in one table; the same code in another table is fine
        row(97, 60L, "GridTableColumn", "col_name", null, 2);
        row(98, 40L, "GridTableColumn", "col_name", null, 4);
        // a Badge with a rule in the content slot, coded like an Input
        row(100, 900L, "Badge", "kind", null, 10);
        row(101, 100L, "BadgePath", "kind");
        row(102, 100L, "VisibilityRule", "kind_badge_visibility");
        row(103, 102L, "VisibilityRulePath", "kind");
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        assertFalse(form.getElements().containsKey("col_name"));
        assertEquals("kind", form.getElements().get("kind").getCode());
        assertInstanceOf(Badge.class, form.getContent().getChildren().get(form.getContent().getChildren().size() - 1));
        Map<String, List<Long>> byCode = FormChecks.check(form).stream().collect(Collectors.groupingBy(
                ConfigIssue::code, LinkedHashMap::new, Collectors.mapping(ConfigIssue::nodeId, Collectors.toList())));
        // since phase 3-6 a form draws the Badge (NOT_DRAWN_IN_FORM is empty); it is answered by its code
        assertEquals(Map.of("DUPLICATE_CODE", List.of(97L, 100L)), byCode);
    }

    /**
     * Phase 3-6 (renderables.md RN10, RN15.4, RN3.4): a Group that holds an
     * Input is a container (its fields carry its rule), display pieces are
     * answered by their code with the reload entries their paths give, a
     * path rule on an Input adds its reload entry by itself, and a field
     * where the form view draws none is reported.
     */
    @Test
    void containersDisplayPiecesAndPathRulesInATreeForm() {
        flatContactForm();
        convertToTree();
        // a Group with a path rule holding an Input and a Badge
        row(200, 900L, "Group", "organisation", null, 10);
        row(201, 200L, "VisibilityRule", "organisation_visibility");
        row(202, 201L, "VisibilityRulePath", "kind");
        row(203, 200L, "GroupContent", "organisation_content");
        row(210, 203L, "DataFormElement", "website", null, 1);
        row(211, 210L, "DataFormElementType", "website_type", "INPUT_STRING", null);
        row(212, 210L, "DataBinding", "website");
        row(213, 210L, "Editable", "true");
        row(220, 203L, "Badge", "since", null, 2);
        row(221, 220L, "BadgePath", "foundedYear");
        // a display piece in the content slot reading kind
        row(240, 900L, "Badge", "kindBadge", null, 11);
        row(241, 240L, "BadgePath", "kind");
        // an Alert holding an Input: never drawn
        row(230, 900L, "Alert", "warn", null, 12);
        row(231, 230L, "AlertContent", "warn_content");
        row(232, 231L, "DataFormElement", "stray", null, 1);
        row(233, 232L, "DataFormElementType", "stray_type", "INPUT_STRING", null);
        // a path rule on the Input nationality
        row(250, 20L, "VisibilityRule", "nationality_visibility");
        row(251, 250L, "VisibilityRulePath", "note.length");

        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        DataFormElement website = form.getElements().get("website");
        assertNotNull(website, "an Input in a Group is a field of the form");
        assertEquals(List.of("kind"), website.getContainerRules().stream()
                .map(sciens.cyrodracs.appconfig.VisibilityRule::getPath).toList());
        assertFalse(form.getElements().containsKey("stray"), "an Input in an Alert is not drawn");
        assertEquals(List.of("kind", "addresses", "note"), form.getElements().get("nationality").getReloadOnChangeOf());
        assertEquals(List.of("note"), form.getElements().get("nationality").getAutoReloadOnChangeOf());

        assertEquals(List.of("organisation", "since", "kindBadge", "warn"), List.copyOf(form.getPieces().keySet()));
        assertTrue(form.getPieces().get("organisation").holdsFields());
        assertEquals(List.of("kind"), form.getPieces().get("organisation").reloadOnChangeOf());
        assertFalse(form.getPieces().get("since").holdsFields());
        assertEquals(List.of(), form.getPieces().get("since").reloadOnChangeOf());
        assertEquals(List.of("kind"), form.getPieces().get("kindBadge").reloadOnChangeOf());
        assertFalse(form.getPieces().get("warn").holdsFields(), "an Alert is drawn as one piece");

        List<ConfigIssue> checks = FormChecks.check(form);
        assertEquals(List.of("FIELD_OUTSIDE_CONTENT 232"), checks.stream()
                .map(i -> i.code() + " " + i.nodeId()).toList());

        Map<String, Object> tree = form.getTree();
        String json = tree.toString();
        assertTrue(json.contains("holdsFields=true"), json);
        assertTrue(json.contains("autoReloadOnChangeOf=[note]"), json);
        assertTrue(json.contains("autoReloadOnChangeOf=[kind]"), json);
    }

    @Test
    void theOldBuilderIsStillThere() {
        flatContactForm();
        AppConfig config = builder.buildTree();
        DataFormElement members = config.getDataForms().get("contactForm").getElements().get("members");
        DataFormElement oldMembers = builder.buildFormsWithOldBuilder().get("contactForm").getElements().get("members");
        assertFalse(members.isAllowAdd());
        assertFalse(oldMembers.isAllowAdd());
        assertEquals("contactForm", members.getDataFormRef());
    }

    /** RN15.2 (phase 3-2): in a tree form a table is a Table; an Input with the editor GRID is reported. */
    @Test
    void anInputWithTheEditorGridIsReportedInATreeForm() {
        flatContactForm();
        convertToTree();
        row(99, 900L, "DataFormElement", "oldGrid", null, 9);
        row(100, 99L, "DataFormElementType", "oldGrid_type", "GRID", null);
        AppConfigTreeBuilder.BuildResult result = builder.build();
        DataForm form = result.config().getDataForms().get("contactForm");
        List<ConfigIssue> checks = FormChecks.check(form);
        assertEquals(List.of("GRID_ON_INPUT"), checks.stream().map(ConfigIssue::code).toList());
        assertEquals(100L, checks.get(0).nodeId());
        assertTrue(checks.get(0).message().contains("Input 'oldGrid'"), checks.get(0).message());
        // a flat form reads a GRID element as a Table: nothing to report
        rows.clear();
        flatContactForm();
        assertEquals(List.of(), FormChecks.check(builder.build().config().getDataForms().get("contactForm")));
    }

    /**
     * Phase 3-7 (renderables.md RN10, RN15.16 "3-7 built"; P97 A, P141 A):
     * the actions slot is filled from the flags (Save on, Delete off by
     * default; nothing stored), a stored Action stands where fields may
     * stand and is kept beside the derived index, not in it; the checker
     * reports an Action where the form view draws none, an Action coded like
     * an Input, and a code of the form's own actions.
     */
    @Test
    @SuppressWarnings("unchecked")
    void actionsFromTheFlagsAndStoredActions() {
        flatContactForm();
        convertToTree();
        DataForm before = builder.build().config().getDataForms().get("contactForm");
        assertEquals(true, before.getSave(), "Save is on by default");
        assertEquals(false, before.getDelete(), "Delete is off by default");
        Map<String, Object> slot = (Map<String, Object>) before.getTree().get("actions");
        assertEquals("FormActions", slot.get("kind"));
        assertEquals("contactForm_actions", slot.get("code"));
        assertEquals(List.of(Map.of("kind", "Action", "code", "contactForm_save", "type", "SAVE", "style", "PRIMARY")),
                slot.get("children"));

        // the flags: Save off, Delete on
        row(300, 2L, "DataFormSave", "false");
        row(301, 2L, "DataFormDelete", "true");
        // a stored Action in a Box in the content slot, one in an Alert, one coded like an Input, one like the Delete
        row(310, 900L, "Box", "buttons", null, 20);
        row(311, 310L, "Action", "saveAgain", null, 1);
        row(312, 311L, "ActionType", "saveAgain_type", "SAVE", null);
        row(313, 311L, "ActionLabel", "Save and stay");
        row(320, 900L, "Alert", "warn", null, 21);
        row(321, 320L, "AlertContent", "warn_content");
        row(322, 321L, "Action", "strayAction", null, 1);
        row(323, 322L, "ActionType", "strayAction_type", "DELETE", null);
        row(330, 900L, "Action", "kind", null, 22);
        row(331, 330L, "ActionType", "kind_type", "SAVE", null);
        row(340, 900L, "Action", "contactForm_delete", null, 23);
        row(341, 340L, "ActionType", "x_type", "DELETE", null);
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        assertEquals(false, form.getSave());
        assertEquals(301L, form.getDeleteNodeId());
        assertEquals(List.of("contactForm_delete"), sciens.cyrodracs.form.FrameworkActions.of(form).stream()
                .map(sciens.cyrodracs.form.Action::getCode).toList());
        assertEquals(List.of("saveAgain", "kind", "contactForm_delete"), List.copyOf(form.getStoredActions().keySet()));
        sciens.cyrodracs.form.Action saveAgain = form.getStoredActions().get("saveAgain");
        assertEquals(sciens.cyrodracs.form.ActionType.SAVE, saveAgain.getType());
        assertEquals("Save and stay", saveAgain.getLabel());
        assertEquals(sciens.cyrodracs.form.ActionStyle.PRIMARY, saveAgain.styleOrDefault());
        assertEquals(312L, saveAgain.getTypeNodeId());
        assertFalse(form.getElements().containsKey("saveAgain"), "an Action is no field");
        assertEquals("kind", form.getElements().get("kind").getCode(), "the Input keeps its code");
        assertTrue(form.getPieces().get("buttons").holdsFields(), "a Box with an Action is drawn by the form view");
        assertFalse(form.getPieces().containsKey("saveAgain"), "the evaluation does not answer an Action");

        Map<String, List<Long>> byCode = FormChecks.check(form).stream().collect(Collectors.groupingBy(
                ConfigIssue::code, LinkedHashMap::new, Collectors.mapping(ConfigIssue::nodeId, Collectors.toList())));
        assertEquals(Map.of("DUPLICATE_CODE", List.of(330L, 340L), "FIELD_OUTSIDE_CONTENT", List.of(322L)), byCode);

        Map<String, Object> tree = form.getTree();
        assertEquals(false, tree.get("save"));
        assertEquals(true, tree.get("delete"));
        Map<String, Object> filled = (Map<String, Object>) tree.get("actions");
        assertEquals(List.of(Map.of("kind", "Action", "code", "contactForm_delete", "type", "DELETE",
                "style", "DESTRUCTIVE")), filled.get("children"));
        String json = tree.toString();
        assertTrue(json.contains("label=Save and stay"), json);
    }

    /**
     * Phase 3-8 (renderables.md RN2.8, RN15.16 "3-8 built"; P18 A, P32 A): a
     * Table's slots actions and rowActions are filled from its flags (Add,
     * Edit, Delete; only for an editable table) with the stored extra Actions
     * after them; its stored title, empty and footer are answered pieces
     * (Boxes coded as the slots); the checker reports a field in a slot, a
     * piece that is no Action in an action slot, an Action whose type the
     * place does not run and codes taken twice.
     */
    @Test
    @SuppressWarnings("unchecked")
    void tableSlotsFromTheFlagsAndStoredExtras() {
        flatContactForm();
        convertToTree();
        DataForm before = builder.build().config().getDataForms().get("contactForm");
        Map<String, Object> addresses = tableNode(before.getTree(), "addresses");
        assertEquals(List.of(Map.of("kind", "Action", "code", "addresses_add", "type", "ADD", "style", "NORMAL")),
                ((Map<String, Object>) addresses.get("actions")).get("children"), "editable with a row form: Add");
        assertEquals(List.of("addresses_edit", "addresses_delete"), codes(addresses.get("rowActions")));
        assertEquals("TableRowActions", ((Map<String, Object>) addresses.get("rowActions")).get("kind"));
        Map<String, Object> members = tableNode(before.getTree(), "members");
        assertEquals(List.of(), codes(members.get("actions")), "a read-only table has no framework actions");
        assertEquals(List.of(), codes(members.get("rowActions")));
        assertTrue(before.getElements().get("addresses").allowsDelete());

        // flags off: no Edit, no Delete; the slots of addresses
        row(400, 40L, "TableAllowEdit", "false");
        row(401, 40L, "TableAllowDelete", "false");
        row(410, 40L, "TableTitle", "addresses_title");
        row(411, 410L, "Field", "addressesName", null, 1);
        row(412, 411L, "FieldPath", "name");
        row(420, 40L, "TableActions", "addresses_actions");
        row(421, 420L, "Action", "addAddress", null, 1);
        row(422, 421L, "ActionType", "addAddress_type", "ADD", null);
        row(423, 421L, "ActionLabel", "Add an address");
        row(424, 420L, "Action", "wrongSave", null, 2);
        row(425, 424L, "ActionType", "wrongSave_type", "SAVE", null);
        row(426, 420L, "Literal", "strayWords", null, 3);
        row(427, 426L, "LiteralValue", "words");
        row(430, 40L, "TableEmpty", "addresses_empty");
        row(431, 430L, "Literal", "noAddresses", null, 1);
        row(432, 431L, "LiteralValue", "No addresses yet");
        row(440, 40L, "TableFooter", "addresses_footer");
        row(441, 440L, "Literal", "footerWords", null, 1);
        row(442, 441L, "LiteralValue", "Addresses of this contact");
        row(443, 440L, "DataFormElement", "strayInput", null, 2);
        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        assertFalse(form.getElements().get("addresses").allowsDelete());
        assertFalse(form.getElements().get("addresses").allowsEdit());
        Map<String, Object> table = tableNode(form.getTree(), "addresses");
        assertEquals(List.of("addresses_add", "addAddress", "wrongSave", "strayWords"), codes(table.get("actions")),
                "the framework's Add first, then the stored children");
        assertEquals(420, ((Number) ((Map<String, Object>) table.get("actions")).get("id")).intValue());
        assertEquals(List.of(), codes(table.get("rowActions")), "Edit and Delete off");
        assertEquals("addresses_title", ((Map<String, Object>) table.get("title")).get("code"));
        assertEquals(List.of("addresses_title", "addresses_empty", "addresses_footer"), form.getPieces().keySet()
                .stream().filter(k -> k.startsWith("addresses_")).toList(), "the slots are answered by their codes");
        assertEquals(List.of("footerWords"), ((sciens.cyrodracs.renderer.Box) form.getPieces().get("addresses_footer")
                .piece()).getChildren().stream().map(sciens.cyrodracs.renderer.IPiece::getCode).toList(),
                "a field in a slot is left out");

        Map<String, List<Long>> byCode = FormChecks.check(form).stream().collect(Collectors.groupingBy(
                ConfigIssue::code, LinkedHashMap::new, Collectors.mapping(ConfigIssue::nodeId, Collectors.toList())));
        assertEquals(Map.of("FIELD_OUTSIDE_CONTENT", List.of(443L), "NOT_DRAWN_YET", List.of(426L),
                "ACTION_NOT_HERE", List.of(425L)), byCode);

        // a stored Action coded like the framework's Add, the title coded like an Input
        row(450, 420L, "Action", "addresses_add", null, 4);
        row(451, 450L, "ActionType", "x_type", "ADD", null);
        result = builder.build();
        form = result.config().getDataForms().get("contactForm");
        List<Long> duplicates = FormChecks.check(form).stream().filter(i -> i.code().equals("DUPLICATE_CODE"))
                .map(ConfigIssue::nodeId).toList();
        assertTrue(duplicates.contains(450L), duplicates.toString());
    }

    /**
     * 0.9.0 (decision REL-fixes2 A): the form's stored title slot is an
     * answered piece like a Table's title, a Box coded as the slot with its
     * pieces (a field left out); its paths give reload entries, carried on the
     * tree's title node; no title stored, no piece.
     */
    @Test
    @SuppressWarnings("unchecked")
    void formTitleIsAnAnsweredPiece() {
        flatContactForm();
        convertToTree();
        DataForm before = builder.build().config().getDataForms().get("contactForm");
        assertFalse(before.getPieces().containsKey("contactForm_title"), "no title stored");

        row(460, 2L, "FormTitle", "contactForm_title");
        row(461, 460L, "Literal", "titleWords", null, 1);
        row(462, 461L, "LiteralValue", "Contact of ");
        row(463, 460L, "Field", "titleKind", null, 2);
        row(464, 463L, "FieldPath", "kind");
        row(465, 460L, "DataFormElement", "strayTitleInput", null, 3);
        DataForm form = builder.build().config().getDataForms().get("contactForm");
        sciens.cyrodracs.renderer.Box title = (sciens.cyrodracs.renderer.Box) form.getPieces().get("contactForm_title").piece();
        assertEquals(List.of("titleWords", "titleKind"),
                title.getChildren().stream().map(sciens.cyrodracs.renderer.IPiece::getCode).toList(),
                "a field in the title is left out");
        assertEquals(List.of("kind"), form.getPieces().get("contactForm_title").autoReloadOnChangeOf());
        Map<String, Object> node = (Map<String, Object>) form.getTree().get("title");
        assertEquals("contactForm_title", node.get("code"));
        assertEquals(List.of("kind"), node.get("autoReloadOnChangeOf"));
    }

    /**
     * Phase 3-9 (renderables.md RN2.8, RN15.16 "3-9 built"; P17 A, P134 A,
     * FD40 A): a Tabs holds Tabs, each with a plain label and a content slot
     * where fields are drawn; Tabs and Tab are containers the form view draws
     * itself (always, also without fields), their rules carried by the fields
     * inside; a Tab outside a Tabs is left out and reported; the form's height
     * setting travels in the tree.
     */
    @Test
    @SuppressWarnings("unchecked")
    void tabsInATreeForm() {
        flatContactForm();
        convertToTree();
        row(560, 2L, "DataFormHeight", "contactForm_height", "fillWindow", null);
        row(500, 900L, "Tabs", "contactForm_tabs", null, 20);
        row(510, 500L, "Tab", "tabDetails", null, 1);
        row(511, 510L, "TabLabel", "Details");
        row(512, 510L, "TabContent", "tabDetails_content");
        byId(30).setParentObject(byId(512));
        row(513, 510L, "VisibilityRule", "tabDetails_visibility");
        row(514, 513L, "VisibilityRulePath", "kind");
        row(520, 500L, "Tab", "tabAddresses", null, 2);
        row(522, 520L, "TabContent", "tabAddresses_content");
        byId(40).setParentObject(byId(522));
        row(530, 500L, "Tab", "tabInfo", null, 3);
        row(532, 530L, "TabContent", "tabInfo_content");
        row(533, 532L, "Badge", "infoBadge", null, 1);
        row(534, 533L, "BadgePath", "kind");
        // a Tab outside a Tabs, holding an Input: never drawn
        row(540, 900L, "Tab", "strayTab", null, 21);
        row(541, 540L, "TabContent", "strayTab_content");
        row(545, 541L, "DataFormElement", "strayInput", null, 1);
        row(546, 545L, "DataFormElementType", "strayInput_type", "INPUT_STRING", null);

        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        assertEquals(sciens.cyrodracs.form.FormHeight.fillWindow, form.getHeight());
        assertEquals(List.of("kind", "nationality", "members", "email", "note", "addresses"),
                List.copyOf(form.getElements().keySet()), "the fields of the tabs, in tree order; not the stray Input");
        assertEquals(List.of("kind"), form.getElements().get("note").getContainerRules().stream()
                .map(sciens.cyrodracs.appconfig.VisibilityRule::getPath).toList(), "the Tab's rule");
        assertEquals(List.of("contactForm_tabs", "tabDetails", "tabAddresses", "tabInfo", "infoBadge"),
                List.copyOf(form.getPieces().keySet()));
        assertTrue(form.getPieces().get("contactForm_tabs").holdsFields());
        assertTrue(form.getPieces().get("tabDetails").holdsFields());
        assertTrue(form.getPieces().get("tabInfo").holdsFields(), "a Tab is drawn by the form view without fields too");
        assertFalse(form.getPieces().get("infoBadge").holdsFields());
        assertEquals(List.of("kind"), form.getPieces().get("tabDetails").reloadOnChangeOf());

        Map<String, List<Long>> byCode = FormChecks.check(form).stream().collect(Collectors.groupingBy(
                ConfigIssue::code, LinkedHashMap::new, Collectors.mapping(ConfigIssue::nodeId, Collectors.toList())));
        // two drawn Tabs without label are warned (FD50 D, phase D2a); the stray one is TAB_OUTSIDE_TABS
        assertEquals(Map.of("TAB_OUTSIDE_TABS", List.of(540L), "FIELD_OUTSIDE_CONTENT", List.of(545L),
                "TAB_WITHOUT_LABEL", List.of(520L, 530L)), byCode);

        Map<String, Object> tree = form.getTree();
        assertEquals("fillWindow", tree.get("height"));
        Map<String, Object> tabs = tableNode(tree, "contactForm_tabs");
        assertEquals("Tabs", tabs.get("kind"));
        assertEquals(true, tabs.get("holdsFields"));
        List<Map<String, Object>> tabNodes = (List<Map<String, Object>>) tabs.get("children");
        assertEquals(List.of("tabDetails", "tabAddresses", "tabInfo"), tabNodes.stream().map(t -> t.get("code")).toList());
        assertEquals("Details", tabNodes.get(0).get("label"));
        assertEquals(true, tabNodes.get(2).get("holdsFields"));
        Map<String, Object> content = (Map<String, Object>) tabNodes.get(0).get("content");
        assertEquals("TabContent", content.get("kind"));
        assertEquals(List.of("note"), ((List<Map<String, Object>>) content.get("children")).stream()
                .map(c -> c.get("code")).toList());

        // the same code for a Tab and an Input
        byId(520).setCode("note");
        form = builder.build().config().getDataForms().get("contactForm");
        assertTrue(FormChecks.check(form).stream().anyMatch(i -> i.code().equals("DUPLICATE_CODE")),
                "a Tab's code is unique in the form (P92)");
    }

    /**
     * Phase 3-10 (renderables.md RN15.16 "3-10 built"; P33 A, P44 A, P135 A):
     * a FormRef reads as a derived GRID element (row form = the embedded
     * form, parent reference = the link) that knows its FormRef; it travels in
     * the tree with its properties; the checker reports wrong limits and what
     * the embedded form leaves out; a form that embeds itself, directly or
     * through a second form, is a build issue (so a change closing the cycle
     * is refused).
     */
    @Test
    @SuppressWarnings("unchecked")
    void formRefsInATreeForm() {
        flatContactForm();
        convertToTree();
        // the embedded address form: two Inputs and a Table (left out when embedded)
        row(600, 1L, "DataForm", "addressForm", null, 2);
        row(601, 600L, "DataFormEntityType", "addressForm_entity", "ADDRESS", null);
        row(602, 600L, "FormContent", "addressForm_content");
        row(603, 602L, "DataFormElement", "street", null, 1);
        row(604, 603L, "DataFormElementType", "street_type", "INPUT_STRING", null);
        row(605, 602L, "DataFormElement", "contact", null, 2);
        row(606, 605L, "DataFormElementType", "contact_type", "ENTITY_SELECT", null);
        row(607, 602L, "Table", "employees", null, 3);
        // contactForm embeds it: many, at most 3, at least 4 (wrong), with a rule
        row(610, 900L, "FormRef", "homes", null, 30);
        row(611, 610L, "FormRefForm", "addressForm");
        row(612, 610L, "FormRefLink", "contact");
        row(613, 610L, "FormRefMax", "3");
        row(614, 610L, "FormRefMin", "4");
        row(615, 610L, "VisibilityRule", "homes_visibility");
        row(616, 615L, "VisibilityRulePath", "kind");

        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactForm");
        sciens.cyrodracs.appconfig.DataFormElement homes = form.getElements().get("homes");
        assertNotNull(homes, "a FormRef is in the derived index");
        assertEquals(sciens.cyrodracs.appconfig.DataFormElementType.GRID, homes.getType());
        assertTrue(homes.embedsForm());
        assertEquals("addressForm", homes.getDataFormRef());
        assertEquals(611L, homes.getDataFormRefNodeId());
        assertEquals("contact", homes.getParentReference());
        assertTrue(homes.isEditable(), "editable by default");
        assertFalse(homes.readOnlyGrid());
        assertEquals(sciens.cyrodracs.form.FormRefRepeat.many, homes.embeddedForm().getRepeat() == null
                ? sciens.cyrodracs.form.FormRefRepeat.many : homes.embeddedForm().getRepeat());
        assertEquals(Integer.valueOf(3), homes.embeddedForm().maxOrNull());
        assertEquals(List.of("kind"), homes.getReloadOnChangeOf(), "the path rule's automatic reload entry");

        Map<String, Object> node = tableNode(form.getTree(), "homes");
        assertEquals("FormRef", node.get("kind"));
        assertEquals("addressForm", node.get("form"));
        assertEquals("contact", node.get("link"));
        assertEquals(3, node.get("max"));
        assertEquals(List.of("kind"), node.get("autoReloadOnChangeOf"));

        Map<String, List<Long>> byCode = FormChecks.checkFormRefs(form, result.config().getDataForms()).stream()
                .collect(Collectors.groupingBy(ConfigIssue::code, LinkedHashMap::new,
                        Collectors.mapping(ConfigIssue::nodeId, Collectors.toList())));
        assertEquals(Map.of("FORM_REF_LIMITS", List.of(614L), "FORM_REF_LEFT_OUT", List.of(610L)), byCode);
        assertEquals(List.of(), FormChecks.check(form).stream().map(ConfigIssue::code)
                .filter(c -> !c.equals("NOT_DRAWN_YET")).toList(), "placed like a field; its code is free");

        // the same code for a FormRef and an Input: the build's DUPLICATE_CODE, as two Inputs
        byId(610).setCode("note");
        assertTrue(builder.build().issues().stream().anyMatch(i -> i.code().equals("DUPLICATE_CODE")));
        byId(610).setCode("homes");

        // a form must not embed itself: directly ...
        row(620, 900L, "FormRef", "self", null, 31);
        row(621, 620L, "FormRefForm", "contactForm");
        row(622, 620L, "FormRefLink", "partOf");
        assertEquals(List.of(621L), builder.build().issues().stream()
                .filter(i -> i.code().equals("FORM_EMBEDS_ITSELF")).map(ConfigIssue::nodeId).toList());
        rows.removeIf(r -> r.getId() >= 620 && r.getId() <= 622);
        // ... or through a chain: addressForm embeds contactForm, which embeds addressForm
        row(630, 602L, "FormRef", "back", null, 4);
        row(631, 630L, "FormRefForm", "contactForm");
        row(632, 630L, "FormRefLink", "address");
        List<ConfigIssue> cycle = builder.build().issues().stream()
                .filter(i -> i.code().equals("FORM_EMBEDS_ITSELF")).toList();
        assertEquals(List.of(611L, 631L), cycle.stream().map(ConfigIssue::nodeId).toList(), cycle.toString());
        assertTrue(cycle.get(0).message().contains("contactForm → addressForm → contactForm"), cycle.get(0).message());
    }

    /**
     * Phase 3-11 (renderables.md RN15.16 "3-11 built"; P23 A, P136 A, FD14 A):
     * a Wizard holds Steps, each with a plain label and a content slot where
     * fields are drawn; Wizard and Step are containers the form view draws
     * itself, a Step's rule is carried by its fields; a Step outside a Wizard
     * is left out and reported; a Wizard is the only piece of its form's
     * content (the build issue WIZARD_NOT_ALONE), both ways: a piece beside
     * it, and a Wizard deeper in a form.
     */
    @Test
    @SuppressWarnings("unchecked")
    void aWizardOfStepsInATreeForm() {
        flatContactForm();
        convertToTree();
        // the wizard form: contactWizard, one Wizard of two Steps
        row(700, 1L, "DataForm", "contactWizard", null, 3);
        row(701, 700L, "DataFormEntityType", "contactWizard_entity", "CONTACT", null);
        row(702, 700L, "FormContent", "contactWizard_content");
        row(710, 702L, "Wizard", "steps", null, 1);
        row(711, 710L, "WizardAfterFinish", "contactForm");
        row(712, 710L, "WizardSummary", "false");
        row(720, 710L, "Step", "who", null, 1);
        row(721, 720L, "StepLabel", "Who");
        row(722, 720L, "StepContent", "who_content");
        row(723, 722L, "DataFormElement", "name", null, 1);
        row(724, 723L, "DataFormElementType", "name_type", "INPUT_STRING", null);
        row(725, 723L, "DataBinding", "name");
        row(726, 723L, "Mandatory", "true");
        row(730, 710L, "Step", "reach", null, 2);
        row(731, 730L, "StepContent", "reach_content");
        row(732, 731L, "DataFormElement", "mail", null, 1);
        row(733, 732L, "DataFormElementType", "mail_type", "INPUT_EMAIL", null);
        row(734, 732L, "DataBinding", "email");
        row(735, 730L, "VisibilityRule", "reach_visibility");
        row(736, 735L, "VisibilityRulePath", "name");

        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        DataForm form = result.config().getDataForms().get("contactWizard");
        assertEquals(List.of("name", "mail"), List.copyOf(form.getElements().keySet()), "the fields of the steps, in order");
        assertEquals(List.of("name"), form.getElements().get("mail").getContainerRules().stream()
                .map(sciens.cyrodracs.appconfig.VisibilityRule::getPath).toList(), "the Step's rule");
        assertEquals(List.of("steps", "who", "reach"), List.copyOf(form.getPieces().keySet()));
        assertTrue(form.getPieces().get("steps").holdsFields());
        assertTrue(form.getPieces().get("reach").holdsFields());
        assertEquals(List.of("name"), form.getPieces().get("reach").reloadOnChangeOf(), "the path rule's reload entry");
        // the Step without label is warned, never blocking (FD50 D, phase D2a)
        assertEquals(List.of("STEP_WITHOUT_LABEL"), FormChecks.check(form).stream().map(ConfigIssue::code).toList());
        assertTrue(FormChecks.check(form).get(0).message().endsWith("Step without label: shows its code reach"));
        assertEquals(List.of(), FormChecks.checkWizards(form, result.config().getDataForms()));

        Map<String, Object> wizard = tableNode(form.getTree(), "steps");
        assertEquals("Wizard", wizard.get("kind"));
        assertEquals("contactForm", wizard.get("afterFinish"));
        assertEquals(false, wizard.get("summary"));
        assertEquals(true, wizard.get("holdsFields"));
        List<Map<String, Object>> steps = (List<Map<String, Object>>) wizard.get("children");
        assertEquals(List.of("who", "reach"), steps.stream().map(t -> t.get("code")).toList());
        assertEquals("Who", steps.get(0).get("label"));
        Map<String, Object> content = (Map<String, Object>) steps.get(1).get("content");
        assertEquals("StepContent", content.get("kind"));
        assertEquals(List.of("mail"), ((List<Map<String, Object>>) content.get("children")).stream()
                .map(c -> c.get("code")).toList());

        // the form after Finish: unknown, then of another entity
        byId(711).setCode("nowhere");
        assertEquals(List.of("DANGLING_REFERENCE"), FormChecks.checkWizards(builder.build().config().getDataForms()
                .get("contactWizard"), builder.build().config().getDataForms()).stream().map(ConfigIssue::code).toList());
        byId(711).setCode("contactForm");

        // a piece beside the Wizard: WIZARD_NOT_ALONE, a build issue on the Wizard
        row(740, 702L, "DataFormElement", "beside", null, 1);
        row(741, 740L, "DataFormElementType", "beside_type", "INPUT_STRING", null);
        List<ConfigIssue> alone = builder.build().issues().stream().filter(i -> i.code().equals("WIZARD_NOT_ALONE")).toList();
        assertEquals(List.of(710L), alone.stream().map(ConfigIssue::nodeId).toList());
        assertTrue(alone.get(0).message().contains("Input 'beside'"), alone.get(0).message());
        rows.removeIf(r -> r.getId() == 740 || r.getId() == 741);
        // a Wizard deeper, in a Step's content: WIZARD_NOT_ALONE as well, and it is not drawn
        row(750, 722L, "Wizard", "inner", null, 2);
        assertEquals(List.of(750L), builder.build().issues().stream().filter(i -> i.code().equals("WIZARD_NOT_ALONE"))
                .map(ConfigIssue::nodeId).toList());
        assertFalse(builder.build().config().getDataForms().get("contactWizard").getPieces().containsKey("inner"));
        rows.removeIf(r -> r.getId() == 750);
        // a Wizard put into a form that holds other pieces (contactForm's content)
        row(760, 900L, "Wizard", "late", null, 40);
        assertEquals(List.of(760L), builder.build().issues().stream().filter(i -> i.code().equals("WIZARD_NOT_ALONE"))
                .map(ConfigIssue::nodeId).toList());
        rows.removeIf(r -> r.getId() == 760);

        // a Step outside a Wizard, holding an Input: never drawn
        row(770, 900L, "Step", "strayStep", null, 41);
        row(771, 770L, "StepContent", "strayStep_content");
        row(772, 771L, "DataFormElement", "strayInput", null, 1);
        row(773, 772L, "DataFormElementType", "strayInput_type", "INPUT_STRING", null);
        DataForm contact = builder.build().config().getDataForms().get("contactForm");
        assertFalse(contact.getElements().containsKey("strayInput"));
        Map<String, List<Long>> byCode = FormChecks.check(contact).stream().collect(Collectors.groupingBy(
                ConfigIssue::code, LinkedHashMap::new, Collectors.mapping(ConfigIssue::nodeId, Collectors.toList())));
        assertEquals(Map.of("STEP_OUTSIDE_WIZARD", List.of(770L), "FIELD_OUTSIDE_CONTENT", List.of(772L)), byCode);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> tableNode(Map<String, Object> tree, String code) {
        for (Object c : (List<Object>) ((Map<String, Object>) tree.get("content")).get("children")) {
            Map<String, Object> node = (Map<String, Object>) c;
            if (code.equals(node.get("code"))) return node;
        }
        throw new AssertionError("no table " + code);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> codes(Object slot) {
        return ((List<Object>) ((Map<String, Object>) slot).get("children")).stream()
                .map(c -> ((Map<String, Object>) c).get("code")).toList();
    }
}

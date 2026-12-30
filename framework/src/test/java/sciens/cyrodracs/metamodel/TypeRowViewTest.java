package sciens.cyrodracs.metamodel;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The type rows the descriptors stand for (metamodel.md MM7, S0-3). The
 * expected lines are the pilot's rows as they are in the photracs snapshot,
 * its dev database and the demo dump (compared once, 2026-12-28: no difference),
 * quirks included: {@code EntityRendererEntityType} an enum row of a String
 * with a value set, {@code EntityRendererSearchField} a collection naming its
 * element type, {@code SortDirection} outside the prefix pattern.
 */
class TypeRowViewTest {

    static final List<String> PILOT_ROWS = List.of(
            "EntityRenderer|AppConfig|entityRenderers|1|0|sciens.cyrodracs.appconfig.EntityRenderer",
            "EntityRendererEntityType|EntityRenderer|entityType|0|1|java.lang.String",
            "EntityRendererSearchField|EntityRenderer|searchFields|1|0|java.lang.String",
            "EntityRendererSortField|EntityRenderer|sortFields|1|0|sciens.cyrodracs.appconfig.SortField",
            "EntityRendererSortFieldField|EntityRendererSortField|field|0|0|java.lang.String",
            "EntityRendererSortFieldDirection|EntityRendererSortField|direction|0|1|sciens.cyrodracs.appconfig.SortDirection",
            "SortField|EntityProvider|sortFields|1|0|sciens.cyrodracs.appconfig.SortField",
            "SortFieldField|SortField|field|0|0|java.lang.String",
            "SortDirection|SortField|direction|0|1|sciens.cyrodracs.appconfig.SortDirection");

    @Test
    void thePilotsRowsAreTheOldRows() {
        assertEquals(PILOT_ROWS, TypeRowView.lines(MetamodelConfiguration.frameworkRegistry()).subList(0, PILOT_ROWS.size()));
    }

    /**
     * Descriptors = rows of the migrations (renderables.md phases 1a-0, 3-0
     * and 3-2, P57 A): the type rows V0069, V0072 and V0073 write or leave
     * are exactly the rows of the production kinds registered after the
     * pilot, compared by code (the role rows of V0072 sit between the step-1a
     * rows in the view's order). V0073 lists every row of the form kinds
     * after its moves, the 8 new ones of V0072 included (equal there); the
     * rows it moves are the old rows before. Later rows come one script per
     * change: V0075 adds the Input's label (formDesigner.md DS4.5, FD31 B;
     * phase D1a), V0076 the containers' reload entries (3-6), V0077 the
     * Action leaf and the form flags Save and Delete (3-7), V0078 the Table's
     * slots and flags and the columns of an Each shown as a table (3-8), V0079
     * Tabs, Tab, its content slot, the form's height and the width classes'
     * settings (3-9), V0080 the FormRef (3-10), V0081 Wizard, Step and its content slot (3-11; its
     * row for the view's add form is a legacy row outside ROWS); V0082 deletes the pilot's
     * row EntityRendererTemplate (1b-9, no longer in {@link #PILOT_ROWS}). The scripts are the copies the databases get; a kind
     * changed without a new script fails here.
     */
    @Test
    void theRowsOfV0069V0072AndV0073AreTheProductionKindsRows() throws Exception {
        List<String> v0069 = scriptRows(V0069);
        List<String> v0072 = scriptRows(V0072);
        List<String> v0073 = scriptRows(V0073);
        assertEquals(36, v0069.size());
        assertEquals(120, v0072.size(), "108 rows of the 24 kinds, 4 role rows, 8 new step-3 rows (RN15.6)");
        assertEquals(40, v0073.size(), "the type rows of the form kinds after V0073 (RN15.6)");
        List<String> all = TypeRowView.lines(MetamodelConfiguration.frameworkRegistry());
        Map<String, String> expected = byCode(all.subList(PILOT_ROWS.size(), all.size()));
        Map<String, String> written = byCode(v0069);
        for (String line : v0072) {
            assertNull(written.put(code(line), line), "V0072 writes a row of V0069 again: " + line);
        }
        for (String line : v0073) {
            String before = written.put(code(line), line);
            if (STEP_3_NEW_CODES.contains(code(line))) {
                assertEquals(line, before, "V0073 checks the row of V0072 as it was written: " + code(line));
            } else {
                assertNull(before, "V0073 names a row of V0069 or V0072: " + line);
            }
        }
        List<String> v0075 = sqlRows(V0075);
        assertEquals(List.of("DataFormElementLabel|DataFormElement|label|0|0|java.lang.String"), v0075);
        for (String line : v0075) {
            assertNull(written.put(code(line), line), "V0075 writes an older row again: " + line);
        }
        List<String> v0076 = scriptRows(V0076);
        assertEquals(List.of("GroupReloadOnChangeOf|Group|reloadOnChangeOf|1|0|java.lang.String",
                "BoxReloadOnChangeOf|Box|reloadOnChangeOf|1|0|java.lang.String"), v0076, "phase 3-6");
        for (String line : v0076) {
            assertNull(written.put(code(line), line), "V0076 writes an older row again: " + line);
        }
        List<String> v0077 = scriptRows(V0077);
        assertEquals(List.of("Action|-|children|1|0|sciens.cyrodracs.form.Action",
                "ActionType|Action|type|0|1|sciens.cyrodracs.form.ActionType",
                "ActionLabel|Action|label|0|0|java.lang.String",
                "ActionStyle|Action|style|0|1|sciens.cyrodracs.form.ActionStyle",
                "DataFormSave|DataForm|save|0|0|java.lang.Boolean",
                "DataFormDelete|DataForm|delete|0|0|java.lang.Boolean"), v0077, "phase 3-7");
        for (String line : v0077) {
            assertNull(written.put(code(line), line), "V0077 writes an older row again: " + line);
        }
        List<String> v0078 = scriptRows(V0078);
        assertEquals(List.of("TableTitle|-|title|0|0|sciens.cyrodracs.form.TableTitle",
                "TableActions|-|actions|0|0|sciens.cyrodracs.form.TableActions",
                "TableRowActions|-|rowActions|0|0|sciens.cyrodracs.form.TableRowActions",
                "TableEmpty|-|empty|0|0|sciens.cyrodracs.form.TableEmpty",
                "TableFooter|-|footer|0|0|sciens.cyrodracs.form.TableFooter",
                "TableAllowEdit|Table|allowEdit|0|0|java.lang.Boolean",
                "TableAllowDelete|Table|allowDelete|0|0|java.lang.Boolean",
                "EachColumn|Each|columns|1|0|sciens.cyrodracs.appconfig.TableColumn",
                "EachColumnKey|EachColumn|key|0|0|java.lang.String",
                "EachColumnHeader|EachColumn|header|0|0|java.lang.String",
                "EachColumnRendererRef|EachColumn|entityRendererRef|0|0|java.lang.String",
                "EachColumnRestrictByVisibleRows|EachColumn|restrictByVisibleRows|0|0|java.lang.Boolean"),
                v0078, "phase 3-8");
        for (String line : v0078) {
            assertNull(written.put(code(line), line), "V0078 writes an older row again: " + line);
        }
        List<String> v0079 = scriptRows(V0079);
        assertEquals(List.of("Tabs|-|children|1|0|sciens.cyrodracs.form.Tabs",
                "TabsReloadOnChangeOf|Tabs|reloadOnChangeOf|1|0|java.lang.String",
                "Tab|-|children|1|0|sciens.cyrodracs.form.Tab",
                "TabLabel|Tab|label|0|0|java.lang.String",
                "TabReloadOnChangeOf|Tab|reloadOnChangeOf|1|0|java.lang.String",
                "TabContent|-|content|0|0|sciens.cyrodracs.form.TabContent",
                "DataFormHeight|DataForm|height|0|1|sciens.cyrodracs.form.FormHeight",
                "HBoxLayoutKeepInOneLine|HBoxLayout|keepInOneLine|0|0|java.lang.Boolean",
                "GridLayoutColumnsWhenCompact|GridLayout|columnsWhenCompact|0|0|java.lang.Integer"),
                v0079, "phase 3-9");
        for (String line : v0079) {
            assertNull(written.put(code(line), line), "V0079 writes an older row again: " + line);
        }
        List<String> v0080 = scriptRows(V0080);
        assertEquals(List.of("FormRef|-|children|1|0|sciens.cyrodracs.form.FormRef",
                "FormRefForm|FormRef|form|0|0|java.lang.String",
                "FormRefLink|FormRef|link|0|0|java.lang.String",
                "FormRefRepeat|FormRef|repeat|0|1|sciens.cyrodracs.form.FormRefRepeat",
                "FormRefMin|FormRef|min|0|0|java.lang.Integer",
                "FormRefMax|FormRef|max|0|0|java.lang.Integer",
                "FormRefLabel|FormRef|label|0|0|java.lang.String",
                "FormRefEditable|FormRef|editable|0|0|java.lang.Boolean",
                "FormRefReloadOnChangeOf|FormRef|reloadOnChangeOf|1|0|java.lang.String"),
                v0080, "phase 3-10");
        for (String line : v0080) {
            assertNull(written.put(code(line), line), "V0080 writes an older row again: " + line);
        }
        List<String> v0081 = scriptRows(V0081);
        assertEquals(List.of("Wizard|-|children|1|0|sciens.cyrodracs.form.Wizard",
                "WizardSummary|Wizard|summary|0|0|java.lang.Boolean",
                "WizardAfterFinish|Wizard|afterFinish|0|0|java.lang.String",
                "WizardReloadOnChangeOf|Wizard|reloadOnChangeOf|1|0|java.lang.String",
                "Step|-|children|1|0|sciens.cyrodracs.form.Step",
                "StepLabel|Step|label|0|0|java.lang.String",
                "StepReloadOnChangeOf|Step|reloadOnChangeOf|1|0|java.lang.String",
                "StepContent|-|content|0|0|sciens.cyrodracs.form.StepContent"),
                v0081, "phase 3-11");
        for (String line : v0081) {
            assertNull(written.put(code(line), line), "V0081 writes an older row again: " + line);
        }
        assertEquals(expected, written);
    }

    static final Path V0075 = Path.of("src/main/resources/db/migrations/V0075__input_label_type.sql");

    /** The rows of an SQL script in the shape of V0016/V0068: SELECT 'code', coll, enum, 'field', 'java', p.id … p.code = 'parent'. */
    private static List<String> sqlRows(Path script) throws Exception {
        Matcher m = Pattern.compile("SELECT '([^']*)', (\\d), (\\d), '([^']*)', '([^']*)', p\\.id\\s+FROM app_config_type p\\s+"
                + "WHERE p\\.code = '([^']*)'").matcher(Files.readString(script));
        List<String> out = new ArrayList<>();
        while (m.find()) {
            out.add(String.join("|", m.group(1), m.group(6), m.group(4), m.group(2), m.group(3), m.group(5)));
        }
        return out;
    }

    /** The new codes of step 3's storage part that V0072 adds (RN15.2); the kept ones move with V0073. */
    static final List<String> STEP_3_NEW_CODES = List.of("FormTitle", "FormContent", "FormMessage", "FormActions",
            "Table", "TableEntityProviderRef", "TableEditable", "TableReloadOnChangeOf");

    /**
     * The form kinds are production kinds since V0073 (P112 A), with their
     * rows in the new places (RN15.6, RN15.16 "3-0 built"): the Input's row
     * under the content slot, its renamed properties, the Table's kept codes
     * under the Table; the rule kinds and ContextBinding keep their legacy
     * place under DataFormElement, TableColumn under ViewNode.
     */
    @Test
    void theFormKindsAreProductionKinds() {
        Map<String, String> production = byCode(TypeRowView.lines(MetamodelConfiguration.frameworkRegistry()));
        for (String code : STEP_3_NEW_CODES) assertTrue(production.containsKey(code), code);
        for (Class<?> k : MetamodelConfiguration.STEP_3_KINDS) {
            assertTrue(MetamodelConfiguration.FRAMEWORK_KINDS.contains(k), k.getName());
        }
        assertEquals("DataForm|AppConfig|dataForms|1|0|sciens.cyrodracs.appconfig.DataForm", production.get("DataForm"));
        assertEquals("DataFormEntityType|DataForm|entity|0|1|java.lang.String", production.get("DataFormEntityType"));
        assertEquals("DataFormLabel|DataForm|label|0|0|java.lang.String", production.get("DataFormLabel"));
        assertEquals("FormContent|-|content|0|0|sciens.cyrodracs.form.FormContent", production.get("FormContent"));
        assertEquals("DataFormElement|-|children|1|0|sciens.cyrodracs.form.Input", production.get("DataFormElement"));
        assertEquals("DataFormElementType|DataFormElement|editor|0|1|sciens.cyrodracs.appconfig.DataFormElementType",
                production.get("DataFormElementType"));
        assertEquals("DataBinding|DataFormElement|binding|0|0|java.lang.String", production.get("DataBinding"));
        assertEquals("Table|-|children|1|0|sciens.cyrodracs.form.Table", production.get("Table"));
        assertEquals("GridDataFormRef|Table|dataFormRef|0|0|java.lang.String", production.get("GridDataFormRef"));
        assertEquals("GridAllowAdd|Table|allowAdd|0|0|java.lang.Boolean", production.get("GridAllowAdd"));
        assertEquals("ParentReference|Table|parentReference|0|0|java.lang.String", production.get("ParentReference"));
        assertEquals("ValidityRule|DataFormElement|validityRule|0|0|sciens.cyrodracs.appconfig.ValidityRule", production.get("ValidityRule"));
        assertEquals("ValidityExpressionRef|ValidityRule|expressionRef|0|0|java.lang.String", production.get("ValidityExpressionRef"));
        assertEquals("EditabilityRule|DataFormElement|editabilityRule|0|0|sciens.cyrodracs.appconfig.EditabilityRule", production.get("EditabilityRule"));
        assertEquals("EditabilityExpressionRef|EditabilityRule|expressionRef|0|0|java.lang.String", production.get("EditabilityExpressionRef"));
        assertEquals("ContextBinding|DataFormElement|contextBindings|1|0|sciens.cyrodracs.appconfig.ContextBinding", production.get("ContextBinding"));
        assertEquals("ContextBindingTarget|ContextBinding|target|0|0|java.lang.String", production.get("ContextBindingTarget"));
        assertEquals("ContextBindingSource|ContextBinding|source|0|0|java.lang.String", production.get("ContextBindingSource"));
        assertEquals("TableColumn|ViewNode|tableColumns|1|0|sciens.cyrodracs.appconfig.TableColumn", production.get("TableColumn"));
        assertEquals("TableColumnRendererRef|TableColumn|entityRendererRef|0|0|java.lang.String", production.get("TableColumnRendererRef"));
        assertEquals("TableColumnRestrictByVisibleRows|TableColumn|restrictByVisibleRows|0|0|java.lang.Boolean", production.get("TableColumnRestrictByVisibleRows"));
        assertEquals("GridTableColumn|Table|tableColumns|1|0|sciens.cyrodracs.appconfig.TableColumn", production.get("GridTableColumn"));
        assertEquals("GridTableColumnKey|GridTableColumn|key|0|0|java.lang.String", production.get("GridTableColumnKey"));
        assertEquals("GridTableColumnRendererRef|GridTableColumn|entityRendererRef|0|0|java.lang.String", production.get("GridTableColumnRendererRef"));
        // the shared VisibilityRule keeps its legacy place under DataFormElement (the descriptors give it)
        assertEquals("VisibilityRule|DataFormElement|visibilityRule|0|0|sciens.cyrodracs.appconfig.VisibilityRule", production.get("VisibilityRule"));
    }

    static final Path V0069 = Path.of("src/main/resources/db/migrations/V0069__renderer_types_and_position.py");
    static final Path V0072 = Path.of("src/main/resources/db/migrations/V0072__renderer_and_form_type_rows.py");
    static final Path V0073 = Path.of("src/main/resources/db/migrations/V0073__forms_to_trees.py");
    static final Path V0076 = Path.of("src/main/resources/db/migrations/V0076__display_elements_to_pieces.py");
    static final Path V0077 = Path.of("src/main/resources/db/migrations/V0077__action_and_form_flags.py");
    static final Path V0078 = Path.of("src/main/resources/db/migrations/V0078__table_slots_and_each_table.py");
    static final Path V0079 = Path.of("src/main/resources/db/migrations/V0079__tabs_widths_fill_window.py");
    static final Path V0080 = Path.of("src/main/resources/db/migrations/V0080__form_ref.py");
    static final Path V0081 = Path.of("src/main/resources/db/migrations/V0081__wizard.py");

    private static List<String> scriptRows(Path script) throws Exception {
        String text = Files.readString(script);
        String rows = text.substring(text.indexOf("ROWS = ["), text.indexOf("]\n", text.indexOf("ROWS = [")));
        Matcher m = Pattern.compile("\\(\\s*'([^']*)',\\s*(None|'[^']*'),\\s*(None|'[^']*'),\\s*(\\d),\\s*(\\d),\\s*'([^']*)'\\)")
                .matcher(rows);
        List<String> fromScript = new ArrayList<>();
        while (m.find()) {
            fromScript.add(String.join("|", m.group(1), unquote(m.group(2)), unquote(m.group(3)), m.group(4),
                    m.group(5), m.group(6)));
        }
        return fromScript;
    }

    private static Map<String, String> byCode(List<String> lines) {
        Map<String, String> out = new TreeMap<>();
        for (String l : lines) assertNull(out.put(code(l), l), "code twice: " + l);
        return out;
    }

    private static String code(String line) {
        return line.substring(0, line.indexOf('|'));
    }

    private static String unquote(String s) {
        return s.equals("None") ? "-" : s.substring(1, s.length() - 1);
    }

    @ConfigKind("Box")
    public static class Box {
        @ConfigProperty Integer depth;
    }

    @Test
    void aKindWithoutLegacyPlaceHasNoParent() {
        assertEquals(List.of("Box|-|-|0|0|" + Box.class.getName(), "BoxDepth|Box|depth|0|0|java.lang.Integer"),
                TypeRowView.lines(MetamodelRegistry.of(Box.class)));
    }

    @Test
    void differencesNameMissingAndChangedRowsOnly() {
        List<TypeRow> expected = TypeRowView.of(MetamodelConfiguration.frameworkRegistry());
        assertEquals(List.of(), TypeRowView.differences(expected, expected));

        List<TypeRow> stored = new ArrayList<>(expected);
        stored.removeIf(r -> r.code().equals("SortFieldField"));
        stored.replaceAll(r -> r.code().equals("EntityRendererEntityType")
                ? new TypeRow(r.code(), r.parentCode(), r.fieldName(), r.collection(), false, r.javaType()) : r);
        stored.add(new TypeRow("Other", null, null, false, false, "x"));

        List<String> d = TypeRowView.differences(expected, stored);
        assertEquals(2, d.size(), d.toString());
        assertTrue(d.get(0).startsWith("type row EntityRendererEntityType differs from the descriptors: expected"
                + " parent=EntityRenderer, field_name=entityType, is_collection=0, is_enum=1"), d.get(0));
        assertTrue(d.get(0).contains("found parent=EntityRenderer, field_name=entityType, is_collection=0, is_enum=0"));
        assertTrue(d.get(1).startsWith("type row SortFieldField is missing"), d.get(1));
    }
}

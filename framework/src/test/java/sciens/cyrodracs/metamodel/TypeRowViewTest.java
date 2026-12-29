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
            "EntityRendererTemplate|EntityRenderer|template|0|0|java.lang.String",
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
     * Descriptors = rows of the migrations (renderables.md phases 1a-0 and
     * 3-0, P57 A): the type rows V0069 and V0072 write are exactly the rows of
     * the production kinds registered after the pilot, compared by code (the
     * role rows of V0072 sit between the step-1a rows in the view's order).
     * The scripts are the copies the databases get; a kind changed without a
     * new script fails here.
     */
    @Test
    void theRowsOfV0069AndV0072AreTheProductionKindsRows() throws Exception {
        List<String> v0069 = scriptRows(V0069);
        List<String> v0072 = scriptRows(V0072);
        assertEquals(36, v0069.size());
        assertEquals(120, v0072.size(), "108 rows of the 24 kinds, 4 role rows, 8 new step-3 rows (RN15.6)");
        List<String> all = TypeRowView.lines(MetamodelConfiguration.frameworkRegistry());
        Map<String, String> expected = byCode(all.subList(PILOT_ROWS.size(), all.size()));
        Map<String, String> written = byCode(v0069);
        for (String line : v0072) {
            assertNull(written.put(code(line), line), "V0072 writes a row of V0069 again: " + line);
        }
        Map<String, String> step3 = byCode(TypeRowView.lines(MetamodelConfiguration.withStep3Kinds()));
        for (String code : STEP_3_NEW_CODES) {
            assertEquals(step3.get(code), written.remove(code), "the step-3 row " + code + " is the descriptors' row");
        }
        assertEquals(expected, written);
    }

    /** The new codes of step 3's storage part that V0072 adds (RN15.2); the kept ones move with V0073. */
    static final List<String> STEP_3_NEW_CODES = List.of("FormTitle", "FormContent", "FormMessage", "FormActions",
            "Table", "TableEntityProviderRef", "TableEditable", "TableReloadOnChangeOf");

    /** The form kinds stay test-only (P112 A): production has none of their new codes. */
    @Test
    void theFormKindsAreTestOnly() {
        Map<String, String> production = byCode(TypeRowView.lines(MetamodelConfiguration.frameworkRegistry()));
        for (String code : STEP_3_NEW_CODES) assertFalse(production.containsKey(code), code);
        for (Class<?> k : MetamodelConfiguration.STEP_3_KINDS) {
            assertFalse(MetamodelConfiguration.FRAMEWORK_KINDS.contains(k), k.getName());
        }
        Map<String, String> step3 = byCode(TypeRowView.lines(MetamodelConfiguration.withStep3Kinds()));
        // kept codes: the Form's are its old rows; the Input's and the Table's kept codes move with V0073
        assertEquals("DataForm|AppConfig|dataForms|1|0|sciens.cyrodracs.appconfig.DataForm", step3.get("DataForm"));
        assertEquals("DataFormEntityType|DataForm|entity|0|1|java.lang.String", step3.get("DataFormEntityType"));
        assertEquals("DataFormLabel|DataForm|label|0|0|java.lang.String", step3.get("DataFormLabel"));
        assertEquals("DataFormElement|-|children|1|0|sciens.cyrodracs.form.Input", step3.get("DataFormElement"));
        assertEquals("GridDataFormRef|Table|dataFormRef|0|0|java.lang.String", step3.get("GridDataFormRef"));
        // phase 3-1: the old classes of the children are kinds with their stored rows (as in both
        // databases); only the column relation moves to the Table with V0073
        assertEquals("ValidityRule|DataFormElement|validityRule|0|0|sciens.cyrodracs.appconfig.ValidityRule", step3.get("ValidityRule"));
        assertEquals("ValidityExpressionRef|ValidityRule|expressionRef|0|0|java.lang.String", step3.get("ValidityExpressionRef"));
        assertEquals("EditabilityRule|DataFormElement|editabilityRule|0|0|sciens.cyrodracs.appconfig.EditabilityRule", step3.get("EditabilityRule"));
        assertEquals("EditabilityExpressionRef|EditabilityRule|expressionRef|0|0|java.lang.String", step3.get("EditabilityExpressionRef"));
        assertEquals("ContextBinding|DataFormElement|contextBindings|1|0|sciens.cyrodracs.appconfig.ContextBinding", step3.get("ContextBinding"));
        assertEquals("ContextBindingTarget|ContextBinding|target|0|0|java.lang.String", step3.get("ContextBindingTarget"));
        assertEquals("ContextBindingSource|ContextBinding|source|0|0|java.lang.String", step3.get("ContextBindingSource"));
        assertEquals("TableColumn|ViewNode|tableColumns|1|0|sciens.cyrodracs.appconfig.TableColumn", step3.get("TableColumn"));
        assertEquals("TableColumnRendererRef|TableColumn|entityRendererRef|0|0|java.lang.String", step3.get("TableColumnRendererRef"));
        assertEquals("TableColumnRestrictByVisibleRows|TableColumn|restrictByVisibleRows|0|0|java.lang.Boolean", step3.get("TableColumnRestrictByVisibleRows"));
        assertEquals("GridTableColumn|Table|tableColumns|1|0|sciens.cyrodracs.appconfig.TableColumn", step3.get("GridTableColumn"));
        assertEquals("GridTableColumnKey|GridTableColumn|key|0|0|java.lang.String", step3.get("GridTableColumnKey"));
        assertEquals("GridTableColumnRendererRef|GridTableColumn|entityRendererRef|0|0|java.lang.String", step3.get("GridTableColumnRendererRef"));
        // the production registry describes none of them (no type-row check, no descriptors.json change)
        for (String code : List.of("ValidityRule", "EditabilityRule", "ContextBinding", "TableColumn", "GridTableColumn")) {
            assertFalse(production.containsKey(code), code);
        }
    }

    static final Path V0069 = Path.of("src/main/resources/db/migrations/V0069__renderer_types_and_position.py");
    static final Path V0072 = Path.of("src/main/resources/db/migrations/V0072__renderer_and_form_type_rows.py");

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

package sciens.cyrodracs.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.service.AppConfigTreeBuilder;
import sciens.cyrodracs.form.FormChecks;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.TypeRow;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * V0073 (renderables.md RN15.6, phase 3-2) on a small temporary database in
 * the shape V0072 left it: the type rows move to what the descriptors give,
 * the flat forms become trees (a content slot per form, elements numbered per
 * form, a GRID becomes a Table with its retyped rows, its GRID type row
 * deleted, columns without a position numbered, the leftover
 * {@code ReloadOnChange} row deleted), and old = new (RN15.12): the old
 * builder on the flat copy gives the forms the generic loader gives on the
 * converted one, field by field with every node id (a Table has no type row,
 * so the derived GRID's {@code typeNodeId} is the one known difference). A
 * form in the test range gets its slot in the test range; rows a kind does
 * not hold stop the script with nothing written; it runs once; a dry run
 * writes nothing. The real databases are proven by the apps' tests
 * ({@code FormsLoadAsBeforeTest}) and the phase's three copies (RN15.16).
 */
class FormsToTreesScriptTest {

    private static final Path FOLDER = Path.of("src/main/resources/db/migrations");
    private static final Path SCRIPT = FOLDER.resolve("V0073__forms_to_trees.py");

    /** The rows V0073 moves, as they were before (code, parent, field_name, is_collection, is_enum, java_type). */
    private static final List<String[]> OLD_ROWS = List.of(
            new String[] {"DataFormElement", "DataForm", "elements", "1", "0", "sciens.cyrodracs.appconfig.DataFormElement"},
            new String[] {"DataFormElementType", "DataFormElement", "type", "0", "1", "sciens.cyrodracs.appconfig.DataFormElementType"},
            new String[] {"DataBinding", "DataFormElement", "dataBinding", "0", "0", "java.lang.String"},
            new String[] {"GridDataFormRef", "DataFormElement", "dataFormRef", "0", "0", "java.lang.String"},
            new String[] {"GridAllowAdd", "DataFormElement", "allowAdd", "0", "0", "java.lang.Boolean"},
            new String[] {"ParentReference", "DataFormElement", "parentReference", "0", "0", "java.lang.String"},
            new String[] {"GridTableColumn", "DataFormElement", "tableColumns", "1", "0", "sciens.cyrodracs.appconfig.TableColumn"});

    @TempDir
    Path dir;

    private record Result(int exit, String out) {}

    private static Result run(String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("python3"));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(1, TimeUnit.MINUTES));
        return new Result(p.exitValue(), out);
    }

    private Path db() {
        return dir.resolve("t.db");
    }

    // ---- the database before V0073 ----

    private final Map<String, Long> typeIds = new HashMap<>();

    /**
     * The type rows as V0072 left them: the descriptors' rows of today's
     * production kinds with the seven rows V0073 moves in their old places,
     * plus the photracs leftover {@code ReloadOnChange}; a flat contact form
     * (Inputs, two GRIDs, a column without position) and a test form.
     */
    private void create(boolean leftoverUsed) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE db_migration (version TEXT PRIMARY KEY, name TEXT NOT NULL, sha256 TEXT NOT NULL,"
                    + " applied_at TEXT NOT NULL)");
            s.execute("INSERT INTO db_migration VALUES ('V0072', 'renderer_and_form_type_rows', 'x', 'now')");
            s.execute("CREATE TABLE app_config_type (id integer, code varchar(255) not null unique, is_collection boolean"
                    + " not null, is_enum boolean not null, field_name varchar(255), java_type varchar(255),"
                    + " parent_type_id bigint, primary key (id))");
            s.execute("CREATE TABLE app_config_object (id integer, code varchar(255) not null, enum_value varchar(255),"
                    + " parent_object_id bigint, type_id bigint not null, position INTEGER, primary key (id))");
            type(c, "AppConfig", null, null, false, false, "sciens.cyrodracs.appconfig.AppConfig");
            type(c, "EntityProvider", "AppConfig", "entityProviders", true, false, "sciens.cyrodracs.appconfig.EntityProvider");
            type(c, "ViewNode", "AppConfig", "viewTree", true, false, "sciens.cyrodracs.appconfig.ViewNode");
            List<TypeRow> rows = new ArrayList<>(TypeRowView.of(MetamodelConfiguration.frameworkRegistry()));
            // parents first: a row whose parent is not written yet waits
            while (!rows.isEmpty()) {
                int before = rows.size();
                for (TypeRow r : List.copyOf(rows)) {
                    String[] old = OLD_ROWS.stream().filter(o -> o[0].equals(r.code())).findFirst().orElse(null);
                    String parent = old != null ? old[1] : r.parentCode();
                    if (parent != null && !typeIds.containsKey(parent)) continue;
                    if (old != null) {
                        type(c, old[0], old[1], old[2], old[3].equals("1"), old[4].equals("1"), old[5]);
                    } else {
                        type(c, r.code(), r.parentCode(), r.fieldName(), r.collection(), r.enumType(), r.javaType());
                    }
                    rows.remove(r);
                }
                assertTrue(rows.size() < before, "type rows without their parent: " + rows);
            }
            type(c, "ReloadOnChange", "DataFormElement", "reloadOnChange", false, false, "java.lang.Boolean");

            object(c, 1, null, "AppConfig", "default", null, null);
            object(c, 2, 1L, "DataForm", "contactForm", null, 1);
            object(c, 3, 2L, "DataFormEntityType", "contactForm_entity", "CONTACT", null);
            object(c, 4, 2L, "DataFormLabel", "Contact", null, null);
            object(c, 10, 2L, "DataFormElement", "kind", null, 2);
            object(c, 11, 10L, "DataFormElementType", "kind_type", "RADIO_GROUP", null);
            object(c, 12, 10L, "DataBinding", "kind", null, null);
            object(c, 13, 10L, "Mandatory", "true", null, null);
            object(c, 14, 10L, "Editable", "true", null, null);
            object(c, 15, 10L, "VisibilityRule", "kind_visibility", null, null);
            object(c, 16, 15L, "VisibilityExpressionRef", "isPerson", null, null);
            object(c, 17, 10L, "ValidityRule", "kind_validity", null, null);
            object(c, 18, 17L, "ValidityExpressionRef", "kindValid", null, null);
            object(c, 20, 2L, "DataFormElement", "nationality", null, 3);
            object(c, 21, 20L, "DataFormElementType", "nationality_type", "ENTITY_SELECT", null);
            object(c, 22, 20L, "DataBinding", "nationality", null, null);
            object(c, 23, 20L, "Editable", "false", null, null);
            object(c, 24, 20L, "EntityProviderRef", "allCountries", null, null);
            object(c, 25, 20L, "EntityRendererRef", "countryCaption", null, null);
            object(c, 26, 20L, "ReloadOnChangeOf", "kind", null, 1);
            object(c, 27, 20L, "ReloadOnChangeOf", "addresses", null, 2);
            object(c, 28, 20L, "EditabilityRule", "nationality_editability", null, null);
            object(c, 29, 28L, "EditabilityExpressionRef", "canEdit", null, null);
            // a GRID first in id order but later by position: the conversion keeps the read order
            object(c, 5, 2L, "DataFormElement", "addresses", null, 4);
            object(c, 41, 5L, "DataFormElementType", "addresses_type", "GRID", null);
            object(c, 42, 5L, "Editable", "true", null, null);
            object(c, 43, 5L, "GridDataFormRef", "addressForm", null, null);
            object(c, 44, 5L, "ParentReference", "contact", null, null);
            object(c, 45, 5L, "EntityProviderRef", "allAddresses", null, null);
            object(c, 46, 5L, "ReloadOnChangeOf", "kind", null, 1);
            object(c, 47, 5L, "VisibilityRule", "addresses_visibility", null, null);
            object(c, 48, 47L, "VisibilityExpressionRef", "isPerson", null, null);
            object(c, 50, 5L, "GridTableColumn", "col_street", null, 2);
            object(c, 51, 50L, "GridTableColumnKey", "street", null, null);
            object(c, 53, 5L, "GridTableColumn", "col_country", null, 1);
            object(c, 54, 53L, "GridTableColumnKey", "country", null, null);
            object(c, 55, 53L, "GridTableColumnRendererRef", "countryCaption", null, null);
            object(c, 56, 53L, "GridTableColumnRestrictByVisibleRows", "false", null, null);
            object(c, 57, 5L, "GridTableColumn", "col_city", null, null); // no position: behind the others
            object(c, 58, 57L, "GridTableColumnKey", "city", null, null);
            object(c, 60, 2L, "DataFormElement", "members", null, 5);
            object(c, 61, 60L, "DataFormElementType", "members_type", "GRID", null);
            object(c, 62, 60L, "Editable", "false", null, null);
            object(c, 63, 60L, "GridDataFormRef", "contactForm", null, null);
            object(c, 64, 60L, "GridAllowAdd", "false", null, null);
            object(c, 65, 60L, "ParentReference", "partOf", null, null);
            object(c, 66, 60L, "GridTableColumn", "col_name", null, 1);
            object(c, 67, 66L, "GridTableColumnKey", "name", null, null);
            object(c, 70, 2L, "DataFormElement", "email", null, null); // no position: last
            object(c, 71, 70L, "DataFormElementType", "email_type", "INPUT_EMAIL", null);
            object(c, 72, 70L, "Editable", "true", null, null);
            object(c, 80, 1L, "DataForm", "addressForm", null, 2); // a form without elements
            // a test form (ids from 100000, test-config.sql) without positions
            object(c, 100000, 1L, "DataForm", "testForm", null, null);
            object(c, 100002, 100000L, "DataFormElement", "b", null, null);
            object(c, 100003, 100002L, "Editable", "true", null, null);
            object(c, 100001, 100000L, "DataFormElement", "a", null, null);
            object(c, 100004, 100001L, "DataFormElementType", "a_type", "INPUT_STRING", null);
            if (leftoverUsed) object(c, 90, 10L, "ReloadOnChange", "true", null, null);
        }
    }

    private void type(Connection c, String code, String parent, String field, boolean coll, boolean en, String javaType)
            throws SQLException {
        long id = typeIds.size() + 1;
        try (PreparedStatement p = c.prepareStatement("INSERT INTO app_config_type VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            p.setLong(1, id);
            p.setString(2, code);
            p.setBoolean(3, coll);
            p.setBoolean(4, en);
            p.setString(5, field);
            p.setString(6, javaType);
            if (parent == null) p.setNull(7, Types.BIGINT); else p.setLong(7, typeIds.get(parent));
            p.executeUpdate();
        }
        typeIds.put(code, id);
    }

    private void object(Connection c, long id, Long parent, String type, String code, String enumValue, Integer position)
            throws SQLException {
        try (PreparedStatement p = c.prepareStatement("INSERT INTO app_config_object VALUES (?, ?, ?, ?, ?, ?)")) {
            p.setLong(1, id);
            p.setString(2, code);
            p.setString(3, enumValue);
            if (parent == null) p.setNull(4, Types.BIGINT); else p.setLong(4, parent);
            p.setLong(5, typeIds.get(type));
            if (position == null) p.setNull(6, Types.INTEGER); else p.setInt(6, position);
            p.executeUpdate();
        }
    }

    private long count(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement();
             ResultSet r = s.executeQuery(sql)) {
            return r.getLong(1);
        }
    }

    private String typeLine(String code) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT t.code || '|' || coalesce(p.code, '-') || '|' || t.field_name || '|'"
                     + " || t.is_collection || '|' || t.is_enum || '|' || t.java_type FROM app_config_type t"
                     + " LEFT JOIN app_config_type p ON p.id = t.parent_type_id WHERE t.code = '" + code + "'")) {
            return r.next() ? r.getString(1) : null;
        }
    }

    // ---- loading a database file (old builder and generic loader) ----

    private static AppConfigTreeBuilder builder(Path file) throws SQLException {
        Map<Long, AppConfigTypeEntity> types = new HashMap<>();
        Map<Long, AppConfigObjectEntity> byId = new LinkedHashMap<>();
        Map<Long, Long> parents = new HashMap<>();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT id, code FROM app_config_type")) {
                while (r.next()) {
                    AppConfigTypeEntity t = new AppConfigTypeEntity();
                    ReflectionTestUtils.setField(t, "id", r.getLong(1));
                    t.setCode(r.getString(2));
                    types.put(r.getLong(1), t);
                }
            }
            try (ResultSet r = s.executeQuery(
                    "SELECT id, code, enum_value, parent_object_id, type_id, position FROM app_config_object ORDER BY id")) {
                while (r.next()) {
                    AppConfigObjectEntity e = new AppConfigObjectEntity();
                    ReflectionTestUtils.setField(e, "id", r.getLong(1));
                    e.setCode(r.getString(2));
                    e.setEnumValue(r.getString(3));
                    long parent = r.getLong(4);
                    if (!r.wasNull()) parents.put(r.getLong(1), parent);
                    e.setType(types.get(r.getLong(5)));
                    int position = r.getInt(6);
                    e.setPosition(r.wasNull() ? null : position);
                    byId.put(e.getId(), e);
                }
            }
        }
        parents.forEach((child, parent) -> byId.get(child).setParentObject(byId.get(parent)));
        List<AppConfigObjectEntity> rows = List.copyOf(byId.values());
        AppConfigObjectRepository repo = mock(AppConfigObjectRepository.class);
        when(repo.findAll(any(Sort.class))).thenAnswer(a -> new ArrayList<>(rows));
        EntityTypeRegistry entityTypes = mock(EntityTypeRegistry.class);
        when(entityTypes.contains(any())).thenReturn(true);
        when(entityTypes.modelPackage()).thenReturn("model");
        return new AppConfigTreeBuilder(repo, entityTypes, MetamodelConfiguration.frameworkRegistry());
    }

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
    void theFormsAreTreesAndLoadAsTheOldBuilderBuiltThem() throws Exception {
        create(false);
        Path before = dir.resolve("before.db");
        Files.copy(db(), before);
        Map<String, DataForm> old = builder(before).buildFormsWithOldBuilder();
        // the one known difference: a Table has no type row (renderables.md RN15.16, 3-1)
        for (DataForm f : old.values()) {
            for (DataFormElement e : f.getElements().values()) {
                if (e.getType() == DataFormElementType.GRID) e.setTypeNodeId(null);
            }
        }

        Result r = run(SCRIPT.toString(), db().toString());
        assertEquals(0, r.exit(), r.out());
        assertTrue(r.out().contains("type rows: 7 moved"), r.out());
        assertTrue(r.out().contains("leftover type row ReloadOnChange (id "), r.out());
        assertTrue(r.out().contains("forms: 3 (0 already trees); 3 FormContent rows added; 7 elements moved"), r.out());
        assertTrue(r.out().contains("GRID elements: 2 became Tables; 4 rows retyped (Editable 2, EntityProviderRef 1,"
                + " ReloadOnChangeOf 1); 2 GRID type rows deleted; 1 columns numbered"), r.out());
        assertEquals(1, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0073'"));

        // type rows = descriptors (the production registry describes the form kinds since 3-2)
        for (TypeRow want : TypeRowView.of(MetamodelConfiguration.frameworkRegistry())) {
            assertEquals(want.line(), typeLine(want.code()), want.code());
        }
        assertNull(typeLine("ReloadOnChange"));

        // the shape: slots, positions per form in read order, Tables, the test range
        long content = count("SELECT id FROM app_config_object WHERE code = 'contactForm_content' AND parent_object_id = 2");
        assertTrue(content < 100000);
        assertEquals(5, count("SELECT COUNT(*) FROM app_config_object WHERE parent_object_id = " + content));
        assertEquals(3, count("SELECT position FROM app_config_object WHERE id = 5"));
        assertEquals(5, count("SELECT position FROM app_config_object WHERE id = 70"));
        assertEquals(3, count("SELECT position FROM app_config_object WHERE id = 57"));
        assertEquals(0, count("SELECT COUNT(*) FROM app_config_object WHERE id IN (41, 61)"));
        assertTrue(count("SELECT id FROM app_config_object WHERE code = 'testForm_content'") > 100004);
        assertEquals(1, count("SELECT position FROM app_config_object WHERE id = 100001"));
        assertEquals(2, count("SELECT position FROM app_config_object WHERE id = 100002"));
        assertEquals(1, count("SELECT COUNT(*) FROM app_config_object WHERE code = 'addressForm_content'"));

        AppConfigTreeBuilder.BuildResult after = builder(db()).build();
        assertEquals(List.<ConfigIssue>of(), after.issues());
        Map<String, DataForm> loaded = after.config().getDataForms();
        assertEquals(dump(old), dump(loaded));
        assertEquals(List.of("kind", "nationality", "addresses", "members", "email"),
                List.copyOf(loaded.get("contactForm").getElements().keySet()));
        assertEquals(List.of("col_country", "col_street", "col_city"), loaded.get("contactForm").getElements()
                .get("addresses").getTableColumns().stream().map(c -> c.getCode()).toList());
        for (DataForm f : loaded.values()) {
            assertEquals(List.of(), f.getFlatShapeIssues(), f.getCode());
            assertEquals(List.of(), FormChecks.check(f), f.getCode());
        }

        // once only
        Result again = run(SCRIPT.toString(), db().toString());
        assertEquals(2, again.exit(), again.out());
        assertTrue(again.out().contains("0073 is already in the ledger"), again.out());
    }

    @Test
    void aUsedLeftoverRowStaysAndADryRunWritesNothing() throws Exception {
        create(true);
        // the leftover row is used here: that row is no Input property, so the conversion stops on it
        Result r = run(SCRIPT.toString(), db().toString(), "--dry-run");
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("holds rows an Input does not hold: ['ReloadOnChange']"), r.out());
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement()) {
            s.execute("DELETE FROM app_config_object WHERE id = 90");
        }
        Result dry = run(SCRIPT.toString(), db().toString(), "--dry-run");
        assertEquals(0, dry.exit(), dry.out());
        assertTrue(dry.out().contains("DRY RUN (nothing written)"), dry.out());
        assertEquals(0, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0073'"));
        assertEquals(0, count("SELECT COUNT(*) FROM app_config_object o JOIN app_config_type t ON t.id = o.type_id"
                + " WHERE t.code = 'FormContent'"));
        assertEquals("DataFormElement|DataForm|elements|1|0|sciens.cyrodracs.appconfig.DataFormElement",
                typeLine("DataFormElement"));
    }

    @Test
    void aGridWithRowsATableDoesNotHoldStopsTheScript() throws Exception {
        create(false);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db())) {
            object(c, 49, 5L, "DataBinding", "addresses", null, null);
        }
        Result r = run(SCRIPT.toString(), db().toString());
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("GRID addresses (row 5) of form contactForm holds rows a Table does not hold:"
                + " ['DataBinding']"), r.out());
        assertEquals(0, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0073'"));
        assertEquals(41, count("SELECT id FROM app_config_object WHERE id = 41"), "nothing written");
    }

    @Test
    void theScriptNeedsItsPredecessor() throws Exception {
        create(false);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement()) {
            s.execute("DELETE FROM db_migration");
        }
        Result r = run(SCRIPT.toString(), db().toString());
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("needs 0072"), r.out());
    }
}

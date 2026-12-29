package sciens.cyrodracs.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.TypeRow;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.nio.charset.StandardCharsets;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V0076 (renderables.md RN15.13, RN15.16 "3-6 built") on a small temporary
 * database in the shape V0075 left it: the two type rows of the stored
 * reload lists are added, and every Input with a display editor becomes its
 * piece with the same id, code, position, rule and tone: a Badge with its
 * path and hint label, an Alert and a Group card with a Literal title (the
 * label) and a Field content (the binding); an Input with another editor
 * stays; a test element gets test ids. A row a piece does not hold stops the
 * script with nothing written; a dry run writes nothing; it needs V0075 and
 * runs once. The demo's real form is proven by {@code DisplayPiecesAsBeforeTest}.
 */
class DisplayElementsToPiecesScriptTest {

    private static final Path SCRIPT = Path.of("src/main/resources/db/migrations/V0076__display_elements_to_pieces.py");
    private static final Set<String> NEW_ROWS = Set.of("GroupReloadOnChangeOf", "BoxReloadOnChangeOf");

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

    private final Map<String, Long> typeIds = new HashMap<>();

    /** The type rows of today's production kinds without V0076's two, and a form tree with three display elements. */
    private void create() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE db_migration (version TEXT PRIMARY KEY, name TEXT NOT NULL, sha256 TEXT NOT NULL,"
                    + " applied_at TEXT NOT NULL)");
            s.execute("INSERT INTO db_migration VALUES ('V0075', 'input_label_type', 'x', 'now')");
            s.execute("CREATE TABLE app_config_type (id integer, code varchar(255) not null unique, is_collection boolean"
                    + " not null, is_enum boolean not null, field_name varchar(255), java_type varchar(255),"
                    + " parent_type_id bigint, primary key (id))");
            s.execute("CREATE TABLE app_config_object (id integer, code varchar(255) not null, enum_value varchar(255),"
                    + " parent_object_id bigint, type_id bigint not null, position INTEGER, primary key (id))");
            type(c, "AppConfig", null, null, false, false, "sciens.cyrodracs.appconfig.AppConfig");
            type(c, "EntityProvider", "AppConfig", "entityProviders", true, false, "sciens.cyrodracs.appconfig.EntityProvider");
            type(c, "ViewNode", "AppConfig", "viewTree", true, false, "sciens.cyrodracs.appconfig.ViewNode");
            List<TypeRow> rows = new ArrayList<>(TypeRowView.of(MetamodelConfiguration.frameworkRegistry()));
            rows.removeIf(r -> NEW_ROWS.contains(r.code()) || typeIds.containsKey(r.code()));
            while (!rows.isEmpty()) {
                int before = rows.size();
                for (TypeRow r : List.copyOf(rows)) {
                    if (r.parentCode() != null && !typeIds.containsKey(r.parentCode())) continue;
                    type(c, r.code(), r.parentCode(), r.fieldName(), r.collection(), r.enumType(), r.javaType());
                    rows.remove(r);
                }
                assertTrue(rows.size() < before, "type rows without their parent: " + rows);
            }
            object(c, 1, null, "AppConfig", "default", null, null);
            object(c, 2, 1L, "DataForm", "overview", null, 1);
            object(c, 3, 2L, "FormContent", "overview_content", null, null);
            // a Badge with a label, a tone and a rule
            object(c, 10, 3L, "DataFormElement", "kind", null, 1);
            object(c, 11, 10L, "DataFormElementType", "kind_type", "BADGE", null);
            object(c, 12, 10L, "DataBinding", "kind", null, null);
            object(c, 13, 10L, "Editable", "false", null, null);
            object(c, 14, 10L, "DataFormElementLabel", "Kind", null, null);
            object(c, 15, 10L, "DisplayTone", "kind_tone", "PRIMARY", null);
            object(c, 16, 10L, "VisibilityRule", "kind_visibility", null, null);
            object(c, 17, 16L, "VisibilityRulePath", "kind", null, null);
            // an Alert without a label
            object(c, 20, 3L, "DataFormElement", "note", null, 2);
            object(c, 21, 20L, "DataFormElementType", "note_type", "ALERT", null);
            object(c, 22, 20L, "DataBinding", "note", null, null);
            object(c, 23, 20L, "DisplayTone", "note_tone", "WARNING", null);
            // a card without a binding
            object(c, 30, 3L, "DataFormElement", "name", null, 3);
            object(c, 31, 30L, "DataFormElementType", "name_type", "CARD", null);
            object(c, 32, 30L, "Mandatory", "false", null, null);
            // an ordinary Input
            object(c, 40, 3L, "DataFormElement", "website", null, 4);
            object(c, 41, 40L, "DataFormElementType", "website_type", "INPUT_STRING", null);
            object(c, 42, 40L, "DataBinding", "website", null, null);
            // a test element
            object(c, 100000, 3L, "DataFormElement", "dot", null, 5);
            object(c, 100001, 100000L, "DataFormElementType", "dot_type", "STATUS_DOT", null);
            object(c, 100002, 100000L, "DataBinding", "active", null, null);
        }
    }

    @Test
    void theDisplayElementsBecomePiecesWithTheirLook() throws Exception {
        create();
        Result r = run(SCRIPT.toString(), db().toString());
        assertEquals(0, r.exit(), r.out());
        assertTrue(r.out().contains("type rows: 2 added (0 present)"), r.out());
        assertTrue(r.out().contains("1 Badge, 0 Chip, 1 StatusDot, 1 Alert, 1 Group made pieces"), r.out());
        assertEquals("GroupReloadOnChangeOf|Group|reloadOnChangeOf|1|0|java.lang.String", typeLine("GroupReloadOnChangeOf"));
        assertEquals("BoxReloadOnChangeOf|Box|reloadOnChangeOf|1|0|java.lang.String", typeLine("BoxReloadOnChangeOf"));

        // the Badge keeps id, code, position, rule and tone; path and hint label are new; the Input rows are gone
        assertEquals("Badge|kind|3|1", node(10));
        assertEquals(List.of("BadgePath kind", "BadgeTone kind_tone PRIMARY", "LayoutHints kind_hints",
                "VisibilityRule kind_visibility"), kids(10));
        assertEquals(List.of("LayoutHintsLabel Kind"), kids(id("kind_hints")));
        assertEquals(List.of("VisibilityRulePath kind"), kids(16));
        // the Alert: title = the code (no label), content = a Field on the binding
        assertEquals("Alert|note|3|2", node(20));
        assertEquals(List.of("AlertContent note_content", "AlertTitle note_title", "AlertTone note_tone WARNING"), kids(20));
        assertEquals(List.of("Literal note_label"), kids(id("note_title")));
        assertEquals(List.of("LiteralValue note"), kids(id("note_label")));
        assertEquals(List.of("FieldPath note"), kids(id("note_value")));
        // the card: a Group, its binding the code
        assertEquals("Group|name|3|3", node(30));
        assertEquals(List.of("FieldPath name"), kids(id("name_value")));
        // the ordinary Input stays
        assertEquals("DataFormElement|website|3|4", node(40));
        // the test element's new rows have test ids
        assertEquals("StatusDot|dot|3|5", node(100000));
        assertTrue(count("SELECT min(id) FROM app_config_object WHERE parent_object_id = 100000"
                + " AND code IN ('active', 'dot_hints')") >= 100000);
        assertEquals(0, count("SELECT COUNT(*) FROM app_config_object o JOIN app_config_type t ON t.id = o.type_id"
                + " WHERE t.code = 'DataFormElementType' AND o.enum_value IN ('ALERT','BADGE','CHIP','CARD','STATUS_DOT')"));
        assertEquals(1, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0076'"));

        Result again = run(SCRIPT.toString(), db().toString());
        assertEquals(2, again.exit(), again.out());
        assertTrue(again.out().contains("already in the ledger"), again.out());
    }

    @Test
    void aRowAPieceDoesNotHoldStopsTheScriptAndADryRunWritesNothing() throws Exception {
        create();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db())) {
            object(c, 18, 10L, "EntityProviderRef", "allKinds", null, null);
        }
        Result r = run(SCRIPT.toString(), db().toString());
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("display element kind (row 10) holds rows a Badge does not hold: ['EntityProviderRef']"),
                r.out());
        assertEquals("DataFormElement|kind|3|1", node(10), "nothing written");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement()) {
            s.execute("DELETE FROM app_config_object WHERE id = 18");
        }
        Result dry = run(SCRIPT.toString(), db().toString(), "--dry-run");
        assertEquals(0, dry.exit(), dry.out());
        assertTrue(dry.out().contains("DRY RUN (nothing written)"), dry.out());
        assertEquals("DataFormElement|kind|3|1", node(10));
        assertNull(typeLine("GroupReloadOnChangeOf"));
        assertEquals(0, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0076'"));
    }

    @Test
    void theScriptNeedsItsPredecessor() throws Exception {
        create();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement()) {
            s.execute("DELETE FROM db_migration");
        }
        Result r = run(SCRIPT.toString(), db().toString());
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("needs 0075"), r.out());
    }

    // ---- helpers ----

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

    private long id(String code) throws SQLException {
        return count("SELECT id FROM app_config_object WHERE code = '" + code + "'");
    }

    /** {@code type|code|parent|position} of row [id]. */
    private String node(long id) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT t.code || '|' || o.code || '|' || o.parent_object_id || '|'"
                     + " || coalesce(o.position, '-') FROM app_config_object o JOIN app_config_type t ON t.id = o.type_id"
                     + " WHERE o.id = " + id)) {
            return r.next() ? r.getString(1) : null;
        }
    }

    /** The children of row [parent] as {@code type code [enum]}, sorted. */
    private List<String> kids(long parent) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT t.code || ' ' || o.code || coalesce(' ' || o.enum_value, '')"
                     + " FROM app_config_object o JOIN app_config_type t ON t.id = o.type_id"
                     + " WHERE o.parent_object_id = " + parent + " ORDER BY 1")) {
            while (r.next()) out.add(r.getString(1));
        }
        return out;
    }

    private String typeLine(String code) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db()); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT t.code || '|' || coalesce(p.code, '-') || '|' || t.field_name || '|'"
                     + " || t.is_collection || '|' || t.is_enum || '|' || t.java_type FROM app_config_type t"
                     + " LEFT JOIN app_config_type p ON p.id = t.parent_type_id WHERE t.code = '" + code + "'")) {
            return r.next() ? r.getString(1) : null;
        }
    }
}

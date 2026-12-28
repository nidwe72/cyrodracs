package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.service.LabelRenderer;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The converter V0071 (renderables.md RN11, phase 1a-6): every template form
 * of the demo dump and the photracs databases gives the expected tree
 * ({@code --convert}, no database), refusals name the construct, and on a
 * small temporary database (built with V0069 and V0070 first) the written rows
 * load with the generic loader into trees that render every record exactly as
 * the template does ({@link TreeTemplateCheck}); a refused template stays
 * without a tree, a dry run writes nothing, the script runs once.
 */
class RendererTemplatesToTreesScriptTest {

    private static final Path FOLDER = Path.of("src/main/resources/db/migrations");
    private static final Path SCRIPT = FOLDER.resolve("V0071__renderer_templates_to_trees.py");

    /** Every distinct template of the demo dump and photracs' snapshot and dev DB (2026-12-28), with its tree. */
    private static final Map<String, String> FORMS = new LinkedHashMap<>();

    static {
        FORMS.put("{{name}}", "Field name (name)");
        FORMS.put("{{company.name}}", "Field company_name (company.name)");
        FORMS.put("{{name}} ({{code}})",
                "Field name (name) · Literal lit1 \" (\" · Field code (code) · Literal lit2 \")\"");
        FORMS.put("{{country}} {{number}}", "Field country (country) · Literal lit1 \" \" · Field number (number)");
        FORMS.put("{{shutter.name}} · {{size}}",
                "Field shutter_name (shutter.name) · Literal lit1 \" · \" · Field size (size)");
        FORMS.put("{{series.name}} · {{year}} ({{series.organiser.name}})",
                "Field series_name (series.name) · Literal lit1 \" · \" · Field year (year) · Literal lit2 \" (\""
                + " · Field series_organiser_name (series.organiser.name) · Literal lit3 \")\"");
        FORMS.put("{{construction.name}} · surface {{surfaceIndex}}",
                "Field construction_name (construction.name) · Literal lit1 \" · \" · Text surface \"surface {surfaceIndex}\"");
        FORMS.put("{{#company}}{{company.name}}{{/company}}", "OptionalGroup company [Field company_name (company.name)]");
        FORMS.put("{{name}}{{#producer.company}} ({{producer.company.name}}){{/producer.company}}",
                "Field name (name) · OptionalGroup producer_company [Literal lit1 \" (\""
                + " · Field producer_company_name (producer.company.name) · Literal lit2 \")\"]");
        FORMS.put("{{name}}{{#fromEarliest}} ({{fromEarliest}}){{/fromEarliest}}",
                "Field name (name) · OptionalGroup fromEarliestGroup [Literal lit1 \" (\" · Field fromEarliest (fromEarliest)"
                + " · Literal lit2 \")\"]");
        FORMS.put("{{model.name}}{{#name}} · {{name}}{{/name}}",
                "Field model_name (model.name) · OptionalGroup nameGroup [Literal lit1 \" · \" · Field name (name)]");
        FORMS.put("{{#version}}{{version.model.name}}{{/version}}{{#mount}} ({{mount.name}}){{/mount}}",
                "OptionalGroup version [Field version_model_name (version.model.name)] · OptionalGroup mount"
                + " [Literal lit1 \" (\" · Field mount_name (mount.name) · Literal lit2 \")\"]");
        // metamodel.md MM5, exactly
        FORMS.put("{{street}}, {{postalCode}} {{city}}{{#country}} ({{country.code}}){{/country}}{{^country}} (no country){{/country}}",
                "Field street (street) · Literal lit1 \", \" · Field postalCode (postalCode) · Literal lit2 \" \""
                + " · Field city (city) · OptionalGroup country [Literal lit3 \" (\" · Field country_code (country.code)"
                + " · Literal lit4 \")\"] · OptionalGroup noCountry if not country (rule) [Literal lit5 \" (\""
                + " · Text no \"no country\" · Literal lit6 \")\"]");
        // RN11: "Now" becomes a Range year with the open-end word
        FORMS.put("{{#company}}{{company.name}}{{#company.foundedYear}} ({{company.foundedYear}}-{{#company.closedYear}}"
                + "{{company.closedYear}}{{/company.closedYear}}{{^company.closedYear}}Now{{/company.closedYear}})"
                + "{{/company.foundedYear}}{{/company}}",
                "OptionalGroup company [Field company_name (company.name) · OptionalGroup company_foundedYearGroup"
                + " [Literal lit1 \" (\" · Range company_foundedYear (company.foundedYear .. company.closedYear year"
                + " separator \"-\" openEnd \"Now\") · Literal lit2 \")\"]]");
        // forms not in the databases
        FORMS.put("{{#a}} on{{/a}}", "OptionalGroup a if a (rule) [Literal lit1 \" \" · Text on \"on\"]");
        FORMS.put("{{#a}}{{/a}}{{x}}", "Field x (x)");
        FORMS.put("{{price}}-{{#max}}{{max}}{{/max}}{{^max}}more{{/max}}",
                "Field price (price) · Literal lit1 \"-\" · OptionalGroup maxGroup [Field max (max)]"
                + " · OptionalGroup noMax if not max (rule) [Text more \"more\"]");
        FORMS.put("from {{price}} or more", "Text from \"from {price}\" · Literal lit1 \" \" · Text or \"or more\"");
    }

    private static final Map<String, String> REFUSED = Map.of(
            "{{{x}}}", "triple braces",
            "{{&x}}", "the tag {{&x}}",
            "{{!note}}", "the tag {{!note}}",
            "{{> part}}", "the tag {{> part}}",
            "{{.}}", "is not a path",
            "{{#a}}x", "the section a is not closed",
            "{{#a}}{{/b}}", "{{/b}} closes no open section",
            "{{#company}}{{name}}{{/company}}", "{{name}} inside the section {{#company}}",
            "a {b} c{{x}}", "braces in the words",
            "{{x", "an unclosed tag");

    @TempDir
    Path dir;

    private static Result run(String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("python3"));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(1, TimeUnit.MINUTES));
        return new Result(p.exitValue(), out);
    }

    private record Result(int exit, String out) {}

    @Test
    void everyTemplateFormGivesItsTree() throws Exception {
        for (var e : FORMS.entrySet()) {
            Result r = run(SCRIPT.toString(), "--convert", e.getKey());
            assertEquals(0, r.exit(), r.out());
            assertEquals(e.getValue(), r.out().strip(), e.getKey());
        }
    }

    @Test
    void whatItCannotConvertIsRefusedByName() throws Exception {
        for (var e : REFUSED.entrySet()) {
            Result r = run(SCRIPT.toString(), "--convert", e.getKey());
            assertTrue(r.out().startsWith("refused: ") && r.out().contains(e.getValue()), e.getKey() + " -> " + r.out());
        }
    }

    // ---- on a database ----

    private String url() {
        return "jdbc:sqlite:" + dir.resolve("t.db");
    }

    /** A database as V0068 left it (the types the scripts need), with renderers, then V0069 and V0070. */
    private void create() throws Exception {
        try (Connection c = DriverManager.getConnection(url()); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE db_migration (version TEXT PRIMARY KEY, name TEXT NOT NULL, sha256 TEXT NOT NULL,"
                    + " applied_at TEXT NOT NULL)");
            s.execute("INSERT INTO db_migration VALUES ('V0068', 'display_tone_type', 'x', 'now')");
            s.execute("CREATE TABLE app_config_type (id integer, code varchar(255) not null unique, is_collection boolean"
                    + " not null, is_enum boolean not null, field_name varchar(255), java_type varchar(255),"
                    + " parent_type_id bigint, primary key (id))");
            s.execute("CREATE TABLE app_config_object (id integer, code varchar(255) not null, enum_value varchar(255),"
                    + " parent_object_id bigint, type_id bigint not null, primary key (id))");
            s.execute("INSERT INTO app_config_type VALUES (1, 'AppConfig', 0, 0, NULL, NULL, NULL),"
                    + " (2, 'EntityRenderer', 1, 0, 'entityRenderers', 'sciens.cyrodracs.appconfig.EntityRenderer', 1),"
                    + " (3, 'EntityRendererEntityType', 0, 1, 'entityType', 'java.lang.String', 2),"
                    + " (4, 'EntityRendererTemplate', 0, 0, 'template', 'java.lang.String', 2),"
                    + " (5, 'EntityRendererSearchField', 1, 0, 'searchFields', 'java.lang.String', 2),"
                    + " (6, 'DataFormElement', 1, 0, 'elements', 'x', NULL),"
                    + " (7, 'VisibilityRule', 0, 0, 'visibilityRule', 'sciens.cyrodracs.appconfig.VisibilityRule', 6),"
                    + " (8, 'VisibilityExpressionRef', 0, 0, 'expressionRef', 'java.lang.String', 7)");
            s.execute("INSERT INTO app_config_object VALUES (1, 'appConfig', NULL, NULL, 1)");
            renderer(s, 10, "addressCaption", "ADDRESS", FORMS.keySet().stream()
                    .filter(t -> t.startsWith("{{street}}")).findFirst().orElseThrow());
            s.execute("INSERT INTO app_config_object VALUES (15, 'city', NULL, 10, 5)"); // a search field first
            renderer(s, 20, "eventCaption", "EVENT", FORMS.keySet().stream()
                    .filter(t -> t.contains("Now")).findFirst().orElseThrow());
            renderer(s, 30, "odd", "EVENT", "{{#company}}{{name}}{{/company}}");
            s.execute("INSERT INTO app_config_object VALUES (40, 'noTemplate', NULL, 1, 2)");
        }
        for (String v : List.of("V0069__renderer_types_and_position.py", "V0070__empty_texts_to_null.py")) {
            Result r = run(FOLDER.resolve(v).toString(), dir.resolve("t.db").toString());
            assertEquals(0, r.exit(), r.out());
        }
    }

    private static void renderer(Statement s, int id, String code, String type, String template) throws SQLException {
        s.execute("INSERT INTO app_config_object VALUES (" + id + ", '" + code + "', NULL, 1, 2)");
        s.execute("INSERT INTO app_config_object VALUES (" + (id + 1) + ", '" + type + "', '" + type + "', " + id + ", 3)");
        s.execute("INSERT INTO app_config_object VALUES (" + (id + 2) + ", '" + template.replace("'", "''") + "', NULL, "
                + id + ", 4)");
    }

    private long count(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url()); Statement s = c.createStatement();
             ResultSet r = s.executeQuery(sql)) {
            return r.getLong(1);
        }
    }

    /** The renderer's rows as the generic loader reads them, in sibling order. */
    private EntityRenderer load(long rendererId) throws SQLException {
        MemoryRows rows = new MemoryRows();
        try (Connection c = DriverManager.getConnection(url()); Statement s = c.createStatement()) {
            List<Long> parents = new ArrayList<>(List.of(rendererId));
            rows.add(rendererId, null, "EntityRenderer", code(s, rendererId));
            while (!parents.isEmpty()) {
                List<Long> next = new ArrayList<>();
                for (Long parent : parents) {
                    try (ResultSet r = s.getConnection().createStatement().executeQuery(
                            "SELECT o.id, o.code, o.enum_value, t.code FROM app_config_object o JOIN app_config_type t"
                            + " ON t.id = o.type_id WHERE o.parent_object_id = " + parent
                            + " ORDER BY o.position IS NULL, o.position, o.id")) {
                        while (r.next()) {
                            rows.add(r.getLong(1), parent, r.getString(4), r.getString(2), r.getString(3));
                            next.add(r.getLong(1));
                        }
                    }
                }
                parents = next;
            }
        }
        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(MetamodelConfiguration.frameworkRegistry(),
                MemoryRows.VALUE_SETS).load(EntityRenderer.class, rows.get(rendererId), rows);
        assertEquals(List.of(), loaded.issues());
        assertEquals(List.of(), RendererChecks.check(loaded.root()));
        return loaded.root();
    }

    private static String code(Statement s, long id) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT code FROM app_config_object WHERE id = " + id)) {
            return r.getString(1);
        }
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void theWrittenTreesRenderEveryRecordAsTheTemplate() throws Exception {
        create();
        Result r = run(SCRIPT.toString(), dir.resolve("t.db").toString());
        assertEquals(0, r.exit(), r.out());
        assertTrue(r.out().contains("converted addressCaption: Field street (street)"), r.out());
        assertTrue(r.out().contains("REFUSED odd: {{name}} inside the section {{#company}}"), r.out());
        assertTrue(r.out().contains("2 converted (41 rows), 1 refused (odd), 0 skipped"), r.out());
        assertEquals(1, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0071'"));
        // the template stays; the refused renderer has no pieces
        assertEquals(3, count("SELECT COUNT(*) FROM app_config_object WHERE type_id = 4"));
        assertEquals(0, count("SELECT COUNT(*) FROM app_config_object WHERE parent_object_id = 30 AND position IS NOT NULL"));
        // the pieces follow the search field (one numbering per parent, 1a-0)
        assertEquals(2, count("SELECT MIN(position) FROM app_config_object WHERE parent_object_id = 10"
                + " AND code <> 'city' AND position IS NOT NULL"));

        EntityRenderer address = load(10);
        address.setTemplate(FORMS.keySet().stream().filter(t -> t.startsWith("{{street}}")).findFirst().orElseThrow());
        EntityRenderer event = load(20);
        event.setTemplate(FORMS.keySet().stream().filter(t -> t.contains("Now")).findFirst().orElseThrow());

        List<Object> addresses = List.of(
                map("street", "Ring 1", "postalCode", "1010", "city", "Wien", "country", map("code", "AT")),
                map("street", "Ring 1", "postalCode", "1010", "city", "Wien", "country", null),
                map("street", null, "postalCode", null, "city", "Graz", "country", map("code", null)));
        List<Object> events = List.of(
                map("company", map("name", "Leica", "foundedYear", 1950, "closedYear", null)),
                map("company", map("name", "Exakta", "foundedYear", 1912, "closedYear", 1990)),
                map("company", map("name", "Nikon", "foundedYear", null, "closedYear", null)),
                map("company", null));
        TreeTemplateCheck check = new TreeTemplateCheck(new LabelRenderer());
        TreeTemplateCheck.Report report = check.check(List.of(address, event),
                type -> type.equals("ADDRESS") ? addresses : events);
        // the one difference RN11 accepts: a section whose reference is set but whose values are all empty
        // shows its Literals in the template (" ()"), the optional group disappears (RN2.3, P1 A); the gate
        // (1a-7) lists such records, the data decides
        assertEquals(List.of("addressCaption #2: template ',  Graz ()', tree ',  Graz'"),
                report.differences().stream().map(Object::toString).toList(), report.summary());
        assertEquals(2, report.renderers());
        assertEquals(7, report.records());
        assertEquals("Leica (1950-Now)", new RenderService().render(event, events.get(0), RenderContext.PLAIN).plain());
        assertEquals("Exakta (1912-1990)", new RenderService().render(event, events.get(1), RenderContext.PLAIN).plain());
        assertEquals("Ring 1, 1010 Wien (no country)",
                new RenderService().render(address, addresses.get(1), RenderContext.PLAIN).plain());

        Result again = run(SCRIPT.toString(), dir.resolve("t.db").toString());
        assertEquals(2, again.exit(), again.out());
        assertTrue(again.out().contains("already in the ledger"), again.out());
    }

    @Test
    void aDryRunWritesNothingAndItNeedsItsPredecessor() throws Exception {
        create();
        long rows = count("SELECT COUNT(*) FROM app_config_object");
        Result dry = run(SCRIPT.toString(), dir.resolve("t.db").toString(), "--dry-run");
        assertEquals(0, dry.exit(), dry.out());
        assertTrue(dry.out().contains("DRY RUN") && dry.out().contains("2 converted"), dry.out());
        assertEquals(rows, count("SELECT COUNT(*) FROM app_config_object"));
        assertEquals(0, count("SELECT COUNT(*) FROM db_migration WHERE version = 'V0071'"));

        try (Connection c = DriverManager.getConnection(url()); Statement s = c.createStatement()) {
            s.execute("DELETE FROM db_migration WHERE version = 'V0070'");
        }
        Result r = run(SCRIPT.toString(), dir.resolve("t.db").toString());
        assertEquals(2, r.exit(), r.out());
        assertTrue(r.out().contains("needs 0070"), r.out());
    }

    @Test
    void theCheckReportsADifferenceAndARendererWithoutTree() {
        EntityRenderer tree = new EntityRenderer();
        tree.setCode("caption");
        tree.setEntityType("EVENT");
        tree.setTemplate("{{name}} ({{year}})");
        Field name = new Field();
        name.setCode("name");
        name.setPath("name");
        tree.setChildren(List.of(name));
        EntityRenderer bare = new EntityRenderer();
        bare.setCode("bare");
        bare.setEntityType("EVENT");
        bare.setTemplate("{{name}}");
        TreeTemplateCheck.Report report = new TreeTemplateCheck(new LabelRenderer())
                .check(List.of(tree, bare), type -> List.of(map("id", 7, "name", "Jazz", "year", 2026)));
        assertEquals(List.of("bare"), report.withoutTree());
        assertEquals(1, report.differences().size());
        assertEquals("caption id 7: template 'Jazz (2026)', tree 'Jazz'", report.differences().get(0).toString());
    }
}

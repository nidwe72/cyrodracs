package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.EachTest.each;
import static sciens.cyrodracs.renderer.EachTest.empty;
import static sciens.cyrodracs.renderer.RefsTest.named;
import static sciens.cyrodracs.renderer.RendererKindsTest.field;
import static sciens.cyrodracs.renderer.RendererKindsTest.literal;

/**
 * Each shown as a read-only table (renderables.md RN2.4, RN2.8, P28 A, P41 A;
 * phase 3-8, RN15.16 "3-8 built"): the columns as the Table's column records
 * (codes {@code EachColumn…}), loading from rows, a row per item and a cell per
 * column (a Field on the key, or the column's renderer on the record at the
 * key, else on the item), one cell with the item renderer's drawing without
 * columns, the maximum and the more words, the empty slot, the plain string,
 * the collect phase for a column's renderer and the checker.
 */
class EachTableTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private final MetamodelRegistry registry = MetamodelConfiguration.frameworkRegistry();

    public static class Org {
        public Long id;
        public String name;

        Org(long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
    }

    public static class City {
        public Long id;
        public String name;
        public boolean loaded = true;

        City(long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() { return id; }
        public String getName() {
            if (!loaded) throw new IllegalStateException("City " + id + " read before it was loaded");
            return name;
        }
    }

    public static class Addr {
        public Long id;
        public Org org;
        public String kind;
        public String street;
        public City city;

        Addr(long id, Org org, String kind, String street, City city) {
            this.id = id;
            this.org = org;
            this.kind = kind;
            this.street = street;
            this.city = city;
        }

        public Long getId() { return id; }
        public Org getOrg() { return org; }
        public String getKind() { return kind; }
        public String getStreet() { return street; }
        public City getCity() { return city; }
    }

    private final Org federation = new Org(1, "Austrian Chess Federation");
    private final Org club = new Org(3, "Chess Club Graz");
    private final Org lukas = new Org(20, "Leitner, Lukas");
    private final City wien = new City(7, "Wien");
    private final City graz = new City(8, "Graz");

    private final List<Object> pool = List.of(
            new Addr(1, federation, "Office", "Prinz-Eugen-Straße 12", wien),
            new Addr(2, federation, "Post", "Postfach 7", wien),
            new Addr(3, club, "Club", "Sporgasse 3", graz));

    /** One address as a line: street, city. */
    private final EntityRenderer addressLine = named("addressLine", "ADDR", field("street", 1),
            literal(", ", 2), field("city.name", 3));
    /** A city in capitals: a renderer a column names. */
    private final EntityRenderer cityBadge = named("cityBadge", "CITY", badgeOn("name"));

    private static Badge badgeOn(String path) {
        Badge b = new Badge();
        b.setCode("cityName");
        b.setPath(path);
        return b;
    }

    static TableColumn column(String code, String key, String header, String renderer) {
        TableColumn c = new TableColumn();
        c.setCode(code);
        c.setKey(key);
        c.setHeader(header);
        c.setEntityRendererRef(renderer);
        return c;
    }

    private static Each table(TableColumn... columns) {
        Each e = each("addresses", "Addr.org", "addressLine");
        e.setShowAs(EachShowAs.table);
        e.setColumns(new ArrayList<>(List.of(columns)));
        return e;
    }

    private static Function<String, EntityRenderer> lookup(EntityRenderer... renderers) {
        Map<String, EntityRenderer> map = new LinkedHashMap<>();
        for (EntityRenderer r : renderers) map.put(r.getCode(), r);
        return map::get;
    }

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx, List<Object> pool,
                                EntityRenderer... others) {
        return new RenderService().withRenderers(lookup(others))
                .renderAll(r, List.of(record), ctx, GB, RenderCollector.RecordLoader.inMemory(pool)).get(0);
    }

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx, EntityRenderer... others) {
        return render(r, record, ctx, pool, others);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> eachJson(RenderResult result, int index) {
        return (Map<String, Object>) ((List<Object>) result.filled().toJson().get("children")).get(index);
    }

    // ---- loading (V0078) ----

    @Test
    void loadsATableWithItsColumnsFromRows() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "contactAddresses");
        var e = rows.add(2, r, "Each", "addresses");
        rows.add(3, e, "EachPath", "Addr.org");
        rows.add(4, e, "EachRenderer", "addressLine");
        rows.add(5, e, "EachShowAs", "table", "table");
        var street = rows.add(6, e, "EachColumn", "col_street");
        rows.add(7, street, "EachColumnKey", "street");
        rows.add(8, street, "EachColumnHeader", "Street");
        var city = rows.add(9, e, "EachColumn", "col_city");
        rows.add(10, city, "EachColumnKey", "city");
        rows.add(11, city, "EachColumnRendererRef", "cityBadge");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        Each each = (Each) loaded.root().getChildren().get(0);
        assertEquals(EachShowAs.table, each.getShowAs());
        assertEquals(List.of("col_street:street:Street:null", "col_city:city:null:cityBadge"),
                each.getColumns().stream().map(c -> c.getCode() + ":" + c.getKey() + ":" + c.getHeader() + ":"
                        + c.getEntityRendererRef()).toList(), "the Table's column records, in position order");
        assertEquals(List.of(), RendererChecks.check(loaded.root()));
    }

    // ---- drawing ----

    @Test
    void aRowPerItemAndACellPerColumnWithTheColumnsHeaders() {
        EntityRenderer r = named("contactAddresses", "ORG", table(
                column("col_kind", "kind", "Kind", null),
                column("col_street", "street", null, null),
                column("col_city", "city", "City", "cityBadge")));
        RenderResult result = render(r, federation, RenderContext.CELL, addressLine, cityBadge);
        Map<String, Object> json = eachJson(result, 0);
        assertEquals("table", json.get("showAs"));
        assertEquals(List.of(Map.of("code", "col_kind", "header", "Kind"), Map.of("code", "col_street",
                "header", "street"), Map.of("code", "col_city", "header", "City")), json.get("columns"),
                "the stored header, else the key");
        List<?> rows = (List<?>) json.get("children");
        assertEquals(2, rows.size(), "one row per item, in the item renderer's order (by id)");
        Map<?, ?> first = (Map<?, ?>) rows.get(0);
        assertEquals("tableRow", first.get("kind"));
        List<?> cells = (List<?>) first.get("children");
        assertEquals(3, cells.size());
        assertEquals(Map.of("kind", "tableCell", "column", "col_kind", "children", List.of("Office")), cells.get(0));
        assertEquals(List.of("Prinz-Eugen-Straße 12"), ((Map<?, ?>) cells.get(1)).get("children"));
        Map<?, ?> badge = (Map<?, ?>) ((List<?>) ((Map<?, ?>) cells.get(2)).get("children")).get(0);
        assertEquals("Badge", badge.get("kind"), "a column with a renderer draws the record at its key with it");
        assertEquals(List.of("Wien"), badge.get("children"));
        assertEquals("Office · Prinz-Eugen-Straße 12 · Wien, Post · Postfach 7 · Wien", result.plain(),
                "RN7.2: rows joined with the separator, a row's cells with \" · \"");
        Filled row = (Filled) ((Filled) result.filled().getChildren().get(0)).getChildren().get(0);
        assertEquals(new Filled.Origin("ADDR", 1L), row.getOrigin(), "RN8: a row keeps its item's record");
    }

    @Test
    void withoutColumnsEveryRowHoldsTheItemRenderersDrawing() {
        EntityRenderer r = named("contactAddresses", "ORG", table());
        Map<String, Object> json = eachJson(render(r, federation, RenderContext.PAGE, addressLine), 0);
        assertEquals(List.of(), json.get("columns"), "no columns: no header row");
        List<?> rows = (List<?>) json.get("children");
        assertEquals(List.of(Map.of("kind", "tableCell", "children", List.of("Prinz-Eugen-Straße 12, Wien"))),
                ((Map<?, ?>) rows.get(0)).get("children"));
    }

    @Test
    void aColumnRendererOnAValueThatIsNoRecordDrawsTheItemItself() {
        EntityRenderer r = named("contactAddresses", "ORG", table(column("col_line", "street", "Address",
                "addressLine")));
        List<?> rows = (List<?>) eachJson(render(r, club, RenderContext.CELL, addressLine), 0).get("children");
        assertEquals(List.of(Map.of("kind", "tableCell", "column", "col_line", "children",
                List.of("Sporgasse 3, Graz"))), ((Map<?, ?>) rows.get(0)).get("children"));
    }

    @Test
    void atMostMaxRowsThenTheMoreWordsAndTheEmptySlot() {
        Each e = table(column("col_street", "street", "Street", null));
        e.setMax(1);
        e.setEmpty(empty("addresses_empty", literal("no addresses", 9)));
        EntityRenderer r = named("contactAddresses", "ORG", e);
        RenderResult result = render(r, federation, RenderContext.CELL, addressLine);
        Map<String, Object> json = eachJson(result, 0);
        assertEquals(1, ((List<?>) json.get("children")).size());
        assertEquals("+1 more", json.get("more"));
        assertEquals("Prinz-Eugen-Straße 12 +1 more", result.plain());
        RenderResult none = render(r, lukas, RenderContext.CELL, addressLine);
        Map<String, Object> emptyJson = eachJson(none, 0);
        assertEquals("EachEmpty", ((Map<?, ?>) ((List<?>) emptyJson.get("children")).get(0)).get("kind"));
        assertEquals("no addresses", none.plain());
    }

    @Test
    void theCollectPhaseLoadsTheRecordsAColumnDraws() {
        City unloaded = new City(9, "Linz");
        unloaded.loaded = false;
        Org karl = new Org(12, "Berger, Karl");
        List<Object> withProxy = new ArrayList<>(pool);
        withProxy.add(new Addr(4, karl, "Home", "Hauptplatz 1", unloaded));
        List<Object> loads = new ArrayList<>();
        RenderCollector.RecordLoader loader = new RenderCollector.RecordLoader() {
            final RenderCollector.RecordLoader inner = RenderCollector.RecordLoader.inMemory(withProxy);

            @Override
            public boolean isLoaded(Object record) {
                return !(record instanceof City c) || c.loaded;
            }

            @Override
            public int load(java.util.Collection<?> records) {
                loads.addAll(records);
                for (Object o : records) if (o instanceof City c) c.loaded = true;
                return 1;
            }

            @Override
            public int loadChildren(ReversePath path, java.util.Collection<?> parents, RelatedChildren into) {
                return inner.loadChildren(path, parents, into);
            }
        };
        EntityRenderer r = named("contactAddresses", "ORG", table(column("col_city", "city", "City", "cityBadge")));
        RenderResult result = new RenderService().withRenderers(lookup(addressLine, cityBadge))
                .renderAll(r, List.of(karl), RenderContext.CELL, GB, loader).get(0);
        assertEquals(List.of(unloaded), loads, "the city the column draws is loaded before filling");
        assertEquals("Linz", result.plain());
    }

    // ---- checker ----

    @Test
    void theCheckerNamesUnknownColumnRenderersAndUnusedColumns() {
        Each e = table(column("col_city", "city", "City", "nowhere"));
        EntityRenderer r = named("contactAddresses", "ORG", e);
        List<String> codes = RendererChecks.checkEaches(List.of(r, addressLine), null).stream()
                .map(ConfigIssue::code).toList();
        assertTrue(codes.contains("EACH_UNKNOWN_RENDERER"), codes.toString());
        e.setShowAs(EachShowAs.chips);
        e.getColumns().get(0).setEntityRendererRef(null);
        codes = RendererChecks.checkEaches(List.of(r, addressLine), null).stream()
                .map(ConfigIssue::code).toList();
        assertEquals(List.of("EACH_COLUMNS_UNUSED"), codes);
    }
}

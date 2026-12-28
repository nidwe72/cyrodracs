package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.renderer.format.Format;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * The render service of step 1a (renderables.md RN2.3, RN2.9, RN3, RN4,
 * RN7.2, RN8; phase 1a-3): text runs, optional groups, path rules, the
 * contexts cell and plain, the Filled JSON and the transport shape.
 */
class RenderServiceTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private final RenderService service = new RenderService();

    /** A record with the demo's names (the running example's Event and an address). */
    public static class Rec {
        public String name;
        public String street;
        public String postalCode;
        public String city;
        public Rec country;
        public String code;
        public Integer year;
        public BigDecimal price;
        public BigDecimal maxPrice;
        public String currency;
        public String note;
        public Boolean active;

        public String getName() { return name; }
        public String getStreet() { return street; }
        public String getPostalCode() { return postalCode; }
        public String getCity() { return city; }
        public Rec getCountry() { return country; }
        public String getCode() { return code; }
        public Integer getYear() { return year; }
        public BigDecimal getPrice() { return price; }
        public BigDecimal getMaxPrice() { return maxPrice; }
        public String getCurrency() { return currency; }
        public String getNote() { return note; }
        public Boolean getActive() { return active; }
    }

    private static Rec event(String name, Integer year, String price, String maxPrice) {
        Rec r = new Rec();
        r.name = name;
        r.year = year;
        r.price = price == null ? null : new BigDecimal(price);
        r.maxPrice = maxPrice == null ? null : new BigDecimal(maxPrice);
        return r;
    }

    private static Field field(String path, Format format) {
        Field f = RendererKindsTest.field(path, 0);
        f.setFormat(format);
        return f;
    }

    private String plain(EntityRenderer renderer, Object record) {
        return service.render(renderer, record, RenderContext.PLAIN, GB).plain();
    }

    // ---- text runs (RN2.1, RN2.9) ----

    @Test
    void wordPiecesJoinIntoOneRunWithoutGaps() {
        EntityRenderer r = renderer(field("name", Format.asIs), literal(" · ", 1), field("year", Format.year));
        RenderResult result = service.render(r, event("Jazz Nights", 2026, null, null), RenderContext.PLAIN, GB);
        assertEquals("Jazz Nights · 2026", result.plain());
        assertEquals(List.of("Jazz Nights · 2026"), result.filled().getChildren(), "one text run");
        assertEquals("Jazz Nights · ", plain(r, event("Jazz Nights", null, null, null)),
                "an empty value outside a group: as the template, the Literal stays");
    }

    @Test
    void aTextFillsItsPlaceholdersWithFormats() {
        Text t = text("from {price:money} in {year} ({maxPrice:decimal:0.0})", 1);
        assertEquals("from €12.50 in 2026 (20.0)", plain(renderer(t), event("x", 2026, "12.5", "20")));
        assertEquals("from  in  ()", plain(renderer(t), event("x", null, null, null)),
                "outside a group a Text keeps its words");
    }

    @Test
    void aRangeAndTheMoneyCurrency() {
        Range range = range("price", "maxPrice", 1);
        range.setFormat(Format.money);
        assertEquals("€12.00–20.00", plain(renderer(range), event("x", null, "12", "20")));
        range.setCurrency("USD");
        assertEquals("US$12.00", plain(renderer(range), event("x", null, "12", null)));
        range.setCurrencyPath("currency");
        Rec rec = event("x", null, "12", null);
        rec.currency = "GBP";
        assertEquals("£12.00", plain(renderer(range), rec), "the record's currency wins");
        rec.currency = null;
        assertEquals("US$12.00", plain(renderer(range), rec), "no currency on the record: the piece's");
        range.setCurrency(null);
        assertEquals("€12.00", plain(renderer(range), rec), "neither: the app's default");
    }

    // ---- optional groups (RN2.3) ----

    @Test
    void aGroupDisappearsWhenItsValuePiecesAreEmpty() {
        EntityRenderer r = renderer(field("name", null),
                group("company", literal(" (", 1), field("country.code", null), literal(")", 2)));
        Rec leica = event("Leica", null, null, null);
        assertEquals("Leica", plain(r, leica), "no country: the Literals do not keep the group");
        leica.country = new Rec();
        assertEquals("Leica", plain(r, leica), "a country without a code: still empty");
        leica.country.code = "DE";
        assertEquals("Leica (DE)", plain(r, leica));
    }

    @Test
    void aTextCountsWhenAPlaceholderGivesWordsAndNestedGroupsCountByTheirOwn() {
        EntityRenderer r = renderer(field("name", null),
                group("outer", literal(" [", 1),
                        group("inner", text("since {year}", 2)),
                        literal("]", 3)));
        assertEquals("Club", plain(r, event("Club", null, null, null)));
        assertEquals("Club [since 1921]", plain(r, event("Club", 1921, null, null)));
    }

    @Test
    void aGroupWithoutValuePiecesIsDecidedByItsRule() {
        OptionalGroup noCountry = group("noCountry", literal(" (", 1), text("no country", 2), literal(")", 3));
        VisibilityRule rule = rule(9, "country", null);
        rule.setNegate(true);
        noCountry.setVisibilityRule(rule);
        EntityRenderer r = renderer(field("city", null), noCountry);
        Rec rec = new Rec();
        rec.city = "Wien";
        assertEquals("Wien (no country)", plain(r, rec));
        rec.country = new Rec();
        assertEquals("Wien", plain(r, rec));
    }

    // ---- visibility rules (RN3) ----

    @Test
    void aPathRuleHidesItsPieceAndAnExpressionRuleNeedsThePool() {
        Field max = field("maxPrice", Format.decimal);
        max.setVisibilityRule(rule(1, "active", null));
        Literal dash = literal("!", 2);
        dash.setVisibilityRule(rule(2, null, "isSomething"));
        EntityRenderer r = renderer(field("name", null), max, dash);
        Rec rec = event("x", null, null, "20");
        assertEquals("x · ?", plain(r, rec), "active is NULL: hidden; an expression rule without the renderer pool"
                + " gives an error piece since phase 1b-5 (InjectablesTest runs it)");
        r = renderer(field("name", null), max, literal("!", 3));
        assertEquals("x!", plain(r, rec));
        rec.active = true;
        assertEquals("x20.00!", plain(r, rec));
        max.getVisibilityRule().setNegate(true);
        assertEquals("x!", plain(r, rec), "negate");
    }

    @Test
    void aHiddenValuePieceDoesNotKeepAGroup() {
        Field code = field("country.code", null);
        code.setVisibilityRule(rule(1, "active", null));
        EntityRenderer r = renderer(field("name", null), group("g", literal(" (", 1), code, literal(")", 2)));
        Rec rec = event("Leica", null, null, null);
        rec.country = new Rec();
        rec.country.code = "DE";
        assertEquals("Leica", plain(r, rec));
        rec.active = true;
        assertEquals("Leica (DE)", plain(r, rec));
    }

    @Test
    void aTypoInAPathThrowsAsTheTemplateEngineDoes() {
        EntityRenderer r = renderer(field("nmae", null));
        assertThrows(IllegalArgumentException.class, () -> plain(r, event("x", null, null, null)));
    }

    // ---- contexts (RN4, RN7.2) ----

    @Test
    void aCellKeepsOneLineAndPlainKeepsTheText() {
        EntityRenderer r = renderer(field("name", null), literal(": ", 1), field("note", null));
        Rec rec = event("Jazz", null, null, null);
        rec.note = "first line\nsecond\r\n\nthird";
        RenderResult cell = service.render(r, rec, RenderContext.CELL, GB);
        assertEquals("Jazz: first line second third", cell.plain());
        assertEquals(List.of("Jazz: first line second third"), cell.filled().getChildren(),
                "the plain string is flattened from the cell's tree (P55 A)");
        assertEquals(RenderContext.CELL, cell.context());
        assertEquals("Jazz: first line\nsecond\r\n\nthird", service.render(r, rec, RenderContext.PLAIN, GB).plain());
    }

    // ---- Filled JSON and transport (RN8) ----

    @Test
    void theFilledJsonAndTheTransportShape() {
        EntityRenderer r = renderer(field("name", null), literal(" · ", 1), field("year", Format.year));
        r.setCode("eventCaption");
        RenderResult result = service.render(r, event("Jazz Nights", 2026, null, null), RenderContext.CELL, GB);
        assertEquals(Map.of("v", 1, "kind", "EntityRenderer", "code", "eventCaption",
                "layout", Map.of("kind", "HBoxLayout", "spacing", "small", "margins", "none", "alignment", "center",
                        "wrap", false),
                "children", List.of("Jazz Nights · 2026")), result.filled().toJson(),
                "since 1b-2 the root carries its layout, the default HBoxLayout without a stored node");
        assertEquals(List.of("v", "kind", "code", "layout", "children"), List.copyOf(result.filled().toJson().keySet()));
        assertTrue(result.filled().isOnlyText());
        assertNull(result.filledForTransport(), "only text: no tree travels (R16 B)");
        assertEquals(Map.of("plain", "Jazz Nights · 2026"), result.toTransportJson());

        RenderResult empty = service.render(renderer(field("note", null)), new Rec(), RenderContext.CELL, GB);
        assertEquals("", empty.plain());
        assertEquals(List.of(), empty.filled().toJson().get("children"), "an empty run is dropped");
        assertEquals(Map.of("plain", ""), empty.toTransportJson());
    }

    /** The JSON of a tree with a block (step 1b kinds), built by hand: it travels, and the plain string adds the separator. */
    @Test
    void aTreeWithABlockTravelsAndFlattensWithTheSeparator() {
        Filled badge = new Filled("Badge", "free", Map.of("tone", "SUCCESS"), List.of("free"));
        Filled root = new Filled("EntityRenderer", "eventCaption", null, List.of("Jazz Nights · 2026", badge));
        assertFalse(root.isOnlyText());
        assertEquals("Jazz Nights · 2026 · free", root.plain());
        assertEquals("Jazz Nights · free",
                new Filled("EntityRenderer", "e", null, List.of("Jazz Nights · ", badge)).plain(),
                "no second separator after a run that ends with it");
        assertEquals(Map.of("v", 1, "kind", "EntityRenderer", "code", "eventCaption", "children",
                        List.of("Jazz Nights · 2026", Map.of("kind", "Badge", "code", "free", "tone", "SUCCESS",
                                "children", List.of("free")))),
                new RenderResult(root.plain(), root, RenderContext.CELL).toTransportJson().get("filled"));
    }

    // ---- the worked example of metamodel.md MM5, loaded from rows ----

    @Test
    void theWorkedExampleLoadsAndRenders() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(300, null, "EntityRenderer", "addressCaption");
        rows.add(301, r, "EntityRendererEntityType", "ADDRESS");
        String[][] flat = {{"Field", "street", "street"}, {"Literal", "lit1", ", "}, {"Field", "postalCode", "postalCode"},
                {"Literal", "lit2", " "}, {"Field", "city", "city"}};
        long id = 310;
        for (String[] p : flat) {
            var piece = rows.add(id++, r, p[0], p[1]);
            rows.add(id++, piece, p[0].equals("Field") ? "FieldPath" : "LiteralValue", p[2]);
        }
        var country = rows.add(320, r, "OptionalGroup", "country");
        rows.add(322, rows.add(321, country, "Literal", "lit3"), "LiteralValue", " (");
        rows.add(324, rows.add(323, country, "Field", "country_code"), "FieldPath", "country.code");
        rows.add(326, rows.add(325, country, "Literal", "lit4"), "LiteralValue", ")");
        var noCountry = rows.add(330, r, "OptionalGroup", "noCountry");
        var rule = rows.add(331, noCountry, "VisibilityRule", "rule");
        rows.add(332, rule, "VisibilityRulePath", "country");
        rows.add(333, rule, "VisibilityRuleNegate", "true");
        rows.add(335, rows.add(334, noCountry, "Literal", "lit5"), "LiteralValue", " (");
        rows.add(337, rows.add(336, noCountry, "Text", "no"), "TextWords", "no country");
        rows.add(339, rows.add(338, noCountry, "Literal", "lit6"), "LiteralValue", ")");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(MetamodelConfiguration.frameworkRegistry(),
                MemoryRows.VALUE_SETS).load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        Rec address = new Rec();
        address.street = "Schachgasse 1";
        address.postalCode = "1010";
        address.city = "Wien";
        assertEquals("Schachgasse 1, 1010 Wien (no country)", plain(loaded.root(), address));
        address.country = new Rec();
        address.country.code = "AT";
        assertEquals("Schachgasse 1, 1010 Wien (AT)", plain(loaded.root(), address));
    }
}

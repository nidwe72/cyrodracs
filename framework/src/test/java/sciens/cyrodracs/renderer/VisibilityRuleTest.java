package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;

/** The shared VisibilityRule as a kind with the path form (renderables.md RN3.1–RN3.3; phase 1a-2). */
class VisibilityRuleTest {

    private final MetamodelRegistry registry = MetamodelConfiguration.frameworkRegistry();
    private final ConfigTreeLoader loader = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS);
    private final MemoryRows rows = new MemoryRows();

    // ---- descriptor ----

    @Test
    void theRuleKeepsItsOldRowsAndGainsThePathForm() {
        KindDescriptor rule = registry.kind("VisibilityRule").orElseThrow();
        assertEquals(List.of(
                        "VisibilityRule|DataFormElement|visibilityRule|0|0|sciens.cyrodracs.appconfig.VisibilityRule",
                        "VisibilityExpressionRef|VisibilityRule|expressionRef|0|0|java.lang.String",
                        "VisibilityRulePath|VisibilityRule|path|0|0|java.lang.String",
                        "VisibilityRuleNegate|VisibilityRule|negate|0|0|java.lang.Boolean"),
                TypeRowView.ofKind(registry, rule).stream().map(r -> r.line()).toList(),
                "the first two are the rows the seeder writes today (metamodel.md MM5)");
        assertEquals("false", rule.property("negate").orElseThrow().defaultValue());
        for (String piece : List.of("Text", "Field", "Literal", "Range", "OptionalGroup")) {
            assertEquals(List.of("VisibilityRule"),
                    registry.kind(piece).orElseThrow().relation("visibilityRule").orElseThrow().allowedKinds(), piece);
        }
        assertTrue(MetamodelConfiguration.frameworkRegistry().kind("VisibilityRule").isPresent(),
                "in production since phase 1a-0");
    }

    // ---- loading ----

    /** The second group of metamodel.md MM5: only Literals and a plain Text, kept valid by its path rule. */
    @Test
    void loadsThePathRuleOfTheWorkedExample() {
        var r = rows.add(300, null, "EntityRenderer", "addressCaption");
        var group = rows.add(330, r, "OptionalGroup", "noCountry");
        var rule = rows.add(331, group, "VisibilityRule", "rule");
        rows.add(332, rule, "VisibilityRulePath", "country");
        rows.add(333, rule, "VisibilityRuleNegate", "true");
        var lit5 = rows.add(334, group, "Literal", "lit5");
        rows.add(335, lit5, "LiteralValue", " (");
        var text = rows.add(336, group, "Text", "no");
        rows.add(337, text, "TextWords", "no country");
        var lit6 = rows.add(338, group, "Literal", "lit6");
        rows.add(339, lit6, "LiteralValue", ")");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        OptionalGroup g = (OptionalGroup) loaded.root().getChildren().get(0);
        assertEquals(List.of("lit5", "no", "lit6"), g.getChildren().stream().map(IPiece::getCode).toList(),
                "the rule is no child piece");
        VisibilityRule loadedRule = g.getVisibilityRule();
        assertEquals(331L, loadedRule.getId());
        assertEquals("rule", loadedRule.getCode());
        assertEquals("country", loadedRule.getPath());
        assertEquals(Boolean.TRUE, loadedRule.getNegate());
        assertEquals(332L, loadedRule.getPathNodeId());
        assertEquals(333L, loadedRule.getNegateNodeId());
        assertEquals(VisibilityRule.Way.PATH, loadedRule.way());
        assertEquals(List.of(), RendererChecks.check(loaded.root()), "the rule keeps the group without value pieces valid");
    }

    @Test
    void aRuleWithoutNegateRowIsNotNegatedAndASecondRuleIsIgnored() {
        var r = rows.add(1, null, "EntityRenderer", "event");
        var f = rows.add(2, r, "Field", "maxPrice");
        rows.add(3, f, "FieldPath", "maxPrice");
        var rule = rows.add(4, f, "VisibilityRule", "rule");
        rows.add(5, rule, "VisibilityRulePath", "maxPrice");
        var second = rows.add(6, f, "VisibilityRule", "rule2");
        rows.add(7, second, "VisibilityRulePath", "price");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("DUPLICATE_CHILD"), codes(loaded.issues()));
        VisibilityRule loadedRule = ((Field) loaded.root().getChildren().get(0)).getVisibilityRule();
        assertEquals("maxPrice", loadedRule.getPath());
        assertEquals(Boolean.FALSE, loadedRule.getNegate(), "the default");
        assertNull(loadedRule.getNegateNodeId());
    }

    @Test
    void theExpressionFormLoadsWithItsOldCode() {
        var r = rows.add(1, null, "EntityRenderer", "contact");
        var f = rows.add(2, r, "Field", "name");
        rows.add(3, f, "FieldPath", "name");
        var rule = rows.add(4, f, "VisibilityRule", "rule");
        rows.add(5, rule, "VisibilityExpressionRef", "isOrganisation");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        VisibilityRule loadedRule = ((Field) loaded.root().getChildren().get(0)).getVisibilityRule();
        assertEquals("isOrganisation", loadedRule.getExpressionRef());
        assertEquals(5L, loadedRule.getExpressionRefNodeId());
        assertEquals(VisibilityRule.Way.EXPRESSION, loadedRule.way());
    }

    // ---- one way per node ----

    @Test
    void aRuleUsesExactlyOneWayAndTheExpressionFormIsNoLongerReportedSince1b5() {
        Field none = field("a", 1);
        none.setVisibilityRule(rule(11, null, null));
        Field both = field("b", 2);
        both.setVisibilityRule(rule(12, "b", "isSomething"));
        Field expression = field("c", 3);
        expression.setVisibilityRule(rule(13, null, "isSomething"));
        Field path = field("d", 4);
        path.setVisibilityRule(rule(14, "d", null));
        OptionalGroup group = group("g", literal("(", 5));
        group.setVisibilityRule(rule(15, null, null));

        List<ConfigIssue> issues = RendererChecks.check(renderer(none, both, expression, path, group));
        assertEquals(List.of("VISIBILITY_NO_WAY", "VISIBILITY_TWO_WAYS", "VISIBILITY_NO_WAY"),
                codes(issues), "a group with a rule is no GROUP_WITHOUT_VALUE, but its rule is checked; the expression"
                        + " form takes effect since phase 1b-5 (its expression: RendererChecks.checkExpressions)");
        assertEquals(List.of(11L, 12L, 15L), issues.stream().map(ConfigIssue::nodeId).toList());
        assertTrue(issues.get(1).message().contains("Field 'b': the visibility rule 'rule12' has a path and an expression"),
                issues.get(1).message());
    }

    // ---- the path form evaluated (RN3.2) ----

    public static class Company {
        public String getName() { return name; }
        String name;
        Company(String name) { this.name = name; }
    }

    public static class Event {
        private String title;
        private Integer year;
        private BigDecimal maxPrice;
        private Boolean active;
        private boolean free;
        private List<String> tags;
        private Company company;
        public String getTitle() { return title; }
        public Integer getYear() { return year; }
        public BigDecimal getMaxPrice() { return maxPrice; }
        public Boolean getActive() { return active; }
        public boolean isFree() { return free; }
        public List<String> getTags() { return tags; }
        public Company getCompany() { return company; }
        public String displayName() { return "event " + title; }
    }

    @Test
    void theTestFollowsTheValuesType() {
        Event e = new Event();
        assertFalse(holds(e, "title"), "a text that is NULL");
        e.title = "   ";
        assertTrue(holds(e, "title"), "blanks are kept and count as set (RN3.3)");
        e.title = "Jazz Nights";
        assertTrue(holds(e, "title"));

        assertFalse(holds(e, "maxPrice"));
        e.maxPrice = BigDecimal.ZERO;
        assertTrue(holds(e, "maxPrice"), "a number is set when not NULL, zero too");
        e.year = 0;
        assertTrue(holds(e, "year"));

        assertFalse(holds(e, "active"), "a yes/no that is NULL");
        e.active = false;
        assertFalse(holds(e, "active"), "a yes/no is set when true");
        e.active = true;
        assertTrue(holds(e, "active"));
        assertFalse(holds(e, "free"), "isFree() of a primitive boolean");
        e.free = true;
        assertTrue(holds(e, "free"));

        assertFalse(holds(e, "tags"));
        e.tags = List.of();
        assertFalse(holds(e, "tags"), "a list is set when it has items");
        e.tags = List.of("jazz");
        assertTrue(holds(e, "tags"));

        assertFalse(holds(e, "company"));
        assertFalse(holds(e, "company.name"), "NULL on the way gives NULL");
        e.company = new Company(null);
        assertTrue(holds(e, "company"), "a reference is set when not NULL");
        assertFalse(holds(e, "company.name"));
        e.company = new Company("Leitz");
        assertTrue(holds(e, "company.name"));
        assertTrue(holds(e, "displayName"), "a no-argument method");
        assertTrue(holds(Map.of("country", "AT"), "country"), "a map key");
    }

    @Test
    void negateTurnsTheTestRound() {
        Event e = new Event();
        VisibilityRule noCountry = rule(1, "company", null);
        noCountry.setNegate(true);
        assertTrue(noCountry.pathHolds(e));
        e.company = new Company("Leitz");
        assertFalse(noCountry.pathHolds(e));
        VisibilityRule nullNegate = rule(2, "company", null);
        nullNegate.setNegate(null);
        assertTrue(nullNegate.pathHolds(e), "a rule built without the default is not negated");
    }

    @Test
    void aTypoOrARuleWithoutPathIsAnError() {
        IllegalArgumentException typo = assertThrows(IllegalArgumentException.class,
                () -> rule(1, "titel", null).pathHolds(new Event()));
        assertTrue(typo.getMessage().contains("'titel' of the path 'titel' is not a property of"), typo.getMessage());
        assertThrows(IllegalStateException.class, () -> rule(2, null, "isSomething").pathHolds(new Event()));
    }

    private static boolean holds(Object record, String path) {
        return rule(0, path, null).pathHolds(record);
    }

    static VisibilityRule rule(long id, String path, String expressionRef) {
        VisibilityRule r = new VisibilityRule();
        r.setId(id);
        r.setCode("rule" + id);
        r.setPath(path);
        r.setExpressionRef(expressionRef);
        r.setNegate(false);
        return r;
    }
}

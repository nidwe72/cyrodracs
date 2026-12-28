package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.PropertyDescriptor;
import sciens.cyrodracs.metamodel.TypeRowView;
import sciens.cyrodracs.renderer.format.Format;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * The display leaves of renderables.md step 1b (phase 1b-1): Badge, Chip and
 * StatusDot as annotated kinds (RN2.2), rendered as blocks (RN2.9) with their
 * tone into the Filled JSON (RN8), the plain string with the separator after
 * a block (RN7.2, RN14.11), the checker's refusals, and production unchanged
 * (the kinds are not in the production registry).
 */
class DisplayLeavesTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private final MetamodelRegistry registry = MetamodelConfiguration.withStep1bKinds();
    private final RenderService service = new RenderService();

    private static RenderServiceTest.Rec event(String name, Integer year, String price) {
        RenderServiceTest.Rec r = new RenderServiceTest.Rec();
        r.name = name;
        r.year = year;
        r.price = price == null ? null : new BigDecimal(price);
        return r;
    }

    static Badge badge(String code, String words, DisplayTone tone) {
        Badge b = new Badge();
        b.setCode(code);
        b.setWords(words);
        b.setTone(tone);
        return b;
    }

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx) {
        return service.render(r, record, ctx, GB);
    }

    // ---- production unchanged ----

    @Test
    void theDisplayLeavesAreNotInTheProductionRegistry() {
        MetamodelRegistry production = MetamodelConfiguration.frameworkRegistry();
        for (String kind : List.of("Badge", "Chip", "StatusDot")) {
            assertTrue(production.kind(kind).isEmpty(), kind + " must join production with its V script");
            assertTrue(registry.kind(kind).isPresent(), kind);
        }
        assertFalse(production.kind("EntityRenderer").orElseThrow().relation("children").orElseThrow()
                .allowedKinds().contains("Badge"));
        assertFalse(TypeRowView.lines(production).stream().anyMatch(l -> l.startsWith("Badge")));
    }

    // ---- descriptors ----

    @Test
    void theLeavesAreBlocksAllowedBelowARendererButNotInAGroup() {
        List<String> children = registry.kind("EntityRenderer").orElseThrow().relation("children").orElseThrow().allowedKinds();
        assertTrue(children.containsAll(List.of("Badge", "Chip", "StatusDot")), children.toString());
        List<String> inGroup = registry.kind("OptionalGroup").orElseThrow().relation("children").orElseThrow().allowedKinds();
        assertFalse(inGroup.contains("Badge") || inGroup.contains("Chip") || inGroup.contains("StatusDot"),
                "an optional group holds inline pieces only (P42 A)");
    }

    @Test
    void propertiesDefaultsAndTypeRows() {
        KindDescriptor badge = registry.kind("Badge").orElseThrow();
        assertEquals(List.of("words", "path", "format", "pattern", "digits", "currency", "currencyPath", "style",
                "seconds", "yesWord", "noWord", "checkMark", "tone", "inPlain"),
                badge.properties().stream().map(PropertyDescriptor::name).toList());
        assertFalse(badge.property("path").orElseThrow().required(), "words or a path");
        assertEquals("NEUTRAL", badge.property("tone").orElseThrow().defaultValue(), "no tone means neutral");
        assertEquals("words", badge.property("inPlain").orElseThrow().defaultValue());
        assertEquals("asIs", badge.property("format").orElseThrow().defaultValue());
        List<String> lines = TypeRowView.lines(registry);
        for (String kind : List.of("Badge", "Chip", "StatusDot")) {
            assertTrue(lines.contains(kind + "|-|children|1|0|sciens.cyrodracs.renderer." + kind), kind);
            assertTrue(lines.contains(kind + "Tone|" + kind + "|tone|0|1|sciens.cyrodracs.appconfig.DisplayTone"), kind);
        }
    }

    // ---- loading ----

    @Test
    void loadsLeavesFromRowsAndRefusesThemInAGroup() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "eventCaption");
        var free = rows.add(2, r, "Badge", "free");
        rows.add(3, free, "BadgeWords", "free");
        rows.add(4, free, "BadgeTone", "SUCCESS", "SUCCESS");
        var kind = rows.add(5, r, "Chip", "kind");
        rows.add(6, kind, "ChipPath", "name");
        rows.add(7, kind, "ChipInPlain", "leftOut", "leftOut");
        var dot = rows.add(8, r, "StatusDot", "active");
        rows.add(9, dot, "StatusDotPath", "active");
        rows.add(10, dot, "StatusDotFormat", "yesNo", "yesNo");
        rows.add(11, dot, "StatusDotYesWord", "active");
        var group = rows.add(12, r, "OptionalGroup", "g");
        var inGroup = rows.add(13, group, "Badge", "inGroup");
        rows.add(14, inGroup, "BadgeWords", "x");
        var f = rows.add(15, group, "Field", "name");
        rows.add(16, f, "FieldPath", "name");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("UNKNOWN_CHILD"), codes(loaded.issues()), "a block in an optional group (P42 A)");
        assertEquals(inGroup, loaded.issues().get(0).nodeId());
        List<IPiece> children = loaded.root().getChildren();
        Badge b = (Badge) children.get(0);
        assertEquals(List.of("free", DisplayTone.SUCCESS, InPlain.words), List.of(b.getWords(), b.getTone(), b.getInPlain()));
        Chip c = (Chip) children.get(1);
        assertEquals(List.of("name", DisplayTone.NEUTRAL, InPlain.leftOut), List.of(c.getPath(), c.getTone(), c.getInPlain()));
        StatusDot d = (StatusDot) children.get(2);
        assertEquals(List.of(Format.yesNo, "active"), List.of(d.getFormat(), d.getYesWord()));
        assertEquals(List.of(), RendererChecks.check(loaded.root()));
    }

    // ---- rendering (RN2.9, RN8) ----

    /** The running example: Jazz Nights · 2026, and for a free event the Badge "free" (tone SUCCESS). */
    @Test
    void theRunningExampleSendsABadgeAsABlock() {
        Badge free = badge("free", "free", DisplayTone.SUCCESS);
        VisibilityRule noPrice = rule(9, "price", null);
        noPrice.setNegate(true);
        free.setVisibilityRule(noPrice);
        Range price = range("price", "maxPrice", 4);
        price.setFormat(Format.money);
        EntityRenderer r = renderer(field("name", 1), literal(" · ", 2), field("year", 3),
                group("priceGroup", literal(" · ", 5), price), free);
        r.setCode("eventCaption");

        RenderResult paid = render(r, event("Jazz Nights", 2026, "12.5"), RenderContext.CELL);
        assertEquals("Jazz Nights · 2026 · €12.50", paid.plain());
        assertNull(paid.filledForTransport(), "only text: no tree (R16 B)");

        RenderResult freeEvent = render(r, event("Jazz Nights", 2026, null), RenderContext.CELL);
        assertEquals("Jazz Nights · 2026 · free", freeEvent.plain());
        assertEquals(Map.of("v", 1, "kind", "EntityRenderer", "code", "eventCaption",
                        "layout", new HBoxLayout().toJson(), "children",
                        List.of("Jazz Nights · 2026", Map.of("kind", "Badge", "code", "free", "tone", "SUCCESS",
                                "children", List.of("free")))),
                freeEvent.toTransportJson().get("filled"), "the shape of the 1a-3 example, plus the root's layout (1b-2)");
        Map<?, ?> badgeJson = (Map<?, ?>) ((List<?>) freeEvent.filled().toJson().get("children")).get(1);
        assertEquals(List.of("kind", "code", "tone", "children"), List.copyOf(badgeJson.keySet()));
    }

    /** Duck 15 / RN14.11: the separator also after a block ("Jazz · free · 2026", not "Jazz · free2026"). */
    @Test
    void thePlainSeparatorStandsAfterABlockToo() {
        EntityRenderer r = renderer(field("name", 1), literal(" · ", 2), badge("free", "free", DisplayTone.SUCCESS),
                field("year", 3));
        RenderResult result = render(r, event("Jazz", 2026, null), RenderContext.PLAIN);
        assertEquals(3, result.filled().getChildren().size(), "a block cuts the run: run, Badge, run");
        assertEquals("Jazz · free · 2026", result.plain());

        Filled badge = new Filled("Badge", "free", Map.of("tone", "SUCCESS"), List.of("free"));
        assertEquals("Jazz · free · 2026", new Filled("EntityRenderer", "e", null, List.of("Jazz · ", badge, "2026")).plain());
        assertEquals("free · 2026", new Filled("EntityRenderer", "e", null, List.of(badge, " · 2026")).plain(),
                "not before a run that starts with it");
        assertEquals("free · free", new Filled("EntityRenderer", "e", null, List.of(badge, badge)).plain(),
                "between two blocks");
        assertEquals("Jazz · free", new Filled("EntityRenderer", "e", null, List.of("Jazz · ", badge)).plain());
    }

    @Test
    void aLeafWithoutWordsIsNotDrawnAndTheRunGoesOnAcrossIt() {
        Badge year = new Badge();
        year.setCode("yearBadge");
        year.setPath("year");
        year.setFormat(Format.year);
        Badge since = badge("since", "since {year}", null);
        EntityRenderer r = renderer(field("name", 1), year, literal("!", 2), since);
        RenderResult none = render(r, event("Jazz", null, null), RenderContext.PLAIN);
        assertEquals(List.of("Jazz!"), none.filled().getChildren(),
                "a NULL path and a Text whose placeholders are all empty draw nothing (RN2.8)");
        assertTrue(none.filled().isOnlyText());
        RenderResult set = render(r, event("Jazz", 2026, null), RenderContext.PLAIN);
        assertEquals("Jazz · 2026 · ! · since 2026", set.plain());
        assertEquals(Map.of("kind", "Badge", "code", "since", "tone", "NEUTRAL", "children", List.of("since 2026")),
                ((Filled) set.filled().getChildren().get(3)).toJson().entrySet().stream()
                        .filter(e -> !e.getKey().equals("v"))
                        .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)),
                "no tone stored: NEUTRAL");
    }

    @Test
    void chipsAndStatusDotsAndLeavesLeftOutOfPlainText() {
        Chip chip = new Chip();
        chip.setCode("kind");
        chip.setPath("name");
        chip.setTone(DisplayTone.PRIMARY);
        StatusDot dot = new StatusDot();
        dot.setCode("active");
        dot.setPath("active");
        dot.setFormat(Format.yesNo);
        dot.setYesWord("active");
        dot.setNoWord("inactive");
        dot.setTone(DisplayTone.WARNING);
        dot.setInPlain(InPlain.leftOut);
        EntityRenderer r = renderer(field("year", 1), chip, dot);
        RenderServiceTest.Rec rec = event("Concert", 2026, null);
        rec.active = false;
        RenderResult result = render(r, rec, RenderContext.CELL);
        List<Object> children = result.filled().getChildren();
        assertEquals("Chip", ((Filled) children.get(1)).getKind());
        assertEquals(Map.of("tone", "PRIMARY"), ((Filled) children.get(1)).getValues());
        assertEquals("StatusDot", ((Filled) children.get(2)).getKind());
        assertEquals(List.of("inactive"), ((Filled) children.get(2)).getChildren(), "drawn with its word");
        assertEquals("2026 · Concert", result.plain(), "the dot is drawn, but left out of the plain string");
    }

    @Test
    void aCellKeepsALeafOnOneLine() {
        Badge note = new Badge();
        note.setCode("note");
        note.setPath("note");
        RenderServiceTest.Rec rec = event("x", null, null);
        rec.note = "two\nlines";
        assertEquals(List.of("two lines"),
                ((Filled) render(renderer(note), rec, RenderContext.CELL).filled().getChildren().get(0)).getChildren());
        assertEquals(List.of("two\nlines"),
                ((Filled) render(renderer(note), rec, RenderContext.PLAIN).filled().getChildren().get(0)).getChildren());
    }

    // ---- checker (RN2.2, RN2.7) ----

    @Test
    void theCheckerRefusesLeavesWithoutOrWithTwoWordsAndBadPatterns() {
        Badge none = badge("none", null, null);
        Badge both = badge("both", "free", null);
        both.setPath("name");
        Chip pattern = new Chip();
        pattern.setCode("date");
        pattern.setPath("year");
        pattern.setFormat(Format.number);
        pattern.setPattern("#,##0.0.0");
        StatusDot words = new StatusDot();
        words.setCode("words");
        words.setWords("since {year:shouting}");
        assertEquals(List.of("DISPLAY_NO_WORD", "DISPLAY_TWO_WORDS", "INVALID_PATTERN", "UNKNOWN_FORMAT"),
                codes(RendererChecks.check(renderer(none, both, pattern, words))));
    }
}

package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.RelationDescriptor;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.DisplayLeavesTest.badge;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * Boxes of renderables.md step 1b (phase 1b-2): Box with HBoxLayout and
 * VBoxLayout (RN2.3, RN4), the layout node and the default layout without a
 * row (RN14.2), LayoutHints (one kind, the box hints), Stretch and Spacing;
 * a Box is a block that text runs do not cross (RN2.9); the Filled JSON with
 * {@code layout} and {@code hints} (RN8); the plain string (RN7.2); the
 * context PAGE; the checker's codes and refusals (RN5, RN14.2); production
 * unchanged.
 */
class BoxesTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");
    private static final List<String> KINDS =
            List.of("Box", "HBoxLayout", "VBoxLayout", "LayoutHints", "Stretch", "Spacing");

    private final MetamodelRegistry registry = MetamodelConfiguration.withStep1bKinds();
    private final RenderService service = new RenderService();

    private static RenderServiceTest.Rec event(String name, Integer year) {
        RenderServiceTest.Rec r = new RenderServiceTest.Rec();
        r.name = name;
        r.year = year;
        return r;
    }

    static Box box(String code, ILayout layout, IPiece... children) {
        Box b = new Box();
        b.setCode(code);
        b.setLayout(layout);
        b.setChildren(List.of(children));
        return b;
    }

    static VBoxLayout vbox(String code) {
        VBoxLayout v = new VBoxLayout();
        v.setCode(code);
        return v;
    }

    static LayoutHints hints(String code, Integer stretch, Alignment alignment) {
        LayoutHints h = new LayoutHints();
        h.setCode(code);
        h.setStretch(stretch);
        h.setAlignment(alignment);
        return h;
    }

    static Stretch stretch(String code) {
        Stretch s = new Stretch();
        s.setCode(code);
        return s;
    }

    static Spacing spacing(String code, SpacingSize size) {
        Spacing s = new Spacing();
        s.setCode(code);
        s.setSize(size);
        return s;
    }

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx) {
        return service.render(r, record, ctx, GB);
    }

    // ---- production unchanged ----

    @Test
    void theBoxKindsAndTheNewRelationsAreNotInProduction() {
        MetamodelRegistry production = MetamodelConfiguration.frameworkRegistry();
        for (String kind : KINDS) {
            assertTrue(production.kind(kind).isEmpty(), kind);
            assertTrue(registry.kind(kind).isPresent(), kind);
        }
        assertTrue(production.kind("EntityRenderer").orElseThrow().relation("layout").isEmpty(),
                "the layout relation is left out while no layout kind is registered (MM3)");
        assertTrue(production.kind("Text").orElseThrow().relation("hints").isEmpty());
        assertEquals(List.of("HBoxLayout", "VBoxLayout"),
                registry.kind("EntityRenderer").orElseThrow().relation("layout").orElseThrow().allowedKinds());
        RelationDescriptor hints = registry.kind("Text").orElseThrow().relation("hints").orElseThrow();
        assertEquals(List.of("LayoutHints"), hints.allowedKinds());
        assertFalse(hints.multiple(), "a single child (RN14.2)");
    }

    // ---- descriptors ----

    @Test
    void boxesAreBlocksAndTheTypeRowsHangInTheirRelations() {
        List<String> inRenderer = registry.kind("EntityRenderer").orElseThrow().relation("children").orElseThrow().allowedKinds();
        assertTrue(inRenderer.containsAll(List.of("Box", "Stretch", "Spacing")), inRenderer.toString());
        assertFalse(inRenderer.contains("HBoxLayout") || inRenderer.contains("LayoutHints"), "not pieces");
        List<String> inGroup = registry.kind("OptionalGroup").orElseThrow().relation("children").orElseThrow().allowedKinds();
        assertFalse(inGroup.contains("Box") || inGroup.contains("Stretch"), "inline pieces only (P42 A)");
        assertEquals(inRenderer, registry.kind("Box").orElseThrow().relation("children").orElseThrow().allowedKinds(),
                "a Box holds any piece");
        List<String> lines = TypeRowView.lines(registry);
        for (String line : List.of(
                "Box|-|children|1|0|sciens.cyrodracs.renderer.Box",
                "Stretch|-|children|1|0|sciens.cyrodracs.renderer.Stretch",
                "Spacing|-|children|1|0|sciens.cyrodracs.renderer.Spacing",
                "HBoxLayout|-|layout|0|0|sciens.cyrodracs.renderer.HBoxLayout",
                "VBoxLayout|-|layout|0|0|sciens.cyrodracs.renderer.VBoxLayout",
                "LayoutHints|-|hints|0|0|sciens.cyrodracs.renderer.LayoutHints",
                "HBoxLayoutSpacing|HBoxLayout|spacing|0|1|sciens.cyrodracs.renderer.SpacingSize",
                "HBoxLayoutWrap|HBoxLayout|wrap|0|0|java.lang.Boolean",
                "VBoxLayoutAlignment|VBoxLayout|alignment|0|1|sciens.cyrodracs.renderer.Alignment",
                "LayoutHintsStretch|LayoutHints|stretch|0|0|java.lang.Integer",
                "SpacingSize|Spacing|size|0|1|sciens.cyrodracs.renderer.SpacingSize")) {
            assertTrue(lines.contains(line), line + " in " + lines);
        }
        KindDescriptor h = registry.kind("HBoxLayout").orElseThrow();
        assertEquals("small", h.property("spacing").orElseThrow().defaultValue());
        assertEquals("none", h.property("margins").orElseThrow().defaultValue());
        assertEquals("0", registry.kind("LayoutHints").orElseThrow().property("stretch").orElseThrow().defaultValue());
    }

    // ---- loading ----

    /** A card: root VBoxLayout (stored), a header Box with the default HBoxLayout (no row), hints on the badge. */
    @Test
    void loadsACardFromRows() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "eventCard");
        var rootLayout = rows.add(2, r, "VBoxLayout", "eventCard_layout");
        rows.add(3, rootLayout, "VBoxLayoutSpacing", "medium", "medium");
        var header = rows.add(4, r, "Box", "header");
        var name = rows.add(5, header, "Field", "name");
        rows.add(6, name, "FieldPath", "name");
        rows.add(7, header, "Stretch", "push");
        var free = rows.add(8, header, "Badge", "free");
        rows.add(9, free, "BadgeWords", "free");
        var freeHints = rows.add(10, free, "LayoutHints", "free_hints");
        rows.add(11, freeHints, "LayoutHintsAlignment", "end", "end");
        var gap = rows.add(12, r, "Spacing", "gap");
        rows.add(13, gap, "SpacingSize", "large", "large");
        var year = rows.add(14, r, "Field", "year");
        rows.add(15, year, "FieldPath", "year");
        var group = rows.add(16, r, "OptionalGroup", "g");
        rows.add(17, group, "Box", "inGroup");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("UNKNOWN_CHILD"), codes(loaded.issues()), "a Box in an optional group (P42 A)");
        EntityRenderer card = loaded.root();
        VBoxLayout layout = (VBoxLayout) card.getLayout();
        assertEquals(List.of("eventCard_layout", SpacingSize.medium), List.of(layout.getCode(), layout.getSpacing()));
        assertEquals(List.of("header", "gap", "year", "g"), card.getChildren().stream().map(IPiece::getCode).toList());
        Box box = (Box) card.getChildren().get(0);
        assertNull(box.getLayout(), "the default layout has no row (RN14.2)");
        assertInstanceOf(HBoxLayout.class, box.layoutOrDefault());
        assertEquals(List.of("name", "push", "free"), box.getChildren().stream().map(IPiece::getCode).toList());
        Badge badge = (Badge) box.getChildren().get(2);
        assertEquals(List.of("free_hints", 0, Alignment.end),
                List.of(badge.getHints().getCode(), badge.getHints().getStretch(), badge.getHints().getAlignment()));
        assertEquals(SpacingSize.large, ((Spacing) card.getChildren().get(1)).getSize());
        assertEquals(List.of("GROUP_WITHOUT_VALUE"), codes(RendererChecks.check(card)),
                "the group lost its Box; otherwise the card is clean");
    }

    // ---- rendering (RN2.9, RN4, RN8) ----

    @Test
    void aCardRendersWithLayoutsHintsAndSpacers() {
        Badge free = badge("free", "free", DisplayTone.SUCCESS);
        free.setHints(hints("free_hints", 2, Alignment.end));
        EntityRenderer r = renderer(box("header", null, field("name", 1), stretch("push"), free),
                spacing("gap", SpacingSize.large), field("year", 2));
        r.setCode("eventCard");
        r.setLayout(vbox("eventCard_layout"));
        RenderResult result = render(r, event("Jazz", 2026), RenderContext.PAGE);

        Map<String, Object> hbox = Map.of("kind", "HBoxLayout", "spacing", "small", "margins", "none",
                "alignment", "center", "wrap", false);
        assertEquals(Map.of("v", 1, "kind", "EntityRenderer", "code", "eventCard",
                "layout", Map.of("kind", "VBoxLayout", "spacing", "small", "margins", "none", "alignment", "start"),
                "children", List.of(
                        Map.of("kind", "Box", "code", "header", "layout", hbox, "children", List.of(
                                "Jazz",
                                Map.of("kind", "Stretch", "code", "push", "children", List.of()),
                                Map.of("kind", "Badge", "code", "free", "tone", "SUCCESS",
                                        "hints", Map.of("stretch", 2, "alignment", "end"), "children", List.of("free")))),
                        Map.of("kind", "Spacing", "code", "gap", "size", "large", "children", List.of()),
                        "2026")), result.filled().toJson());
        assertEquals("Jazz · free · 2026", result.plain(), "every layout joins its children; spacers give nothing");
        assertEquals(RenderContext.PAGE, result.context());
    }

    @Test
    void aRunNeverCrossesABox() {
        EntityRenderer r = renderer(field("name", 1), literal(" ", 2), box("inner", null, field("year", 3)),
                literal("!", 4));
        RenderResult result = render(r, event("Jazz", 2026), RenderContext.PLAIN);
        assertEquals(3, result.filled().getChildren().size());
        assertEquals("Jazz ", result.filled().getChildren().get(0));
        assertEquals("!", result.filled().getChildren().get(2));
        assertEquals("Jazz  · 2026 · !", result.plain());
    }

    @Test
    void aBoxWithNothingButSpacersIsNotDrawnAndLeavesNoTrace() {
        Badge hidden = badge("hidden", "free", null);
        hidden.setVisibilityRule(rule(1, "note", null));
        EntityRenderer r = renderer(field("name", 1), box("empty", vbox("empty_layout"), hidden, stretch("s")),
                field("year", 2));
        RenderResult result = render(r, event("Jazz", 2026), RenderContext.CELL);
        assertEquals(List.of("Jazz2026"), result.filled().getChildren(), "the run goes on across it");
        assertNull(result.filledForTransport());
    }

    @Test
    void oneRunWithSpacersIsOnlyText() {
        EntityRenderer r = renderer(field("name", 1), stretch("s"), spacing("g", null));
        RenderResult result = render(r, event("Jazz", null), RenderContext.CELL);
        assertTrue(result.filled().isOnlyText(), "spacers at most (RN8, R16 B)");
        assertEquals(Map.of("plain", "Jazz"), result.toTransportJson());
        assertEquals(Map.of("size", "medium"), ((Filled) result.filled().getChildren().get(2)).getValues(),
                "a Spacing without size: medium");
    }

    @Test
    void aBoxInACellKeepsOneLineAndPageKeepsTheText() {
        RenderServiceTest.Rec rec = event("Jazz", null);
        rec.note = "first\nsecond";
        EntityRenderer r = renderer(box("lines", vbox("lines_layout"), field("name", 1), badge("b", "x", null),
                field("note", 2)));
        Filled cellBox = (Filled) render(r, rec, RenderContext.CELL).filled().getChildren().get(0);
        assertEquals("first second", cellBox.getChildren().get(2));
        assertEquals("VBoxLayout", ((Map<?, ?>) cellBox.getValues().get("layout")).get("kind"),
                "the configured layout travels; the browser draws one line in a cell (RN4)");
        Filled pageBox = (Filled) render(r, rec, RenderContext.PAGE).filled().getChildren().get(0);
        assertEquals("first\nsecond", pageBox.getChildren().get(2));
        assertEquals("Jazz · x · first second", render(r, rec, RenderContext.CELL).plain());
    }

    // ---- checker (RN5, RN14.2, RN2.9) ----

    @Test
    void theCheckerKnowsCodesEmptyBoxesAndIgnoredHints() {
        Field name = field("name", 1);
        name.setHints(hints("name_hints", 1, null));
        Badge badge = badge("badge", "x", null);
        badge.setHints(hints("wrong", null, Alignment.baseline));
        VBoxLayout layout = vbox("col");
        layout.setAlignment(Alignment.baseline);
        Box column = box("column", layout, name, badge);
        EntityRenderer r = renderer(column, box("empty", null), badge("column", "y", null));
        r.setCode("card");
        assertEquals(List.of("HELPER_CODE", "IGNORED_SETTING", "HINT_ON_INLINE", "HELPER_CODE", "IGNORED_HINT",
                        "EMPTY_BOX", "DUPLICATE_CODE"),
                codes(RendererChecks.check(r)));

        Badge good = badge("good", "x", null);
        good.setHints(hints("good_hints", 1, Alignment.end));
        VBoxLayout rootLayout = vbox("card_layout");
        EntityRenderer clean = renderer(box("header", vbox("header_layout"), good), stretch("s"));
        clean.setCode("card");
        clean.setLayout(rootLayout);
        assertEquals(List.of(), RendererChecks.check(clean));
    }
}

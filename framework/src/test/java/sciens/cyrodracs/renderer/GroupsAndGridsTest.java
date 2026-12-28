package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.BoxesTest.box;
import static sciens.cyrodracs.renderer.BoxesTest.hints;
import static sciens.cyrodracs.renderer.BoxesTest.spacing;
import static sciens.cyrodracs.renderer.BoxesTest.vbox;
import static sciens.cyrodracs.renderer.DisplayLeavesTest.badge;
import static sciens.cyrodracs.renderer.EachTest.each;
import static sciens.cyrodracs.renderer.RefsTest.named;
import static sciens.cyrodracs.renderer.RefsTest.ref;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * Step 2a of renderables.md (phase R2A, RN14): GridLayout with its cells
 * (re-flow in position order, a span that does not fit starts a row, a child
 * that is hidden or draws nothing closes the gap, cells cut runs, a Ref is one
 * cell, P88 A), Group (frames, tone, collapsible, never hides itself, P87 A),
 * Alert (tones, hides with an empty content), the slot kinds, Separator (tidies
 * itself around every piece that is not drawn, RN14.5), melting in cell and
 * plain (P77 A, P90 A), the plain string equal in every context (RN7.2), the
 * Filled JSON (RN8), the checker's issues of RN14.10 that belong to R2A, and
 * production unchanged.
 */
class GroupsAndGridsTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");
    private static final List<String> KINDS = List.of("Group", "GroupTitle", "GroupContent", "Alert", "AlertTitle",
            "AlertContent", "GridLayout", "Separator");

    private final MetamodelRegistry registry = MetamodelConfiguration.withStep2Kinds();

    /** A contact in memory: the fields of the demo's Contact that the cards read. */
    public static class Card {
        public Long id;
        public String name;
        public Integer foundedYear;
        public String website;
        public String email;
        public String note;
        public Card partOf;
        public List<Card> tags = new ArrayList<>();

        Card(long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
        public Integer getFoundedYear() { return foundedYear; }
        public String getWebsite() { return website; }
        public String getEmail() { return email; }
        public String getNote() { return note; }
        public Card getPartOf() { return partOf; }
        public List<Card> getTags() { return tags; }
    }

    private static Card federation() {
        Card c = new Card(1, "Austrian Chess Federation");
        c.foundedYear = 1920;
        c.website = "https://chess.example.at";
        c.email = "office@chess-federation.example.at";
        c.tags.add(new Card(100, "Partner"));
        return c;
    }

    private static Card club() {
        Card c = new Card(3, "Chess Club Graz");
        c.foundedYear = 1898;
        c.partOf = federation();
        c.tags.add(new Card(101, "Member"));
        return c;
    }

    // ---- builders ----

    static GridLayout grid(String code, int columns, Integer... weights) {
        GridLayout g = new GridLayout();
        g.setCode(code);
        g.setColumns(columns);
        g.setColumnWeights(new ArrayList<>(List.of(weights)));
        return g;
    }

    static Separator separator(String code) {
        Separator s = new Separator();
        s.setCode(code);
        return s;
    }

    static <S extends Slot> S slot(S slot, String code, IPiece... children) {
        slot.setCode(code);
        slot.setChildren(new ArrayList<>(List.of(children)));
        return slot;
    }

    static Group group(String code, GroupFrame frame, DisplayTone tone, String title, IPiece... content) {
        Group g = new Group();
        g.setCode(code);
        g.setFrame(frame);
        g.setTone(tone);
        if (title != null) g.setTitle(slot(new GroupTitle(), code + "_title", words(code + "_text", title)));
        if (content.length > 0) g.setContent(slot(new GroupContent(), code + "_content", content));
        return g;
    }

    static Alert alert(String code, DisplayTone tone, IPiece... content) {
        Alert a = new Alert();
        a.setCode(code);
        a.setTone(tone);
        if (content.length > 0) a.setContent(slot(new AlertContent(), code + "_content", content));
        return a;
    }

    static <P extends AbstractPiece> P spanning(P piece, int span) {
        LayoutHints h = hints(piece.getCode() + "_hints", null, null);
        h.setColumnSpan(span);
        piece.setHints(h);
        return piece;
    }

    private static Text words(String code, String words) {
        Text t = new Text();
        t.setCode(code);
        t.setWords(words);
        return t;
    }

    private static <P extends AbstractPiece> P hiddenUnlessNote(P piece) {
        piece.setVisibilityRule(rule(77, "note", null));
        return piece;
    }

    private final EntityRenderer cardName = named("cardName", "CARD", field("name", 1));
    private final EntityRenderer tagChip = named("tagChip", "CARD", EachTest.chipAt("chip", "name"));

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx) {
        Map<String, EntityRenderer> map = new LinkedHashMap<>();
        for (EntityRenderer e : List.of(cardName, tagChip)) map.put(e.getCode(), e);
        Function<String, EntityRenderer> lookup = map::get;
        return new RenderService().withRenderers(lookup).render(r, record, ctx, GB);
    }

    private static List<Object> cells(RenderResult result, int index) {
        return result.filled().toJson().get("children") instanceof List<?> l
                ? cellsOf((Map<?, ?>) l.get(index)) : List.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> cellsOf(Map<?, ?> container) {
        return (List<Object>) container.get("children");
    }

    private static List<Object> place(Object cell) {
        Map<?, ?> c = (Map<?, ?>) cell;
        assertEquals("cell", c.get("kind"));
        return List.of(c.get("row"), c.get("column"), c.get("span"));
    }

    private static Object words(Object cell) {
        return ((Map<?, ?>) cell).get("children");
    }

    // ---- production unchanged ----

    @Test
    void theStep2KindsAreNotInProduction() {
        MetamodelRegistry production = MetamodelConfiguration.frameworkRegistry();
        for (String kind : KINDS) {
            assertTrue(production.kind(kind).isEmpty(), kind);
            assertTrue(registry.kind(kind).isPresent(), kind);
            assertTrue(MetamodelConfiguration.withStep1bKinds().kind(kind).isEmpty(), kind + " not in the 1b list");
        }
        assertEquals(11, MetamodelConfiguration.STEP_2_KINDS.size(), "R2A's eight and R2B's Icon, Image, FormLayout");
        assertTrue(production.kind("Text").orElseThrow().relation("hints").isEmpty(), "no hints in production");
    }

    @Test
    void typeRowsSlotsAndHintsOfTheNewKinds() {
        List<String> lines = TypeRowView.lines(registry);
        for (String line : List.of(
                "Group|-|children|1|0|sciens.cyrodracs.renderer.Group",
                "Alert|-|children|1|0|sciens.cyrodracs.renderer.Alert",
                "Separator|-|children|1|0|sciens.cyrodracs.renderer.Separator",
                "GroupTitle|-|title|0|0|sciens.cyrodracs.renderer.GroupTitle",
                "GroupContent|-|content|0|0|sciens.cyrodracs.renderer.GroupContent",
                "AlertTitle|-|title|0|0|sciens.cyrodracs.renderer.AlertTitle",
                "AlertContent|-|content|0|0|sciens.cyrodracs.renderer.AlertContent",
                "GridLayout|-|layout|0|0|sciens.cyrodracs.renderer.GridLayout",
                "GroupFrame|Group|frame|0|1|sciens.cyrodracs.renderer.GroupFrame",
                "GroupTone|Group|tone|0|1|sciens.cyrodracs.appconfig.DisplayTone",
                "GroupCollapsible|Group|collapsible|0|1|sciens.cyrodracs.renderer.GroupCollapsible",
                "AlertTone|Alert|tone|0|1|sciens.cyrodracs.appconfig.DisplayTone",
                "GridLayoutColumns|GridLayout|columns|0|0|java.lang.Integer",
                "GridLayoutColumnWeights|GridLayout|columnWeights|1|0|java.lang.Integer",
                "SeparatorSpacing|Separator|spacing|0|1|sciens.cyrodracs.renderer.SpacingSize",
                "LayoutHintsColumnSpan|LayoutHints|columnSpan|0|0|java.lang.Integer")) {
            assertTrue(lines.contains(line), line + " in " + lines);
        }
        KindDescriptor group = registry.kind("Group").orElseThrow();
        assertEquals(List.of("GroupTitle"), group.relation("title").orElseThrow().allowedKinds());
        assertEquals(List.of("GroupContent"), group.relation("content").orElseThrow().allowedKinds());
        assertFalse(group.relation("title").orElseThrow().multiple(), "a slot is a single child (P85 A)");
        assertEquals("card", group.property("frame").orElseThrow().defaultValue());
        assertNull(group.property("tone").orElseThrow().defaultValue(), "no tone by default (P76 A)");
        assertEquals("no", group.property("collapsible").orElseThrow().defaultValue());
        assertEquals("NEUTRAL", registry.kind("Alert").orElseThrow().property("tone").orElseThrow().defaultValue());
        assertTrue(registry.kind("GridLayout").orElseThrow().property("columns").orElseThrow().required());
        assertTrue(registry.kind("GridLayout").orElseThrow().property("columnWeights").orElseThrow().multiValued());
        assertEquals("1", registry.kind("LayoutHints").orElseThrow().property("columnSpan").orElseThrow().defaultValue());
        List<String> inSlot = registry.kind("GroupContent").orElseThrow().relation("children").orElseThrow().allowedKinds();
        assertTrue(inSlot.containsAll(List.of("Group", "Alert", "Separator", "Box", "Text")), inSlot.toString());
        assertEquals(List.of("HBoxLayout", "VBoxLayout", "GridLayout", "FormLayout"),
                registry.kind("AlertTitle").orElseThrow().relation("layout").orElseThrow().allowedKinds());
    }

    // ---- loading ----

    @Test
    void loadsACardWithSlotsAGridAndASpanAndRefusesAWrongSlot() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "card");
        var g = rows.add(2, r, "Group", "org");
        rows.add(3, g, "GroupFrame", "line", "line");
        rows.add(4, g, "GroupTone", "PRIMARY", "PRIMARY");
        var title = rows.add(5, g, "GroupTitle", "org_title");
        var tt = rows.add(6, title, "Text", "org_text");
        rows.add(7, tt, "TextWords", "Organisation");
        var content = rows.add(8, g, "GroupContent", "org_content");
        var gl = rows.add(9, content, "GridLayout", "org_content_layout");
        rows.add(10, gl, "GridLayoutColumns", "2");
        rows.add(11, gl, "GridLayoutColumnWeights", "1");
        rows.add(12, gl, "GridLayoutColumnWeights", "2");
        var f = rows.add(13, content, "Field", "email");
        rows.add(14, f, "FieldPath", "email");
        var fh = rows.add(15, f, "LayoutHints", "email_hints");
        rows.add(16, fh, "LayoutHintsColumnSpan", "2");
        rows.add(17, r, "Separator", "s1");
        var a = rows.add(18, r, "Alert", "note");
        rows.add(19, a, "AlertTone", "WARNING", "WARNING");
        var ac = rows.add(20, a, "AlertContent", "note_content");
        var af = rows.add(21, ac, "Field", "note_field");
        rows.add(22, af, "FieldPath", "note");
        rows.add(23, a, "GroupTitle", "note_title"); // a slot an Alert does not have

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("UNKNOWN_CHILD"), codes(loaded.issues()), "a GroupTitle under an Alert (RN2.8)");
        EntityRenderer card = loaded.root();
        Group org = (Group) card.getChildren().get(0);
        assertEquals(List.of(GroupFrame.line, DisplayTone.PRIMARY, GroupCollapsible.no),
                List.of(org.getFrame(), org.getTone(), org.getCollapsible()), "collapsible: its default");
        assertEquals("org_title", org.getTitle().getCode());
        assertInstanceOf(HBoxLayout.class, org.getTitle().layoutOrDefault(), "a title's default layout, no row");
        GridLayout layout = (GridLayout) org.getContent().getLayout();
        assertEquals(List.of(2, List.of(1, 2)), List.of(layout.getColumns(), layout.getColumnWeights()));
        assertEquals(2, ((Field) org.getContent().getChildren().get(0)).getHints().getColumnSpan());
        assertInstanceOf(Separator.class, card.getChildren().get(1));
        Alert alert = (Alert) card.getChildren().get(2);
        assertEquals(DisplayTone.WARNING, alert.getTone());
        assertNull(alert.getTitle());
        assertInstanceOf(VBoxLayout.class, alert.getContent().layoutOrDefault(), "a content's default layout");
        assertEquals(List.of("TONE_NOT_DRAWN"), codes(RendererChecks.check(card)),
                "the tone on frame line; slot and layout codes are right");
    }

    // ---- grid (RN14.3, P75 A) ----

    @Test
    void aGridFillsRowByRowAndASpanThatDoesNotFitStartsARow() {
        Card c = federation();
        EntityRenderer r = renderer(box("facts", grid("facts_layout", 3),
                field("name", 1), spanning(field("website", 2), 2), spanning(field("email", 3), 2),
                field("foundedYear", 4)));
        RenderResult result = render(r, c, RenderContext.PAGE);
        List<Object> cells = cells(result, 0);
        assertEquals(List.of(List.of(0, 0, 1), List.of(0, 1, 2), List.of(1, 0, 2), List.of(1, 2, 1)),
                cells.stream().map(GroupsAndGridsTest::place).toList(),
                "position order; the email does not fit beside the website and starts row 1");
        assertEquals(List.of("https://chess.example.at"), words(cells.get(1)));
        assertEquals(Map.of("kind", "GridLayout", "columns", 3, "spacing", "none", "margins", "none"),
                ((Map<?, ?>) ((List<?>) result.filled().toJson().get("children")).get(0)).get("layout"));
        assertEquals("Austrian Chess Federation · https://chess.example.at · office@chess-federation.example.at · 1920",
                result.plain(), "cells join in position order (RN7.2)");
    }

    @Test
    void aHiddenChildOrOneThatDrawsNothingClosesTheGap() {
        Card graz = club();
        EntityRenderer r = renderer(box("facts", grid("facts_layout", 2),
                group("founded", null, null, null), // never mind: a Group in a grid is a cell too
                field("foundedYear", 1), field("website", 2), hiddenUnlessNote(field("name", 3)), field("email", 4),
                ref("partOf", "partOf", "cardName")));
        RenderResult result = render(r, graz, RenderContext.PAGE);
        List<Object> cells = cells(result, 0);
        // the empty Group still draws (P87 A: it never hides itself), website and email are empty, the name hidden
        assertEquals(List.of(List.of(0, 0, 1), List.of(0, 1, 1), List.of(1, 0, 1)),
                cells.stream().map(GroupsAndGridsTest::place).toList(), "no holes: the next child moves up");
        assertEquals(List.of("1898"), words(cells.get(1)));
        assertEquals(List.of("Austrian Chess Federation"), words(cells.get(2)), "a Ref is one cell (P88 A)");
    }

    @Test
    void cellsCutRunsAndARefIsOneCellWithEverythingItReturns() {
        Card graz = club();
        EntityRenderer twoParts = named("nameAndYear", "CARD", field("name", 1), badge("y", "{foundedYear}", null));
        EntityRenderer r = renderer(box("facts", grid("facts_layout", 2),
                literal("Founded ", 1), field("foundedYear", 2),
                group2("since", literal(" (since ", 3), field("foundedYear", 4), literal(")", 5)),
                ref("partOf", "partOf", "nameAndYear")));
        Map<String, EntityRenderer> map = Map.of("nameAndYear", twoParts);
        RenderResult result = new RenderService().withRenderers(map::get).render(r, graz, RenderContext.PAGE, GB);
        List<Object> cells = cells(result, 0);
        assertEquals(4, cells.size());
        assertEquals(List.of("Founded "), words(cells.get(0)), "a Literal is a cell of its own (RN2.9)");
        assertEquals(List.of("1898"), words(cells.get(1)));
        assertEquals(List.of(" (since 1898)"), words(cells.get(2)), "an optional group is one cell");
        List<?> refCell = (List<?>) words(cells.get(3));
        assertEquals("Austrian Chess Federation", refCell.get(0));
        assertEquals("Badge", ((Map<?, ?>) refCell.get(1)).get("kind"), "the Ref's run and block share its one cell");
    }

    private static OptionalGroup group2(String code, IInlinePiece... pieces) {
        return RendererKindsTest.group(code, pieces);
    }

    @Test
    void aSeparatorSpansARowAndATooWideSpanIsCut() {
        Card c = federation();
        EntityRenderer r = renderer(box("facts", grid("facts_layout", 2, 1, 3),
                field("name", 1), separator("line"), spanning(field("website", 2), 5), field("email", 3)));
        RenderResult result = render(r, c, RenderContext.PAGE);
        List<Object> cells = cells(result, 0);
        assertEquals(List.of(List.of(0, 0, 1), List.of(1, 0, 2), List.of(2, 0, 2), List.of(3, 0, 1)),
                cells.stream().map(GroupsAndGridsTest::place).toList());
        Map<?, ?> line = (Map<?, ?>) ((List<?>) words(cells.get(1))).get(0);
        assertEquals(Map.of("kind", "Separator", "code", "line", "spacing", "none", "direction", "horizontal",
                "children", List.of()), line);
        Map<?, ?> layout = (Map<?, ?>) ((Map<?, ?>) ((List<?>) result.filled().toJson().get("children")).get(0)).get("layout");
        assertEquals(List.of(1, 3), layout.get("columnWeights"));
        assertEquals(List.of(), RendererChecks.check(named("ok", "CARD", box("b", grid("b_layout", 2),
                spanning(field("name", 1), 2)))));
    }

    // ---- Group and Alert (RN14.1, RN14.4) ----

    @Test
    void aGroupInAPageHasFrameToneTitleAndContentAndMeltsInACell() {
        Card c = federation();
        Group org = group("org", null, DisplayTone.PRIMARY, "Organisation", field("foundedYear", 1), field("website", 2));
        org.setCollapsible(GroupCollapsible.closed);
        EntityRenderer r = renderer(field("name", 3), org);
        RenderResult page = render(r, c, RenderContext.PAGE);
        Map<String, Object> vbox = Map.of("kind", "VBoxLayout", "spacing", "small", "margins", "none",
                "alignment", "start");
        Map<String, Object> hbox = Map.of("kind", "HBoxLayout", "spacing", "small", "margins", "none",
                "alignment", "center", "wrap", false);
        assertEquals(Map.of("kind", "Group", "code", "org", "frame", "card", "tone", "PRIMARY",
                "collapsible", "closed", "children", List.of(
                        Map.of("kind", "GroupTitle", "code", "org_title", "layout", hbox, "children",
                                List.of(Map.of("kind", "run", "spans", List.of(Map.of("text", "Organisation", "role", "title"))))),
                        Map.of("kind", "GroupContent", "code", "org_content", "layout", vbox,
                                "children", List.of("1920https://chess.example.at")))),
                ((List<?>) page.filled().toJson().get("children")).get(1),
                "closed is not hidden: the content is filled; inline children of a VBox are one run (RN2.9)");

        RenderResult cell = render(r, c, RenderContext.CELL);
        assertEquals(Map.of("kind", "Group", "code", "org", "melted", true, "children", List.of(
                        Map.of("kind", "GroupContent", "code", "org_content", "layout", vbox,
                                "children", List.of("1920https://chess.example.at")))),
                ((List<?>) cell.filled().toJson().get("children")).get(1), "no frame, no title, no fold (P77 A)");
        assertEquals("Austrian Chess Federation · 1920https://chess.example.at", page.plain(),
                "plain: content only, titles left out (P90 A)");
        assertEquals(page.plain(), cell.plain());
        assertEquals(page.plain(), render(r, c, RenderContext.PLAIN).plain(), "the same plain string everywhere");
    }

    @Test
    void aGroupNeverHidesItselfButItsRuleHidesIt() {
        Card lukas = new Card(20, "Leitner, Lukas");
        Group empty = group("org", GroupFrame.line, null, "Organisation", field("website", 1));
        EntityRenderer r = renderer(field("name", 2), empty);
        Map<?, ?> node = (Map<?, ?>) ((List<?>) render(r, lukas, RenderContext.PAGE).filled().toJson().get("children")).get(1);
        assertEquals(List.of("Group", "line"), List.of(node.get("kind"), node.get("frame")), "P87 A");
        assertEquals(1, ((List<?>) node.get("children")).size(), "the title only: the content draws nothing");
        assertEquals("Leitner, Lukas", render(r, lukas, RenderContext.PAGE).plain());
        assertNull(render(r, lukas, RenderContext.CELL).filledForTransport(),
                "melted with nothing in it: no trace, one run, no tree");
        hiddenUnlessNote(empty);
        assertEquals(List.of("Leitner, Lukas"), render(r, lukas, RenderContext.PAGE).filled().getChildren());
    }

    @Test
    void anAlertInEveryToneHidesWithAnEmptyContentAndMeltsInACell() {
        Card lukas = new Card(20, "Leitner, Lukas");
        for (DisplayTone tone : DisplayTone.values()) {
            Alert a = alert("a", tone, words("a_text", "No address yet"));
            a.setTitle(slot(new AlertTitle(), "a_title", words("t", "Note")));
            RenderResult page = render(renderer(a), lukas, RenderContext.PAGE);
            Map<?, ?> node = (Map<?, ?>) ((List<?>) page.filled().toJson().get("children")).get(0);
            assertEquals(List.of("Alert", tone.name()), List.of(node.get("kind"), node.get("tone")));
            assertEquals(List.of("AlertTitle", "AlertContent"),
                    ((List<?>) node.get("children")).stream().map(n -> ((Map<?, ?>) n).get("kind")).toList());
            Map<?, ?> melted = (Map<?, ?>) ((List<?>) render(renderer(a), lukas, RenderContext.CELL).filled().toJson()
                    .get("children")).get(0);
            assertEquals(List.of(tone.name(), true, 1), List.of(melted.get("tone"), melted.get("melted"),
                    ((List<?>) melted.get("children")).size()), "the tone and the content, no title");
            assertEquals("No address yet", page.plain(), "plain: the content only");
        }
        assertEquals("NEUTRAL", ((Filled) render(renderer(alert("n", null, words("x", "hi"))), lukas, RenderContext.PAGE)
                .filled().getChildren().get(0)).getValues().get("tone"), "NEUTRAL by default");

        // the content draws nothing: an empty field, a hidden text, a spacer: no node at all
        Alert empty = alert("e", DisplayTone.WARNING, field("website", 1), hiddenUnlessNote(words("w", "x")),
                spacing("gap", null));
        empty.setTitle(slot(new AlertTitle(), "e_title", words("t", "Title alone")));
        RenderResult result = render(renderer(field("name", 2), empty), lukas, RenderContext.PAGE);
        assertEquals(List.of("Leitner, Lukas"), result.filled().getChildren(), "an empty Alert has no node");
        assertNull(result.filledForTransport());
        assertEquals(List.of(), render(renderer(alert("none", null)), lukas, RenderContext.PAGE).filled().getChildren(),
                "no content slot: nothing");
    }

    // ---- separators (RN14.5) ----

    /** Every way a piece can vanish, each between two separators in a VBox: the second separator is dropped. */
    @Test
    void separatorsTidyAroundEveryPieceThatIsNotDrawn() {
        Card lukas = new Card(20, "Leitner, Lukas");
        List<IPiece> vanishing = List.of(
                hiddenUnlessNote(badge("ruled", "x", null)),                    // hidden by a rule
                alert("emptyAlert", DisplayTone.WARNING, field("website", 1)),  // an Alert with empty content
                each("tags", "tags", "tagChip"),                                // an Each that draws nothing
                group2("opt", literal(" (", 2), field("email", 3), literal(")", 4)), // an optional group that disappears
                ref("partOf", "partOf", "cardName"),                             // a spliced piece that returns nothing
                badge("emptyBadge", "{website}", null),                          // a display leaf with empty words
                box("emptyBox", null, hiddenUnlessNote(badge("b", "x", null))));  // a Box that draws nothing
        for (IPiece piece : vanishing) {
            EntityRenderer r = renderer(field("name", 5), separator("s1"), piece, separator("s2"), badge("end", "end", null));
            r.setLayout(vbox("r_layout"));
            List<Object> children = render(r, lukas, RenderContext.PAGE).filled().getChildren();
            assertEquals(List.of("Leitner, Lukas", "Separator", "Badge"),
                    children.stream().map(c -> c instanceof Filled f ? f.getKind() : c).toList(), piece.getCode());
            assertEquals("s1", ((Filled) children.get(1)).getCode(), piece.getCode() + ": the second one goes");
        }
    }

    @Test
    void separatorsAtTheStartOrEndOrDoubledAreDroppedAndTakeTheirDirection() {
        Card c = federation();
        // start (after a hidden piece), doubled, end (before a hidden piece); a spacer is not content
        EntityRenderer r = renderer(hiddenUnlessNote(field("email", 1)), separator("s0"), field("name", 2),
                separator("s1"), spacing("gap", null), separator("s2"), field("foundedYear", 3), separator("s3"),
                hiddenUnlessNote(field("website", 4)), separator("s4"));
        List<Object> kids = render(r, c, RenderContext.PAGE).filled().getChildren();
        assertEquals(List.of("Austrian Chess Federation", "s1", "Spacing", "1920"),
                kids.stream().map(k -> k instanceof Filled f ? (Filled.isSpacer(f) ? f.getKind() : f.getCode()) : k).toList());
        assertEquals("vertical", ((Filled) kids.get(1)).getValues().get("direction"), "in an HBoxLayout");
        r.setLayout(vbox("r_layout"));
        assertEquals("horizontal", ((Filled) render(r, c, RenderContext.PAGE).filled().getChildren().get(1))
                .getValues().get("direction"), "in a VBoxLayout");
        assertEquals("Austrian Chess Federation · 1920", render(r, c, RenderContext.PAGE).plain(),
                "a Separator gives nothing in plain text, and no separator around it");

        // a cell: no separators at all; one run with a dropped separator sends no tree (RN8)
        EntityRenderer oneRun = renderer(field("name", 1), separator("s"));
        RenderResult cell = render(oneRun, c, RenderContext.CELL);
        assertEquals(List.of("Austrian Chess Federation"), cell.filled().getChildren());
        assertNull(cell.filledForTransport(), "a plain run sends no tree");
        assertEquals(Map.of("plain", "Austrian Chess Federation"), cell.toTransportJson());
        assertTrue(render(r, c, RenderContext.CELL).filled().getChildren().stream().noneMatch(RenderService::isSeparator));
    }

    // ---- the reduced contact card (RN14.9, R2A parts) ----

    /** The card of RN14.10 R2A, built with R2A's parts: the Group's content in a grid, no icon, no roles. */
    static EntityRenderer reducedCard() {
        Box header = box("header", null, field("name", 1),
                group2("since", literal(" (since ", 2), yearField("sinceYear"), literal(")", 3)));
        OptionalGroup founded = group2("foundedRow", literal("Founded: ", 4), yearField("founded"));
        OptionalGroup website = group2("websiteRow", literal("Website: ", 5), field("website", 6));
        OptionalGroup email = spanning(group2("emailRow", literal("Email: ", 7), field("email", 8)), 2);
        OptionalGroup partOf = group2("partOfRow", literal("Part of: ", 9), ref("partOf", "partOf", "cardName"));
        Group org = group("organisation", GroupFrame.card, DisplayTone.PRIMARY, "Organisation",
                founded, website, email, partOf);
        org.getContent().setLayout(grid("organisation_content_layout", 2));
        hiddenUnlessFounded(org);
        Each tags = each("tags", "tags", "tagChip");
        tags.setEmpty(EachTest.empty("tags_empty", words("noTags", "no tags")));
        Alert noAddress = alert("noAddress", DisplayTone.WARNING, words("noAddress_text", "No address yet"));
        noAddress.setVisibilityRule(EachTest.negated(rule(78, "website", null)));
        EntityRenderer r = renderer(header, separator("s1"), org, separator("s2"), tags, noAddress);
        r.setCode("contactCard");
        r.setLayout(vbox("contactCard_layout"));
        return r;
    }

    private static Field yearField(String code) {
        Field f = field("foundedYear", 10);
        f.setCode(code);
        f.setFormat(sciens.cyrodracs.renderer.format.Format.year);
        return f;
    }

    private static void hiddenUnlessFounded(Group g) {
        g.setVisibilityRule(rule(79, "foundedYear", null));
    }

    @Test
    void theReducedCardReflowsMeltsAndKeepsOnePlainString() {
        EntityRenderer r = reducedCard();
        Card fed = federation();
        RenderResult page = render(r, fed, RenderContext.PAGE);
        assertEquals("Austrian Chess Federation (since 1920) · Founded: 1920 · Website: https://chess.example.at"
                + " · Email: office@chess-federation.example.at · Partner", page.plain(), "no Alert: it has a website");
        Card graz = club();
        RenderResult grazPage = render(r, graz, RenderContext.PAGE);
        assertEquals("Chess Club Graz (since 1898) · Founded: 1898 · Part of: Austrian Chess Federation · Member"
                + " · No address yet", grazPage.plain(), "website and email close their gap");
        List<?> content = (List<?>) ((Map<?, ?>) ((List<?>) ((Map<?, ?>) ((List<?>) grazPage.filled().toJson()
                .get("children")).get(2)).get("children")).get(1)).get("children");
        assertEquals(List.of(List.of(0, 0, 1), List.of(0, 1, 1)), content.stream().map(GroupsAndGridsTest::place).toList());
        Card lukas = new Card(20, "Leitner, Lukas");
        RenderResult lukasPage = render(r, lukas, RenderContext.PAGE);
        assertEquals("Leitner, Lukas · no tags · No address yet", lukasPage.plain());
        assertEquals(List.of("Box", "Separator", "Each", "Alert"), lukasPage.filled().getChildren().stream()
                .map(c -> ((Filled) c).getKind()).toList(), "the Group is hidden, so s2 meets s1 and goes");
        for (Card c : List.of(fed, graz, lukas)) {
            String plain = render(r, c, RenderContext.PAGE).plain();
            assertEquals(plain, render(r, c, RenderContext.CELL).plain(), c.name);
            assertEquals(plain, render(r, c, RenderContext.PLAIN).plain(), c.name);
            assertTrue(render(r, c, RenderContext.CELL).filled().getChildren().stream()
                    .noneMatch(RenderService::isSeparator), "no separators in a cell");
        }
        assertEquals(List.of(), RendererChecks.check(r), "the card is clean");
    }

    // ---- checker (RN14.10) ----

    @Test
    void theCheckerKnowsSpansHintsTonesFoldingSlotsAndCodes() {
        Group lineWithTone = group("g1", GroupFrame.line, DisplayTone.SUCCESS, "T", field("name", 1));
        Group noneWithTone = group("g2", GroupFrame.none, DisplayTone.NEUTRAL, "T", field("email", 2));
        Group foldNoTitle = group("g3", null, null, null, field("website", 3));
        foldNoTitle.setCollapsible(GroupCollapsible.open);
        Group badCodes = group("g4", null, null, "T", field("note", 4));
        badCodes.getTitle().setCode("title");
        badCodes.getContent().setCode("g1_content"); // taken by g1's content
        badCodes.getContent().setLayout(grid("layout", 2));
        Alert emptyAlert = new Alert();
        emptyAlert.setCode("a1");
        Box wide = box("wide", grid("wide_layout", 2), spanning(field("foundedYear", 5), 3),
                spanning(literal("Founded", 6), 1));
        Field stretched = field("partOf", 7);
        stretched.setHints(hints("partOf_hints", 1, null));
        Box inGrid = box("inGrid", grid("inGrid_layout", 1), stretched);
        Box spanInBox = box("spanInBox", vbox("spanInBox_layout"), spanning(badge("bb", "x", null), 2));
        Box noColumns = box("noColumns", grid("noColumns_layout", 0), field("id", 8));
        Box badWeights = box("badWeights", grid("badWeights_layout", 2, 1), field("tags", 9));
        EntityRenderer r = renderer(lineWithTone, noneWithTone, foldNoTitle, badCodes, emptyAlert, wide, inGrid,
                spanInBox, noColumns, badWeights);
        assertEquals(List.of("TONE_NOT_DRAWN", "TONE_NOT_DRAWN", "COLLAPSIBLE_WITHOUT_TITLE",
                        "HELPER_CODE", "HELPER_CODE", "DUPLICATE_CODE", "HELPER_CODE",
                        "ALERT_WITHOUT_CONTENT", "GRID_SPAN_TOO_WIDE", "IGNORED_HINT", "IGNORED_HINT",
                        "GRID_NO_COLUMNS", "GRID_BAD_WEIGHTS"),
                codes(RendererChecks.check(r)));
    }

    @Test
    void hintsOnRefsAndWordsPlaceTheirCellInAGridAndAnEmptySlotIsReported() {
        Ref partOf = ref("partOf", "partOf", "cardName");
        partOf.setHints(hints("partOf_hints", null, Alignment.end));
        Group g = group("g", null, null, "T");
        g.setContent(slot(new GroupContent(), "g_content"));
        EntityRenderer r = renderer(box("b", grid("b_layout", 2), partOf, spanning(text("Founded {foundedYear}", 1), 2)), g);
        assertEquals(List.of("EMPTY_BOX"), codes(RendererChecks.check(r)), "no IGNORED_HINT, no HINT_ON_INLINE in a grid");
        Card graz = club();
        List<Object> cells = cells(render(renderer(box("b", grid("b_layout", 2), partOf,
                spanning(text("Founded {foundedYear}", 1), 2))), graz, RenderContext.PAGE), 0);
        assertEquals("end", ((Map<?, ?>) cells.get(0)).get("alignment"), "the Ref's hints place its cell");
        assertEquals(List.of(1, 0, 2), place(cells.get(1)));
        assertEquals(List.of("Founded 1898"), words(cells.get(1)));
    }
}

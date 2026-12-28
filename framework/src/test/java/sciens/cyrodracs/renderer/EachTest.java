package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.BoxesTest.vbox;
import static sciens.cyrodracs.renderer.DisplayLeavesTest.badge;
import static sciens.cyrodracs.renderer.RefsTest.named;
import static sciens.cyrodracs.renderer.RefsTest.ref;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * Each with reverse paths of renderables.md step 1b (phase 1b-4): the kinds
 * Each and EachEmpty outside production (RN11), loading from rows, items drawn
 * by a named item renderer as chips or as text (RN2.4, P28 A), the maximum and
 * "+n", the empty slot (P34 A), the order of the item renderer's sort fields,
 * the plain string (RN7.2), visibility rules on reverse paths (RN3.2), the
 * cycle guard (RN12), the collect phase for reverse paths (RN6.4: one load per
 * reverse path for all records) and the checker.
 */
class EachTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private final MetamodelRegistry registry = MetamodelConfiguration.withStep1bKinds();

    // ---- records: contacts, their tags (a link entity) and addresses, all pointing at the contact ----

    public static class Org {
        public Long id;
        public String name;
        public Org partOf;
        public List<Tag> favourites = new ArrayList<>();

        Org(long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
        public Org getPartOf() { return partOf; }
        public List<Tag> getFavourites() { return favourites; }
    }

    /** A tag; {@code loaded} false stands for an unloaded proxy (collect tests). */
    public static class Tag {
        public Long id;
        public String name;
        public boolean loaded = true;

        Tag(long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() { return id; }
        public String getName() {
            if (!loaded) throw new IllegalStateException("Tag " + id + " read before it was loaded");
            return name;
        }
    }

    /** The link entity: one tag on one contact ({@code Tagging.org}). */
    public static class Tagging {
        public Long id;
        public Org org;
        public Tag tag;

        Tagging(long id, Org org, Tag tag) {
            this.id = id;
            this.org = org;
            this.tag = tag;
        }

        public Long getId() { return id; }
        public Org getOrg() { return org; }
        public Tag getTag() { return tag; }
    }

    public static class Addr {
        public Long id;
        public Org org;
        public String street;
        public String city;

        Addr(long id, Org org, String street, String city) {
            this.id = id;
            this.org = org;
            this.street = street;
            this.city = city;
        }

        public Long getId() { return id; }
        public Org getOrg() { return org; }
        public String getStreet() { return street; }
        public String getCity() { return city; }
    }

    private final Tag partner = new Tag(3, "Partner");
    private final Tag member = new Tag(5, "Member");
    private final Tag vip = new Tag(1, "VIP");
    private final Tag board = new Tag(6, "Board");

    private final Org federation = new Org(1, "Austrian Chess Federation");
    private final Org club = new Org(3, "Chess Club Graz");
    private final Org karl = new Org(12, "Berger, Karl");
    private final Org lukas = new Org(20, "Leitner, Lukas");

    private final List<Object> pool = List.of(
            new Tagging(1, federation, partner), new Tagging(3, club, member),
            new Tagging(13, karl, vip), new Tagging(14, karl, board),
            new Addr(1, federation, "Prinz-Eugen-Straße 12", "Wien"), new Addr(2, federation, "Postfach 7", "Wien"),
            new Addr(3, club, "Sporgasse 3", "Graz"), new Addr(4, karl, "Hauptplatz 1", "Linz"));

    // ---- builders ----

    static Each each(String code, String path, String renderer) {
        Each e = new Each();
        e.setCode(code);
        e.setPath(path);
        e.setRenderer(renderer);
        return e;
    }

    static EachEmpty empty(String code, IPiece... children) {
        EachEmpty slot = new EachEmpty();
        slot.setCode(code);
        slot.setChildren(List.of(children));
        return slot;
    }

    static Chip chipAt(String code, String path) {
        Chip c = new Chip();
        c.setCode(code);
        c.setPath(path);
        return c;
    }

    static VisibilityRule negated(VisibilityRule rule) {
        rule.setNegate(true);
        return rule;
    }

    /** contactTagChip (RN14.9): entity Tagging, a Chip with the path tag.name. */
    private final EntityRenderer tagChip = named("contactTagChip", "TAGGING", chipAt("chip", "tag.name"));
    /** One address as a line: street, city. */
    private final EntityRenderer addressLine = named("addressLine", "ADDR", field("street", 1),
            literal(", ", 2), field("city", 3));

    private static Function<String, EntityRenderer> lookup(EntityRenderer... renderers) {
        Map<String, EntityRenderer> map = new LinkedHashMap<>();
        for (EntityRenderer r : renderers) map.put(r.getCode(), r);
        return map::get;
    }

    private RenderService service(EntityRenderer... renderers) {
        return new RenderService().withRenderers(lookup(renderers));
    }

    /** Renders the records in two phases with the in-memory pool as the children's source. */
    private List<RenderResult> renderAll(EntityRenderer r, List<?> records, RenderContext ctx, EntityRenderer... others) {
        return service(others).renderAll(r, records, ctx, GB, RenderCollector.RecordLoader.inMemory(pool));
    }

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx, EntityRenderer... others) {
        return renderAll(r, List.of(record), ctx, others).get(0);
    }

    // ---- production unchanged (RN11) ----

    @Test
    void eachIsAStep1bKindOutsideProduction() {
        for (String kind : List.of("Each", "EachEmpty")) {
            assertTrue(MetamodelConfiguration.frameworkRegistry().kind(kind).isEmpty(), kind + " not in production");
            assertTrue(registry.kind(kind).isPresent(), kind);
        }
        assertTrue(MetamodelConfiguration.STEP_1B_KINDS.containsAll(List.of(Each.class, EachEmpty.class)));
        List<String> lines = TypeRowView.lines(registry);
        for (String line : List.of("Each|-|children|1|0|sciens.cyrodracs.renderer.Each",
                "EachPath|Each|path|0|0|java.lang.String",
                "EachRenderer|Each|renderer|0|0|java.lang.String",
                "EachEmpty|-|empty|0|0|sciens.cyrodracs.renderer.EachEmpty")) {
            assertTrue(lines.contains(line), line + " in " + lines);
        }
        assertTrue(TypeRowView.lines(MetamodelConfiguration.frameworkRegistry()).stream()
                .noneMatch(l -> l.startsWith("Each")));
        for (String parent : List.of("EntityRenderer", "Box", "EachEmpty")) {
            assertTrue(registry.kind(parent).orElseThrow().relation("children").orElseThrow().allowedKinds()
                    .contains("Each"), "an Each may stand in " + parent);
        }
        assertFalse(registry.kind("OptionalGroup").orElseThrow().relation("children").orElseThrow().allowedKinds()
                .contains("Each"), "an Each is a block: an optional group refuses it (P42 A, RN2.9)");
    }

    // ---- loading ----

    @Test
    void loadsAnEachWithItsEmptySlotFromRows() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "contactTags");
        var name = rows.add(2, r, "Field", "name");
        rows.add(3, name, "FieldPath", "name");
        var tags = rows.add(4, r, "Each", "tags");
        rows.add(5, tags, "EachPath", "Tagging.org");
        rows.add(6, tags, "EachRenderer", "contactTagChip");
        rows.add(7, tags, "EachShowAs", "text", "text");
        rows.add(8, tags, "EachMax", "1");
        var slot = rows.add(9, tags, "EachEmpty", "tags_empty");
        var noTags = rows.add(10, slot, "Text", "noTags");
        rows.add(11, noTags, "TextWords", "no tags");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        Each e = (Each) loaded.root().getChildren().get(1);
        assertEquals(List.of("Tagging.org", "contactTagChip", "text", "1", "tags_empty"),
                List.of(e.getPath(), e.getRenderer(), e.getShowAs().name(), e.getMax().toString(),
                        e.getEmpty().getCode()));
        assertEquals(List.of(), RendererChecks.check(loaded.root()));

        assertEquals("Berger, Karl · VIP +1 more", render(loaded.root(), karl, RenderContext.PLAIN, tagChip).plain());
        assertEquals("Leitner, Lukas · no tags", render(loaded.root(), lukas, RenderContext.PLAIN, tagChip).plain());
    }

    // ---- items (RN2.4, P28 A) ----

    @Test
    void chipsAreTheItemRenderersBlocksPlacedByTheEachsLayout() {
        EntityRenderer r = named("contactTags", "ORG", field("name", 1), each("tags", "Tagging.org", "contactTagChip"));
        RenderResult result = render(r, karl, RenderContext.PAGE, tagChip);
        Map<String, Object> json = result.filled().toJson();
        Map<String, Object> layout = new LinkedHashMap<>();
        layout.put("kind", "HBoxLayout");
        layout.put("spacing", "small");
        layout.put("margins", "none");
        layout.put("alignment", "center");
        layout.put("wrap", true);
        assertEquals(List.of("Berger, Karl", Map.of("kind", "Each", "code", "tags", "layout", layout, "children", List.of(
                Map.of("kind", "Chip", "code", "chip", "tone", "NEUTRAL", "children", List.of("VIP")),
                Map.of("kind", "Chip", "code", "chip", "tone", "NEUTRAL", "children", List.of("Board"))))),
                json.get("children"), "an Each is a block; by default its chips sit in a row that wraps");
        assertEquals("Berger, Karl · VIP, Board", result.plain(), "RN7.2: the items joined with \", \"");
        Filled first = (Filled) ((Filled) result.filled().getChildren().get(1)).getChildren().get(0);
        assertEquals(new Filled.Origin("TAGGING", 13L), first.getOrigin(), "RN8: blocks of an item keep its record");
    }

    @Test
    void itemsAsLinesInAVBoxAndAsTextWithTheirSeparator() {
        Each lines = each("addresses", "Addr.org", "addressLine");
        lines.setLayout(vbox("addresses_layout"));
        EntityRenderer list = named("contactAddresses", "ORG", field("name", 1), lines);
        RenderResult page = render(list, federation, RenderContext.PAGE, addressLine);
        Filled e = (Filled) page.filled().getChildren().get(1);
        assertEquals(List.of("Prinz-Eugen-Straße 12, Wien", "Postfach 7, Wien"), e.getChildren(),
                "each item's inline pieces are one run of their own");
        assertEquals("VBoxLayout", ((Map<?, ?>) e.getValues().get("layout")).get("kind"));
        assertEquals("Austrian Chess Federation · Prinz-Eugen-Straße 12, Wien, Postfach 7, Wien", page.plain());

        Each text = each("addresses", "Addr.org", "addressLine");
        text.setShowAs(EachShowAs.text);
        text.setSeparator(" / ");
        EntityRenderer asText = named("contactAddressText", "ORG", text);
        RenderResult cell = render(asText, federation, RenderContext.CELL, addressLine);
        assertEquals(List.of("Prinz-Eugen-Straße 12, Wien / Postfach 7, Wien"),
                ((Filled) cell.filled().getChildren().get(0)).getChildren(), "show as text: one text run");
        assertEquals("Prinz-Eugen-Straße 12, Wien / Postfach 7, Wien", cell.plain());
    }

    @Test
    void atMostMaxItemsThenTheMoreWords() {
        Each tags = each("tags", "Tagging.org", "contactTagChip");
        tags.setMax(1);
        EntityRenderer r = named("contactTags", "ORG", tags);
        RenderResult result = render(r, karl, RenderContext.CELL, tagChip);
        Filled e = (Filled) result.filled().getChildren().get(0);
        assertEquals(2, e.getChildren().size());
        assertEquals("+1 more", e.getChildren().get(1), "the rest as words after the last chip");
        assertEquals("VIP +1 more", result.plain());
        tags.setMoreWords("und {n} weitere");
        tags.setShowAs(EachShowAs.text);
        assertEquals(List.of("VIP und 1 weitere"),
                ((Filled) render(r, karl, RenderContext.CELL, tagChip).filled().getChildren().get(0)).getChildren());
        tags.setMax(5);
        assertEquals("VIP, Board", render(r, karl, RenderContext.PLAIN, tagChip).plain(), "fewer than max: no words");
    }

    @Test
    void itemsFollowTheItemRenderersSortFields() {
        SortField byName = new SortField();
        byName.setField("tag.name");
        byName.setDirection(SortDirection.ASC);
        EntityRenderer sortedChip = named("sortedChip", "TAGGING", chipAt("chip", "tag.name"));
        sortedChip.setSortFields(List.of(byName));
        EntityRenderer r = named("contactTags", "ORG", each("tags", "Tagging.org", "sortedChip"));
        assertEquals("Board, VIP", render(r, karl, RenderContext.PLAIN, sortedChip).plain());
        byName.setDirection(SortDirection.DESC);
        assertEquals("VIP, Board", render(r, karl, RenderContext.PLAIN, sortedChip).plain());
        assertEquals("VIP, Board", render(named("x", "ORG", each("tags", "Tagging.org", "contactTagChip")), karl,
                RenderContext.PLAIN, tagChip).plain(), "without sort fields: as loaded, by id");
    }

    @Test
    void aListPathOfTheRecordWorksInMemory() {
        club.favourites = List.of(member, partner);
        EntityRenderer tagName = named("tagName", "TAG", field("name", 1));
        EntityRenderer r = named("favourites", "ORG", each("fav", "favourites", "tagName"));
        assertEquals("Member, Partner",
                service(tagName).render(r, club, RenderContext.PLAIN, GB).plain(),
                "a list path needs no collect phase");
        assertEquals("", service(tagName).render(r, lukas, RenderContext.PLAIN, GB).plain());
    }

    // ---- empty (P34 A) ----

    @Test
    void anEmptyListShowsTheEmptySlotOrNothing() {
        Each tags = each("tags", "Tagging.org", "contactTagChip");
        tags.setEmpty(empty("tags_empty", text("no tags", 9)));
        EntityRenderer r = named("contactTags", "ORG", field("name", 1), tags, literal("!", 2));
        RenderResult result = render(r, lukas, RenderContext.PAGE, tagChip);
        Map<String, Object> slotLayout = new LinkedHashMap<>();
        slotLayout.put("kind", "HBoxLayout");
        slotLayout.put("spacing", "small");
        slotLayout.put("margins", "none");
        slotLayout.put("alignment", "center");
        slotLayout.put("wrap", false);
        Map<?, ?> e = (Map<?, ?>) ((List<?>) result.filled().toJson().get("children")).get(1);
        assertEquals(List.of(Map.of("kind", "EachEmpty", "code", "tags_empty", "layout", slotLayout,
                "children", List.of("no tags"))), e.get("children"));
        assertEquals("Leitner, Lukas · no tags · !", result.plain(), "RN7.2: the empty slot gives its words");

        tags.setEmpty(null);
        RenderResult none = render(r, lukas, RenderContext.PAGE, tagChip);
        assertEquals(List.of("Leitner, Lukas!"), none.filled().getChildren(),
                "no empty slot: the Each is not drawn and leaves no trace");
    }

    @Test
    void itemsThatDrawNothingCountAsNoItems() {
        EntityRenderer blank = named("blank", "TAGGING", group("g", literal("#", 2), field("tag.name", 3)));
        Tag nameless = new Tag(9, null);
        Org o = new Org(50, "Nameless");
        List<Object> withNameless = new ArrayList<>(pool);
        withNameless.add(new Tagging(50, o, nameless));
        Each tags = each("tags", "Tagging.org", "blank");
        tags.setEmpty(empty("tags_empty", text("no tags", 9)));
        EntityRenderer r = named("contactTags", "ORG", tags);
        assertEquals("no tags", service(blank).renderAll(r, List.of(o), RenderContext.PLAIN, GB,
                RenderCollector.RecordLoader.inMemory(withNameless)).get(0).plain(),
                "the only item draws nothing (its group disappears): the empty slot shows");
    }

    // ---- rules on reverse paths (RN3.2, RN14.11) ----

    @Test
    void aRuleOnAReversePathTestsWhetherTheRecordHasChildren() {
        Text noAddress = text("No address yet", 2);
        noAddress.setVisibilityRule(negated(rule(7, "Addr.org", null)));
        Badge hasTags = badge("tagged", "tagged", DisplayTone.PRIMARY);
        hasTags.setVisibilityRule(rule(8, "Tagging.org", null));
        EntityRenderer r = named("contactCheck", "ORG", field("name", 1), literal(" · ", 3), noAddress, hasTags);
        List<RenderResult> results = renderAll(r, List.of(federation, lukas), RenderContext.PLAIN);
        assertEquals("Austrian Chess Federation · tagged", results.get(0).plain(),
                "the run ends with \" · \", so no second separator before the badge (RN7.2)");
        assertEquals("Leitner, Lukas · No address yet", results.get(1).plain(),
                "Lukas has no address and no tag (the dump's contact 20)");
    }

    @Test
    void withoutTheCollectPhaseAReversePathGivesAnErrorPieceNotAQuery() {
        Text noAddress = text("No address yet", 2);
        noAddress.setVisibilityRule(negated(rule(7, "Addr.org", null)));
        EntityRenderer r = named("contactCheck", "ORG", field("name", 1), noAddress,
                each("tags", "Tagging.org", "contactTagChip"));
        RenderResult result = service(tagChip).render(r, lukas, RenderContext.PAGE, GB);
        assertEquals(List.of("Leitner, Lukas",
                Map.of("kind", "Error", "code", "text2", "message", "children not collected",
                        "children", List.of("\u26a0 text2")),
                Map.of("kind", "Error", "code", "tags", "message", "children not collected",
                        "children", List.of("\u26a0 tags"))), result.filled().toJson().get("children"));
        assertEquals("Leitner, Lukas · ? · ?", result.plain());
    }

    @Test
    void anUnknownItemRendererGivesAnErrorPiece() {
        EntityRenderer r = named("x", "ORG", field("name", 1), each("tags", "Tagging.org", "nope"));
        assertEquals("Berger, Karl · ?", render(r, karl, RenderContext.PLAIN, tagChip).plain());
    }

    // ---- cycle guard (RN12: the limit covers Each) ----

    @Test
    void anEachThatRecursesThroughDataStopsAtACycle() {
        EntityRenderer tree = named("orgTree", "ORG", field("name", 1),
                each("members", "Org.partOf", "orgTree"));
        Org a = new Org(100, "A");
        Org b = new Org(101, "B");
        Org c = new Org(102, "C");
        b.partOf = a;
        c.partOf = b;
        List<Object> orgs = List.of(a, b, c);
        RenderService service = service(tree);
        assertEquals("A · B · C", service.renderAll(tree, List.of(a), RenderContext.PLAIN, GB,
                RenderCollector.RecordLoader.inMemory(orgs)).get(0).plain(), "a legitimate tree: A > B > C");
        a.partOf = c; // A > B > C > A
        RenderResult cycle = service.renderAll(tree, List.of(a), RenderContext.PAGE, GB,
                RenderCollector.RecordLoader.inMemory(orgs)).get(0);
        assertEquals("A · B · C · ?", cycle.plain(), "C meets A again: an error piece");
    }

    // ---- collect phase (RN6.4) ----

    /** The in-memory pool as a loader that logs its child loads and loads unloaded tags in one batch per round. */
    private final class CountingLoader implements RenderCollector.RecordLoader {
        final RenderCollector.RecordLoader inner = RenderCollector.RecordLoader.inMemory(pool);
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean isLoaded(Object record) {
            return !(record instanceof Tag t) || t.loaded;
        }

        @Override
        public int load(Collection<?> records) {
            List<Long> ids = new ArrayList<>();
            for (Object r : records) {
                ((Tag) r).loaded = true;
                ids.add(((Tag) r).id);
            }
            ids.sort(null);
            calls.add("load " + ids);
            return 1;
        }

        @Override
        public int loadChildren(ReversePath path, Collection<?> parents, RelatedChildren into) {
            calls.add("children " + path + " of " + parents.size());
            return inner.loadChildren(path, parents, into);
        }
    }

    @Test
    void theCollectPhaseLoadsEachReversePathOnceForAllRecordsAndThenTheItemsNeeds() {
        for (Tag t : List.of(partner, member, vip, board)) t.loaded = false;
        Text noAddress = text("No address yet", 2);
        noAddress.setVisibilityRule(negated(rule(7, "Addr.org", null)));
        Each tags = each("tags", "Tagging.org", "contactTagChip");
        tags.setEmpty(empty("tags_empty", text("no tags", 9)));
        Each addresses = each("addresses", "Addr.org", "addressLine");
        EntityRenderer card = named("card", "ORG", field("name", 1), tags, addresses, noAddress);
        List<Org> orgs = List.of(federation, club, karl, lukas);

        CountingLoader loader = new CountingLoader();
        RenderCollector collector = new RenderCollector(lookup(tagChip, addressLine), loader);
        RenderCollector.Stats stats = collector.collect(card, orgs);
        assertEquals(List.of("children Tagging.org of 4", "children Addr.org of 4", "load [1, 3, 5, 6]"),
                loader.calls, "round 1: one load per reverse path for all four records; round 2: the tags the"
                        + " chips read, in one batch");
        assertEquals(new RenderCollector.Stats(2, 12, 3, 8), stats);

        List<RenderResult> results = service(tagChip, addressLine).renderAll(card, orgs, RenderContext.PLAIN, GB,
                RenderCollector.RecordLoader.inMemory(pool));
        assertEquals("Chess Club Graz · Member · Sporgasse 3, Graz", results.get(1).plain());
        assertEquals("Leitner, Lukas · no tags · No address yet", results.get(3).plain());
        RenderCollector.Stats again = new RenderCollector(lookup(tagChip, addressLine), loader).collect(card, orgs);
        assertEquals(1, again.rounds(), "a new collector loads the children again (one round), the tags are in memory");
    }

    // ---- checker (RN2.4, RN3.2, RN12) ----

    private static Class<?> classOf(String type) {
        return switch (type) {
            case "ORG" -> Org.class;
            case "TAG" -> Tag.class;
            case "TAGGING" -> Tagging.class;
            case "ADDR" -> Addr.class;
            default -> null;
        };
    }

    @Test
    void theCheckerKnowsItemRenderersPathsTypesLayoutsAndReverseRules() {
        EntityRenderer framed = named("framedLine", "ADDR", field("street", 1));
        framed.setLayout(vbox("framedLine_layout"));
        EntityRenderer tagName = named("tagName", "TAG", field("name", 1));
        Each unknown = each("u", "Tagging.org", "nope");
        Each badPath = each("p", "Sponsor.org", "contactTagChip");
        Each badField = each("f", "Tagging.owner", "contactTagChip");
        Each notAList = each("n", "partOf", "tagName");
        Each wrongParent = each("w", "Tagging.tag", "contactTagChip");
        Each wrongType = each("t", "Addr.org", "contactTagChip");
        Each listWrongType = each("l", "favourites", "addressLine");
        Each rootLayout = each("r", "Addr.org", "framedLine");
        Each blockAsText = each("b", "Tagging.org", "contactTagChip");
        blockAsText.setShowAs(EachShowAs.text);
        Text ruled = text("x", 5);
        ruled.setVisibilityRule(rule(6, "Adress.org", null));
        Text ruledWrong = text("y", 7);
        ruledWrong.setVisibilityRule(rule(8, "Tagging.tag", null));
        EntityRenderer org = named("orgChecks", "ORG", unknown, badPath, badField, notAList, wrongParent, wrongType,
                listWrongType, rootLayout, blockAsText, ruled, ruledWrong);
        List<EntityRenderer> all = List.of(tagChip, addressLine, framed, tagName, org);
        assertEquals(List.of("EACH_UNKNOWN_RENDERER", "EACH_UNKNOWN_PATH", "EACH_UNKNOWN_PATH", "EACH_NOT_A_LIST",
                "REVERSE_PATH_WRONG_PARENT", "EACH_WRONG_TYPE", "EACH_WRONG_TYPE", "EACH_ROOT_LAYOUT",
                "EACH_BLOCK_AS_TEXT", "REVERSE_PATH_UNKNOWN", "REVERSE_PATH_WRONG_PARENT"),
                codes(RendererChecks.checkEaches(all, EachTest::classOf)));

        EntityRenderer tree = named("orgTree", "ORG", field("name", 1), each("members", "Org.partOf", "orgTree"));
        List<ConfigIssue> cycles = RendererChecks.checkRefs(List.of(tree), EachTest::classOf);
        assertEquals(List.of("REF_CYCLE"), codes(cycles), "the cycle check follows Each (RN12)");
        assertTrue(cycles.get(0).message().contains("orgTree \u2192 orgTree"), cycles.get(0).message());

        EntityRenderer clean = named("card", "ORG", field("name", 1),
                each("tags", "Tagging.org", "contactTagChip"), each("addresses", "Addr.org", "addressLine"),
                each("fav", "favourites", "tagName"));
        assertEquals(List.of(), RendererChecks.checkEaches(List.of(tagChip, addressLine, tagName, clean),
                EachTest::classOf));
        assertEquals(List.of(), RendererChecks.checkEaches(List.of(clean), null).stream()
                .filter(i -> !i.code().equals("EACH_UNKNOWN_RENDERER")).toList(), "without classes: no type checks");
    }

    @Test
    void theTreeCheckKnowsTheEmptySlotTheMaximumAndReversePathsInValues() {
        Each tags = each("tags", "Tagging.org", "contactTagChip");
        tags.setMax(0);
        tags.setEmpty(empty("noTags"));
        Each ok = each("more", "Addr.org", "addressLine");
        ok.setEmpty(empty("more_empty", text("no address", 4)));
        EntityRenderer r = named("orgChecks", "ORG", tags, ok, field("Addr.org", 3));
        assertEquals(List.of("EACH_BAD_MAX", "HELPER_CODE", "EMPTY_BOX", "REVERSE_PATH_IN_VALUE"),
                codes(RendererChecks.check(r)));
    }

    @Test
    void reversePathsAreTwoPartsWithAClassName() {
        assertEquals(new ReversePath("Contact2Tag", "contact"), ReversePath.parse("Contact2Tag.contact"));
        for (String forward : List.of("name", "company.name", "series.organiser.name", "Address", "Address.",
                "Address.contact.name", ".x")) {
            assertNull(ReversePath.parse(forward), forward);
        }
        assertEquals("Address.contact", new ReversePath("Address", "contact").toString());
        assertNotNull(ref("x", "y", "z"));
    }
}

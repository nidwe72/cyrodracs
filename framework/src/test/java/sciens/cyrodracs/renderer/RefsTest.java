package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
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
import static sciens.cyrodracs.renderer.BoxesTest.box;
import static sciens.cyrodracs.renderer.BoxesTest.hints;
import static sciens.cyrodracs.renderer.BoxesTest.vbox;
import static sciens.cyrodracs.renderer.DisplayLeavesTest.badge;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * Ref of renderables.md step 1b (phase 1b-3): the kind outside production
 * (RN11), loading from rows, splicing the target renderer's children (RN2.4,
 * RN2.9, P24 A, P36 A), NULL references, rules on the outer and the target
 * record, the origin of spliced blocks (RN8), the plain string (RN7.2), the
 * cycle guard at render time and in the checker (RN12), the other Ref checks,
 * and the collect phase (RN6.4) with a loader that counts its batches.
 */
class RefsTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private final MetamodelRegistry registry = MetamodelConfiguration.withStep1bKinds();

    // ---- records: an organisation with a parent, an event with an organiser ----

    /** A contact with an id and a parent; {@code loaded} false stands for an unloaded proxy (collect tests). */
    public static class Org {
        public Long id;
        public String name;
        public Org partOf;
        public boolean loaded = true;

        Org(long id, String name, Org partOf) {
            this.id = id;
            this.name = name;
            this.partOf = partOf;
        }

        public Long getId() { return id; }
        public String getName() { check(); return name; }
        public Org getPartOf() { check(); return partOf; }

        private void check() {
            if (!loaded) throw new IllegalStateException("Org " + id + " read before it was loaded");
        }
    }

    public static class Event {
        public Long id;
        public String name;
        public Integer year;
        public Org organiser;
        public String note;

        Event(long id, String name, Integer year, Org organiser) {
            this.id = id;
            this.name = name;
            this.year = year;
            this.organiser = organiser;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
        public Integer getYear() { return year; }
        public Org getOrganiser() { return organiser; }
        public String getNote() { return note; }
    }

    static Ref ref(String code, String path, String renderer) {
        Ref r = new Ref();
        r.setCode(code);
        r.setPath(path);
        r.setRenderer(renderer);
        return r;
    }

    static EntityRenderer named(String code, String entityType, IPiece... pieces) {
        EntityRenderer r = renderer(pieces);
        r.setCode(code);
        r.setEntityType(entityType);
        return r;
    }

    private static Function<String, EntityRenderer> lookup(EntityRenderer... renderers) {
        Map<String, EntityRenderer> map = new LinkedHashMap<>();
        for (EntityRenderer r : renderers) map.put(r.getCode(), r);
        return map::get;
    }

    private static RenderService service(EntityRenderer... renderers) {
        return new RenderService().withRenderers(lookup(renderers));
    }

    private final Org federation = new Org(1, "Austrian Chess Federation", null);
    private final Org club = new Org(3, "Chess Club Graz", federation);

    /** contactName: {@code {{name}}}, as the demo's. */
    private final EntityRenderer contactName = named("contactName", "CONTACT", field("name", 1));

    // ---- in production since phase 3-0 (V0072, RN15.6) ----

    @Test
    void refIsAStep1bKindInProduction() {
        assertTrue(MetamodelConfiguration.frameworkRegistry().kind("Ref").isPresent(), "in production since 3-0");
        assertTrue(MetamodelConfiguration.STEP_1B_KINDS.contains(Ref.class));
        assertTrue(MetamodelConfiguration.FRAMEWORK_KINDS.contains(Ref.class));
        assertTrue(registry.kind("Ref").isPresent());
        List<String> lines = TypeRowView.lines(registry);
        for (String line : List.of("Ref|-|children|1|0|sciens.cyrodracs.renderer.Ref",
                "RefPath|Ref|path|0|0|java.lang.String",
                "RefRenderer|Ref|renderer|0|0|java.lang.String")) {
            assertTrue(lines.contains(line), line + " in " + lines);
        }
        assertTrue(TypeRowView.lines(MetamodelConfiguration.frameworkRegistry()).contains("Ref|-|children|1|0|sciens.cyrodracs.renderer.Ref"));
        for (String parent : List.of("EntityRenderer", "OptionalGroup", "Box")) {
            assertTrue(registry.kind(parent).orElseThrow().relation("children").orElseThrow().allowedKinds()
                    .contains("Ref"), "a Ref may stand in " + parent + " (spliced, P24 A)");
        }
    }

    // ---- loading ----

    @Test
    void loadsARefInsideAnOptionalGroupFromRows() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "contactWithParent");
        var name = rows.add(2, r, "Field", "name");
        rows.add(3, name, "FieldPath", "name");
        var group = rows.add(4, r, "OptionalGroup", "parent");
        var open = rows.add(5, group, "Literal", "lit1");
        rows.add(6, open, "LiteralValue", " (");
        var ref = rows.add(7, group, "Ref", "partOf");
        rows.add(8, ref, "RefPath", "partOf");
        rows.add(9, ref, "RefRenderer", "contactName");
        var close = rows.add(10, group, "Literal", "lit2");
        rows.add(11, close, "LiteralValue", ")");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        OptionalGroup g = (OptionalGroup) loaded.root().getChildren().get(1);
        Ref loadedRef = (Ref) g.getChildren().get(1);
        assertEquals(List.of("partOf", "partOf", "contactName"),
                List.of(loadedRef.getCode(), loadedRef.getPath(), loadedRef.getRenderer()));
        assertTrue(g.hasValuePiece(), "a Ref is a value piece by what it returns (P35 A)");
        assertEquals(List.of(), RendererChecks.check(loaded.root()));

        RenderService service = service(contactName);
        assertEquals("Chess Club Graz (Austrian Chess Federation)",
                service.render(loaded.root(), club, RenderContext.PLAIN, GB).plain());
        assertEquals("Austrian Chess Federation", service.render(loaded.root(), federation, RenderContext.PLAIN, GB).plain(),
                "no parent: the group disappears");
    }

    // ---- splicing (RN2.4, RN2.9) ----

    @Test
    void inlineTargetPiecesJoinTheOuterRun() {
        EntityRenderer r = named("contactWithParent", "CONTACT", field("name", 1),
                literal(" (", 2), ref("partOf", "partOf", "contactName"), literal(")", 3));
        RenderResult result = service(contactName).render(r, club, RenderContext.CELL, GB);
        assertEquals(List.of("Chess Club Graz (Austrian Chess Federation)"), result.filled().getChildren(),
                "one text run: the Ref leaves no node of its own");
        assertEquals(Map.of("plain", "Chess Club Graz (Austrian Chess Federation)"), result.toTransportJson(),
                "only text: no tree travels (R16 B)");
    }

    @Test
    void blocksStayBlocksTheRootLayoutIsIgnoredAndTheOriginIsKept() {
        EntityRenderer tagged = named("orgTagged", "CONTACT", field("name", 1),
                badge("member", "member", DisplayTone.PRIMARY));
        tagged.setLayout(vbox("orgTagged_layout"));
        EntityRenderer r = named("eventLine", "EVENT", field("name", 1), literal(" by ", 2),
                ref("organiser", "organiser", "orgTagged"), literal(" in ", 3), field("year", 4));
        Event e = new Event(7, "Chess open", 2024, federation);
        RenderResult result = service(tagged).render(r, e, RenderContext.PAGE, GB);

        Map<String, Object> json = result.filled().toJson();
        assertEquals(List.of("Chess open by Austrian Chess Federation",
                Map.of("kind", "Badge", "code", "member", "tone", "PRIMARY", "children", List.of("member")),
                " in 2024"), json.get("children"), "the target's text joins the run, its badge is a block");
        assertEquals("HBoxLayout", ((Map<?, ?>) json.get("layout")).get("kind"),
                "the target root's VBoxLayout has no effect (P36 A)");
        Filled badge = (Filled) result.filled().getChildren().get(1);
        assertEquals(new Filled.Origin("CONTACT", 1L), badge.getOrigin(), "RN8: the record's type and id");
        assertFalse(badge.toJson().containsKey("origin"), "not in the JSON until links are built (P54 A)");
        assertEquals("Chess open by Austrian Chess Federation · member ·  in 2024", result.plain());
    }

    @Test
    void aNullReferenceGivesNothing() {
        EntityRenderer r = named("eventLine", "EVENT", field("name", 1),
                group("org", literal(" (", 2), ref("organiser", "organiser", "contactName"), literal(")", 3)),
                literal(" · ", 4), ref("organiser2", "organiser.partOf", "contactName"), field("year", 5));
        RenderService service = service(contactName);
        assertEquals("Summer party · 2025",
                service.render(r, new Event(1, "Summer party", 2025, null), RenderContext.PLAIN, GB).plain(),
                "no organiser: the group disappears; a NULL on a dotted path gives nothing too");
        assertEquals("Chess open (Chess Club Graz) · Austrian Chess Federation2024",
                service.render(r, new Event(3, "Chess open", 2024, club), RenderContext.PLAIN, GB).plain());
    }

    @Test
    void rulesRunOnTheOuterRecordBeforeSplicingAndInsideOnTheTarget() {
        Field withRule = field("name", 1);
        withRule.setVisibilityRule(rule(9, "partOf", null)); // a rule of the target: the target's partOf
        EntityRenderer orgIfMember = named("orgIfMember", "CONTACT", withRule);
        Ref r1 = ref("organiser", "organiser", "orgIfMember");
        r1.setVisibilityRule(rule(8, "note", null)); // a rule of the Ref: the event's note
        EntityRenderer r = named("eventLine", "EVENT", field("name", 1), literal(" / ", 2), r1);
        RenderService service = service(orgIfMember);
        Event e = new Event(1, "Jazz", 2026, club);
        assertEquals("Jazz / ", service.render(r, e, RenderContext.PLAIN, GB).plain(), "the event has no note");
        e.note = "x";
        assertEquals("Jazz / Chess Club Graz", service.render(r, e, RenderContext.PLAIN, GB).plain());
        e.organiser = federation;
        assertEquals("Jazz / ", service.render(r, e, RenderContext.PLAIN, GB).plain(),
                "the target's rule reads the federation, which has no parent");
    }

    @Test
    void refsChainAndPlainTextFlattensSplicedBlocks() {
        EntityRenderer orgBadge = named("orgBadge", "CONTACT", badge("b", "{name}", DisplayTone.NEUTRAL));
        EntityRenderer seriesLike = named("withParent", "CONTACT", field("name", 1), literal(" < ", 2),
                ref("partOf", "partOf", "orgBadge"));
        EntityRenderer r = named("eventLine", "EVENT", field("name", 1), literal(": ", 2),
                ref("organiser", "organiser", "withParent"));
        RenderResult result = service(orgBadge, seriesLike).render(r, new Event(1, "Jazz", 2026, club),
                RenderContext.CELL, GB);
        assertEquals("Jazz: Chess Club Graz <  · Austrian Chess Federation", result.plain());
        Filled b = (Filled) result.filled().getChildren().get(1);
        assertEquals(new Filled.Origin("CONTACT", 1L), b.getOrigin(), "the innermost Ref's record");
    }

    // ---- cycle guard at render time (RN12) ----

    @Test
    void aRendererCycleGivesAnErrorPieceNotAStackOverflow() {
        EntityRenderer a = named("a", "CONTACT", field("name", 1), literal(" > ", 2), ref("toB", "partOf", "b"));
        EntityRenderer b = named("b", "CONTACT", field("name", 1), literal(" > ", 2), ref("toA", "partOf", "a"));
        Org x = new Org(10, "X", null);
        Org y = new Org(11, "Y", x);
        x.partOf = y; // a data cycle: X → Y → X
        RenderResult result = service(a, b).render(a, x, RenderContext.PAGE, GB);
        assertEquals(List.of("X > Y > ", Map.of("kind", "Error", "code", "toA", "message", "Ref cycle",
                "children", List.of("\u26a0 toA"))), result.filled().toJson().get("children"));
        assertEquals("X > Y >  · ?", result.plain(), "an error piece gives ? (RN7.2)");
    }

    @Test
    void theSameRecordTwiceByTwoPathsIsFine() {
        EntityRenderer r = named("twice", "EVENT", ref("o1", "organiser", "contactName"), literal(" / ", 1),
                ref("o2", "organiser", "contactName"));
        assertEquals("Chess Club Graz / Chess Club Graz",
                service(contactName).render(r, new Event(1, "x", 1, club), RenderContext.PLAIN, GB).plain(),
                "visited counts along one Ref path only");
    }

    @Test
    void aLongDataChainStopsAtTheDepthLimit() {
        EntityRenderer chain = named("chain", "CONTACT", field("name", 1),
                group("up", literal(" < ", 2), ref("partOf", "partOf", "chain")));
        Org top = null;
        for (int i = 9; i >= 1; i--) top = new Org(i, "o" + i, top); // o1 < o2 < … < o9
        RenderService service = service(chain);
        String plain = service.render(chain, top, RenderContext.PLAIN, GB).plain();
        assertEquals("o1 < o2 < o3 < o4 < o5 < o6 < o7 <  · ?", plain,
                "the root and six nested Refs, then an error piece (depth limit " + RenderService.MAX_REF_DEPTH + ")");
        Org short3 = new Org(1, "a", new Org(2, "b", new Org(3, "c", null)));
        assertEquals("a < b < c", service.render(chain, short3, RenderContext.PLAIN, GB).plain(),
                "a legitimate data chain ends where partOf is NULL");
    }

    @Test
    void anUnknownRendererOrNoLookupGivesAnErrorPiece() {
        EntityRenderer r = named("x", "EVENT", field("name", 1), ref("organiser", "organiser", "nope"));
        Event e = new Event(1, "Jazz", 2026, club);
        assertEquals("Jazz · ?", service(contactName).render(r, e, RenderContext.PLAIN, GB).plain());
        assertEquals("Jazz · ?", new RenderService().render(r, e, RenderContext.PLAIN, GB).plain(),
                "a service without a lookup cannot follow a Ref");
    }

    // ---- checker (RN2.4, RN2.9, RN12) ----

    private static Class<?> classOf(String type) {
        return switch (type) {
            case "CONTACT" -> Org.class;
            case "EVENT" -> Event.class;
            default -> null;
        };
    }

    @Test
    void theCheckerKnowsRefTargetsTypesLayoutsBlocksAndCycles() {
        EntityRenderer tagged = named("orgTagged", "CONTACT", field("name", 1), badge("m", "member", null));
        tagged.setLayout(vbox("orgTagged_layout"));
        Ref unknown = ref("u", "organiser", "nope");
        Ref badPath = ref("p", "sponsor", "contactName");
        Ref wrongType = ref("w", "organiser", "eventName");
        Ref layout = ref("l", "organiser", "orgTagged");
        Ref inGroup = ref("g", "organiser", "orgTagged");
        Ref hinted = ref("h", "organiser", "contactName");
        hinted.setHints(hints("h_hints", 1, null));
        EntityRenderer eventName = named("eventName", "EVENT", field("name", 1));
        EntityRenderer event = named("eventLine", "EVENT", unknown, badPath, wrongType, layout,
                group("grp", literal("(", 2), inGroup, literal(")", 3)), hinted);
        EntityRenderer a = named("a", "CONTACT", ref("toB", "partOf", "b"));
        EntityRenderer b = named("b", "CONTACT", ref("toA", "partOf", "a"));
        EntityRenderer self = named("chain", "CONTACT", ref("up", "partOf", "chain"));
        List<EntityRenderer> all = List.of(contactName, tagged, eventName, event, a, b, self);

        List<ConfigIssue> refIssues = RendererChecks.checkRefs(all, RefsTest::classOf);
        assertEquals(List.of("REF_UNKNOWN_RENDERER", "REF_UNKNOWN_PATH", "REF_WRONG_TYPE", "REF_ROOT_LAYOUT",
                "REF_ROOT_LAYOUT", "REF_BLOCK_IN_GROUP", "REF_CYCLE", "REF_CYCLE"), codes(refIssues));
        assertTrue(refIssues.get(6).message().contains("a \u2192 b \u2192 a"), refIssues.get(6).message());
        assertTrue(refIssues.get(7).message().contains("chain \u2192 chain"), "a self-reference is a cycle too");
        assertEquals(List.of("IGNORED_HINT"), codes(RendererChecks.check(event)),
                "hints on a Ref wait for cells and rows (P88 A); never HINT_ON_INLINE");

        EntityRenderer clean = named("contactWithParent", "CONTACT", field("name", 1),
                group("parent", literal(" (", 2), ref("partOf", "partOf", "contactName"), literal(")", 3)));
        assertEquals(List.of(), RendererChecks.checkRefs(List.of(contactName, clean), RefsTest::classOf));
        assertEquals(List.of(), RendererChecks.checkRefs(List.of(contactName, clean), null),
                "without entity classes the type checks are left out");
    }

    // ---- collect phase (RN6.4) ----

    /** A loader that loads {@link Org}s with loaded = false, one "query" per type and round, and logs its batches. */
    static final class CountingLoader implements RenderCollector.RecordLoader {
        final List<List<Long>> batches = new ArrayList<>();

        @Override
        public boolean isLoaded(Object record) {
            return !(record instanceof Org o) || o.loaded;
        }

        @Override
        public int load(Collection<?> records) {
            List<Long> ids = new ArrayList<>();
            for (Object r : records) {
                Org o = (Org) r;
                o.loaded = true;
                ids.add(o.id);
            }
            ids.sort(null);
            batches.add(ids);
            return 1;
        }
    }

    @Test
    void theCollectPhaseLoadsWhatRefsAndPathsNeedInBatchesBeforeFilling() {
        Org fed = new Org(1, "Federation", null);
        Org graz = new Org(3, "Graz", fed);
        Org wien = new Org(4, "Wien", fed);
        for (Org o : List.of(fed, graz, wien)) o.loaded = false;
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < 50; i++) events.add(new Event(i, "e" + i, 2000 + i, i % 2 == 0 ? graz : wien));
        events.add(new Event(99, "none", 1999, null));
        EntityRenderer withParent = named("withParent", "CONTACT", field("name", 1),
                group("p", literal(" < ", 2), ref("partOf", "partOf", "contactName")));
        EntityRenderer r = named("eventLine", "EVENT", field("name", 1), literal(" ", 2),
                ref("organiser", "organiser", "withParent"));

        CountingLoader loader = new CountingLoader();
        List<RenderResult> results = service(contactName, withParent)
                .renderAll(r, events, RenderContext.CELL, GB, loader);
        assertEquals(List.of(List.of(3L, 4L), List.of(1L)), loader.batches,
                "round 1: the organisers of all 51 rows at once; round 2: their parent");
        assertEquals("e0 Graz < Federation", results.get(0).plain());
        assertEquals("e1 Wien < Federation", results.get(1).plain());
        assertEquals("none ", results.get(50).plain());

        CountingLoader again = new CountingLoader();
        RenderCollector.Stats stats = new RenderCollector(lookup(contactName, withParent), again).collect(r, events);
        assertEquals(new RenderCollector.Stats(0, 0, 0, 0), stats, "everything is in memory now: no round");
    }

    @Test
    void theCollectPhaseFollowsDottedPathsAndUnloadedRecordsThemselves() {
        Org fed = new Org(1, "Federation", null);
        Org graz = new Org(3, "Graz", fed);
        graz.loaded = false;
        fed.loaded = false;
        Org lazyRecord = new Org(5, "Lazy", graz);
        lazyRecord.loaded = false;
        EntityRenderer r = named("orgLine", "CONTACT", field("name", 1), literal(" / ", 2), field("partOf.partOf.name", 3));
        CountingLoader loader = new CountingLoader();
        RenderCollector.Stats stats = new RenderCollector(null, loader).collect(r, List.of(lazyRecord));
        assertEquals(List.of(List.of(5L), List.of(3L), List.of(1L)), loader.batches,
                "the record, then each reference on the way of partOf.partOf.name");
        assertEquals(new RenderCollector.Stats(3, 3, 3, 0), stats);
        assertEquals("Lazy / Federation", new RenderService().render(r, lazyRecord, RenderContext.PLAIN, GB).plain());
    }
}

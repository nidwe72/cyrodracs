package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;
import sciens.cyrodracs.appconfig.service.BuiltInListsAccess;
import sciens.cyrodracs.expression.RendererInjectables;
import sciens.cyrodracs.graphql.EnumConstants;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.RendererKindsTest.codes;
import static sciens.cyrodracs.renderer.RendererKindsTest.field;
import static sciens.cyrodracs.renderer.RendererKindsTest.group;
import static sciens.cyrodracs.renderer.RendererKindsTest.literal;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * Java pieces and expression rules on renderer pieces (renderables.md RN2.5,
 * RN2.9, RN3.1, RN6; phase 1b-5): the kind outside production, splicing what
 * an injectable returns (inline joins the run, blocks stay blocks), blocks in
 * an optional group, the error piece for an exception, an overrun, the page
 * budget, the exhausted pool and refused returns, the health flag, the output
 * cap, isolated copies per row, a hidden injectable that does not run, Refs
 * and Each returned and collected, expression rules true / false / failing,
 * and the checker. The expressions are compiled by Janino like every
 * expression (framework imports only; records named by their full name).
 */
public class InjectablesTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");
    private static final String P = "sciens.cyrodracs.renderer.InjectablesTest.Person";

    /** Counts runs of the counting expression (read by compiled code). */
    public static final AtomicInteger RUNS = new AtomicInteger();
    /** Lets a run that ignores interrupts end (the cap test). */
    public static volatile boolean release;

    // ---- records ----

    public static class Person {
        public Long id;
        public String name;
        public String kind;
        public Boolean active;
        public Person partOf;
        public List<String> nicknames = new ArrayList<>();
        public java.util.Date since = new java.util.Date(0);

        public Person() {}

        Person(long id, String name, String kind, Boolean active) {
            this.id = id;
            this.name = name;
            this.kind = kind;
            this.active = active;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getKind() { return kind; }
        public Boolean getActive() { return active; }
        public Person getPartOf() { return partOf; }
        public List<String> getNicknames() { return nicknames; }
    }

    public static class Note {
        public Long id;
        public Person person;
        public String text;

        public Note() {}

        Note(long id, Person person, String text) {
            this.id = id;
            this.person = person;
            this.text = text;
        }

        public Long getId() { return id; }
        public Person getPerson() { return person; }
        public String getText() { return text; }
    }

    private final Person anna = new Person(1, "Anna", "ORG", true);
    private final Person ben = new Person(2, "Ben", "PERSON", false);

    private final Map<String, Expression> expressions = new LinkedHashMap<>();
    private RendererPool pool = new RendererPool(RendererPool.Settings.DEFAULTS);

    @AfterEach
    void stop() {
        release = true;
        pool.shutdown();
    }

    // ---- builders ----

    private Expression expr(String code, InjectableBaseClass base, String body) {
        Expression e = new Expression();
        e.setCode(code);
        e.setType(ExpressionType.INJECTABLE_SNIPPET);
        e.setBaseClass(base);
        e.setExpression(body);
        expressions.put(code, e);
        return e;
    }

    private Expression java(String code, String body) {
        return expr(code, InjectableBaseClass.RENDERER, P + " p = (" + P + ") getInjectionContext().getRecord();\n" + body);
    }

    static Injectable injectable(String code, String expressionRef) {
        Injectable i = new Injectable();
        i.setCode(code);
        i.setExpressionRef(expressionRef);
        return i;
    }

    private RenderService service() {
        return new RenderService().withInjectables(new InjectableSupport(pool, new RendererInjectables(), expressions::get));
    }

    private RenderResult render(EntityRenderer r, Object record) {
        return service().render(r, record, RenderContext.PAGE, GB);
    }

    private List<RenderResult> renderAll(EntityRenderer r, List<?> records) {
        return service().renderAll(r, records, RenderContext.PAGE, GB, RenderCollector.RecordLoader.IN_MEMORY);
    }

    private static EntityRenderer renderer(String code, IPiece... pieces) {
        EntityRenderer r = new EntityRenderer();
        r.setCode(code);
        r.setEntityType("PERSON");
        r.setChildren(new ArrayList<>(List.of(pieces)));
        return r;
    }

    private static List<?> json(RenderResult result) {
        return (List<?>) result.filled().toJson().get("children");
    }

    private static Map<?, ?> error(RenderResult result, int index) {
        Map<?, ?> node = (Map<?, ?>) json(result).get(index);
        assertEquals("Error", node.get("kind"), String.valueOf(node));
        return node;
    }

    // ---- the kind ----

    @Test
    void theKindIsOutsideProductionAndRendererIsNotOffered() {
        assertTrue(MetamodelConfiguration.STEP_1B_KINDS.contains(Injectable.class));
        assertFalse(MetamodelConfiguration.FRAMEWORK_KINDS.contains(Injectable.class));
        assertTrue(MetamodelConfiguration.frameworkRegistry().kind("Injectable").isEmpty(), "not registered in production");
        assertTrue(MetamodelConfiguration.withStep1bKinds().kind("Injectable").isPresent());
        assertTrue(OptionalGroup.isValuePiece(injectable("x", "y")), "it counts by what it returns (P35 A)");
        assertFalse(EnumConstants.offered(InjectableBaseClass.class).contains(InjectableBaseClass.RENDERER),
                "RENDERER is not offered while the kind is outside production");
        assertEquals(4, EnumConstants.offered(InjectableBaseClass.class).size());
        assertFalse(BuiltInListsAccess.enumValues("InjectableBaseClass").contains("RENDERER"));
    }

    // ---- splicing (RN2.9, P24 A) ----

    @Test
    void returnedInlinePiecesJoinTheRunAndBlocksArePlaced() {
        java("price", """
                if ("ORG".equals(p.getKind())) add(badge("org", "organisation", DisplayTone.PRIMARY));
                add(text(" · " + format().money(new java.math.BigDecimal("12.5"))));
                if (!Boolean.TRUE.equals(p.getActive())) add(text("inactive", " (inactive)"));
                """);
        EntityRenderer r = renderer("card", field("name", 1), injectable("price", "price"), literal("!", 2));

        RenderResult a = render(r, anna);
        assertEquals("Anna · organisation · €12.50!", a.plain(), "no doubled separator after the badge");
        assertEquals(List.of("Anna", Map.of("kind", "Badge", "code", "org", "tone", "PRIMARY",
                "children", List.of("organisation")), " · €12.50!"), json(a));
        RenderResult b = render(r, ben);
        assertEquals("Ben · €12.50 (inactive)!", b.plain(), "inline pieces join the neighbouring run");
        assertTrue(b.filled().isOnlyText());
    }

    @Test
    void helpersBuildBoxesRefsAndNothingLeavesNoTrace() {
        java("nothing", "if (p.getName() == null) add(text(\"x\"));");
        java("boxed", "add(box(chip(p.getName()), stretch(), dot(\"on\", DisplayTone.SUCCESS)));");
        RenderResult r = render(renderer("r", literal("[", 1), injectable("n", "nothing"), literal("]", 2),
                injectable("b", "boxed")), anna);
        assertEquals("[] · Anna · on", r.plain(), "a Java piece that returns nothing leaves no trace");
        Map<?, ?> box = (Map<?, ?>) json(r).get(1);
        assertEquals("Box", box.get("kind"));
        assertEquals(3, ((List<?>) box.get("children")).size());
    }

    @Test
    void inAnOptionalGroupItCountsAsAValueAndABlockGivesAnErrorPiece() {
        java("word", "if (p.getActive()) add(text(\"active\"));");
        java("block", "add(text(\"a\")); add(badge(\"b\", DisplayTone.WARNING));");
        EntityRenderer words = renderer("w", field("name", 1),
                group("g", literal(" (", 2), injectable("word", "word"), literal(")", 3)));
        assertEquals("Anna (active)", render(words, anna).plain(), "what it returns keeps the group alive");
        assertEquals("Ben", render(words, ben).plain(), "nothing returned: the group disappears");

        EntityRenderer blocks = renderer("b", group("g", literal("(", 2), injectable("block", "block"), literal(")", 3)));
        RenderResult r = render(blocks, anna);
        assertEquals("(a · ? · )", r.plain());
        assertEquals("block in an optional group", error(r, 1).get("message"));
    }

    // ---- failures give error pieces, never a failed render (RN6.4) ----

    @Test
    void anExceptionGivesAnErrorPieceAndMarksTheExpression() {
        java("boom", "if (p.getId() == 1L) throw new IllegalStateException(\"no price\"); add(text(\"ok\"));");
        EntityRenderer r = renderer("r", field("name", 1), literal(" ", 2), injectable("price", "boom"));
        List<RenderResult> results = renderAll(r, List.of(anna, ben));
        assertEquals("Anna  · ?", results.get(0).plain());
        assertEquals(Map.of("kind", "Error", "code", "price", "message", "failed", "children", List.of("⚠ price")),
                error(results.get(0), 1));
        assertEquals("Ben ok", results.get(1).plain(), "one failing row costs one row");
        assertEquals(Map.of("boom", 1), pool.health().failingExpressions(), "the expression is marked");
        assertTrue(pool.health().healthy());
    }

    @Test
    void anOverrunGivesAnErrorPieceAndItsThreadIsReplaced() throws Exception {
        pool = new RendererPool(new RendererPool.Settings(50, 2000, 4, 1, 10, 200, 10_000));
        java("slow", "if (p.getId() == 1L) { try { Thread.sleep(400); } catch (InterruptedException e) {"
                + " while (!sciens.cyrodracs.renderer.InjectablesTest.release) Thread.yield(); } } add(text(\"done\"));");
        release = false;
        EntityRenderer r = renderer("r", injectable("slow", "slow"));
        List<RenderResult> results = renderAll(r, List.of(anna, ben));
        assertEquals("took longer than 50 ms", error(results.get(0), 0).get("message"));
        assertEquals("done", results.get(1).plain(), "a replacement thread runs the next row (pool size 1)");
        RendererPool.Health health = pool.health();
        assertEquals(1, health.abandoned());
        assertTrue(health.healthy(), "below the cap");
        assertEquals(Map.of("slow", 1), health.failingExpressions());
        release = true;
        for (int i = 0; i < 100 && pool.health().abandoned() > 0; i++) Thread.sleep(10);
        assertEquals(0, pool.health().abandoned(), "the slot frees when the abandoned run ends");
    }

    @Test
    void atTheCapEveryRunFailsAtOnceUntilASlotFrees() throws Exception {
        pool = new RendererPool(new RendererPool.Settings(30, 2000, 1, 2, 10, 200, 10_000));
        RUNS.set(0);
        java("hang", "sciens.cyrodracs.renderer.InjectablesTest.RUNS.incrementAndGet();"
                + " while (!sciens.cyrodracs.renderer.InjectablesTest.release) { Thread.yield(); } add(text(\"x\"));");
        java("quick", "add(text(\"quick\"));");
        release = false;
        EntityRenderer r = renderer("r", injectable("h", "hang"), injectable("q", "quick"));
        List<RenderResult> results = renderAll(r, List.of(anna, ben));
        assertEquals("took longer than 30 ms", error(results.get(0), 0).get("message"));
        assertEquals("renderer pool exhausted", error(results.get(0), 1).get("message"));
        assertEquals("renderer pool exhausted", error(results.get(1), 0).get("message"));
        assertEquals(1, RUNS.get(), "at the cap nothing more runs");
        assertFalse(pool.health().healthy(), "the health flag (P53 A)");
        assertTrue(pool.health().lastProblem().contains("exhausted"));

        release = true;
        for (int i = 0; i < 100 && !pool.health().healthy(); i++) Thread.sleep(10);
        assertTrue(pool.health().healthy());
        assertEquals("quick", render(renderer("r2", injectable("q", "quick")), anna).plain());
    }

    @Test
    void thePageBudgetEndsTheRestOfThePage() {
        pool = new RendererPool(new RendererPool.Settings(200, 120, 4, 2, 10, 200, 10_000));
        java("nap", "try { Thread.sleep(50); } catch (InterruptedException e) { return; } add(text(p.getName()));");
        List<Person> people = new ArrayList<>();
        for (int i = 0; i < 6; i++) people.add(new Person(10 + i, "P" + i, "PERSON", true));
        List<RenderResult> results = renderAll(renderer("r", injectable("nap", "nap")), people);
        assertEquals("P0", results.get(0).plain());
        assertEquals("page budget used up", error(results.get(5), 0).get("message"));
        assertTrue(pool.health().failingExpressions().isEmpty(), "the budget is not the expression's fault");
    }

    @Test
    void theOutputCapAndRefusedReturnsGiveErrorPieces() {
        pool = new RendererPool(new RendererPool.Settings(250, 2000, 4, 2, 10, 3, 20));
        java("many", "for (int i = 0; i < 4; i++) add(text(\"x\"));");
        java("long", "add(text(\"0123456789012345678901234\"));");
        java("root", "add(new sciens.cyrodracs.appconfig.EntityRenderer());");
        java("self", "add(new sciens.cyrodracs.renderer.Injectable());");
        RenderResult r = render(renderer("r", injectable("a", "many"), injectable("b", "long"),
                injectable("c", "root"), injectable("d", "self")), anna);
        List<Object> messages = new ArrayList<>();
        for (int i = 0; i < 4; i++) messages.add(error(r, i).get("message"));
        assertEquals(List.of("too many pieces", "too many words", "returns what it may not", "returns what it may not"),
                messages);
    }

    @Test
    void unknownWrongAndBrokenExpressionsAndNoPoolGiveErrorPieces() {
        expr("rule", InjectableBaseClass.BOOLEAN_VALUE, "setResult(true);");
        java("broken", "add(text(undefinedVariable));");
        RenderResult r = render(renderer("r", injectable("a", "missing"), injectable("b", "rule"),
                injectable("c", "broken")), anna);
        assertEquals(List.of("unknown expression", "wrong expression kind", "does not compile"),
                List.of(error(r, 0).get("message"), error(r, 1).get("message"), error(r, 2).get("message")));
        RenderResult none = new RenderService().render(renderer("r", injectable("a", "missing")), anna,
                RenderContext.PAGE, GB);
        assertEquals("no renderer pool", error(none, 0).get("message"));
    }

    // ---- isolated copies (RN6.2, P51 A) ----

    @Test
    void anInjectableThatChangesTheRecordChangesOnlyItsRowsCopy() {
        anna.partOf = ben;
        ben.partOf = anna; // a cycle
        anna.nicknames.add("Annie");
        java("vandal", """
                add(text(p.getName() + "/" + p.getPartOf().getName() + "/" + p.getPartOf().getPartOf().getName()));
                p.setName("changed");
                p.getPartOf().setName("changed too");
                p.getNicknames().add("evil");
                """);
        java("after", "add(text(\" then \" + p.getName()));");
        EntityRenderer r = renderer("r", injectable("v", "vandal"), injectable("a", "after"), literal(" ", 1),
                field("name", 2));
        List<RenderResult> results = renderAll(r, List.of(anna, ben));
        assertEquals("Anna/Ben/Anna then changed Anna", results.get(0).plain(),
                "the cycle ends in the copy; a later piece of the same row sees its row's copy; Fields read the entity");
        assertEquals("Ben/Anna/Ben then changed Ben", results.get(1).plain(), "the next row has its own copy");
        assertEquals("Anna", anna.name);
        assertEquals("Ben", ben.name);
        assertEquals(List.of("Annie"), anna.nicknames, "collections are copied");
    }

    @Test
    void copiesShareImmutablesAndCopyMutables() {
        anna.partOf = ben;
        IsolatedCopies copies = new IsolatedCopies();
        Person copy = (Person) copies.copy(anna, anna);
        assertNotSame(anna, copy);
        assertSame(anna.name, copy.name);
        assertNotSame(anna.since, copy.since);
        assertEquals(anna.since, copy.since);
        assertNotSame(ben, copy.partOf);
        assertSame(copy.partOf, copies.copy(anna, ben), "one copy per record within a row");
        assertNotSame(copy.partOf, copies.copy(ben, ben), "rows share nothing");
    }

    // ---- visibility (RN2.9, RN3.1) ----

    @Test
    void aHiddenInjectableDoesNotRun() {
        RUNS.set(0);
        java("count", "sciens.cyrodracs.renderer.InjectablesTest.RUNS.incrementAndGet(); add(text(\"ran\"));");
        Injectable counted = injectable("c", "count");
        counted.setVisibilityRule(rule(9, "active", null));
        EntityRenderer r = renderer("r", field("name", 1), counted);
        List<RenderResult> results = renderAll(r, List.of(anna, ben));
        assertEquals("Annaran", results.get(0).plain());
        assertEquals("Ben", results.get(1).plain());
        assertEquals(1, RUNS.get(), "Ben is not active: the hidden Java piece did not run");
    }

    @Test
    void expressionRulesShowHideOrGiveAnErrorPiece() {
        expr("isOrg", InjectableBaseClass.BOOLEAN_VALUE,
                "setResult(\"ORG\".equals(((" + P + ") getInjectionContext().getEditorEntity()).getKind()));");
        expr("fails", InjectableBaseClass.BOOLEAN_VALUE, "throw new RuntimeException(\"bad rule\");");
        expr("silent", InjectableBaseClass.BOOLEAN_VALUE, "int x = 1;");
        Text org = RendererKindsTest.text(" (organisation)", 3);
        org.setVisibilityRule(rule(10, null, "isOrg"));
        Text broken = RendererKindsTest.text(" never", 4);
        broken.setVisibilityRule(rule(11, null, "fails"));
        Text quiet = RendererKindsTest.text(" quiet", 5);
        quiet.setVisibilityRule(rule(12, null, "silent"));
        EntityRenderer r = renderer("r", field("name", 1), org, broken, quiet);
        List<RenderResult> results = renderAll(r, List.of(anna, ben));
        assertEquals("Anna (organisation) · ? · ?", results.get(0).plain());
        assertEquals("Ben · ? · ?", results.get(1).plain());
        assertEquals("failed", error(results.get(1), 1).get("message"));
        assertEquals("rule gave no answer", error(results.get(1), 2).get("message"));
        RenderResult none = new RenderService().render(renderer("r", org), anna, RenderContext.PAGE, GB);
        assertEquals("no renderer pool", error(none, 0).get("message"));
    }

    @Test
    void aRuleOnAnInjectableIsAnExpressionToo() {
        RUNS.set(0);
        expr("isOrg", InjectableBaseClass.BOOLEAN_VALUE,
                "setResult(\"ORG\".equals(((" + P + ") getInjectionContext().getRecord()).getKind()));");
        java("count", "sciens.cyrodracs.renderer.InjectablesTest.RUNS.incrementAndGet(); add(badge(\"org\", DisplayTone.PRIMARY));");
        Injectable i = injectable("c", "count");
        i.setVisibilityRule(rule(9, null, "isOrg"));
        List<RenderResult> results = renderAll(renderer("r", field("name", 1), i), List.of(anna, ben));
        assertEquals(List.of("Anna · org", "Ben"), results.stream().map(RenderResult::plain).toList());
        assertEquals(1, RUNS.get());
    }

    // ---- returned Ref and Each are collected (RN6.4) ----

    @Test
    void returnedRefsAndEachAreCollectedInAFurtherRound() {
        anna.partOf = ben;
        Note n1 = new Note(1, anna, "first");
        Note n2 = new Note(2, anna, "second");
        java("links", "if (p.getPartOf() != null) add(ref(\"partOf\", \"short\")); add(each(\"Note.person\", \"note\"));");
        Map<String, EntityRenderer> renderers = new LinkedHashMap<>();
        renderers.put("short", renderer("short", RendererKindsTest.text("of {name}", 7)));
        EntityRenderer note = renderer("note", EachTest.chipAt("chip", "text"));
        note.setEntityType("NOTE");
        renderers.put("note", note);
        EntityRenderer r = renderer("r", field("name", 1), literal(" ", 2), injectable("l", "links"));
        renderers.put("r", r);
        RenderService service = new RenderService().withRenderers(renderers::get)
                .withInjectables(new InjectableSupport(pool, new RendererInjectables(), expressions::get));
        List<RenderResult> results = service.renderAll(r, List.of(anna, ben), RenderContext.PAGE, GB,
                RenderCollector.RecordLoader.inMemory(List.of(n1, n2)));
        assertEquals("Anna of Ben · first, second", results.get(0).plain());
        assertEquals("Ben ", results.get(1).plain(), "no notes, no empty slot: the Each leaves no trace");
    }

    // ---- the checker (RN6.5) ----

    @Test
    void theCheckerKnowsTheExpressionsOfPiecesButNotWhatJavaReturns() {
        expr("isOrg", InjectableBaseClass.BOOLEAN_VALUE, "setResult(true);");
        java("price", "add(text(\"x\"));");
        Injectable ok = injectable("ok", "price");
        Injectable missing = injectable("missing", "nope");
        Injectable wrong = injectable("wrong", "isOrg");
        Injectable none = injectable("none", null);
        Text t1 = RendererKindsTest.text("a", 1);
        t1.setVisibilityRule(rule(21, null, "isOrg"));
        Text t2 = RendererKindsTest.text("b", 2);
        t2.setVisibilityRule(rule(22, null, "nope"));
        Text t3 = RendererKindsTest.text("c", 3);
        t3.setVisibilityRule(rule(23, null, "price"));
        OptionalGroup g = group("g", literal("(", 4), ok, literal(")", 5));
        ok.setHints(BoxesTest.hints("ok_hints", 1, null));
        EntityRenderer r = renderer("r", g, missing, wrong, none, t1, t2, t3);

        assertEquals(List.of("INJECTABLE_UNKNOWN_EXPRESSION", "INJECTABLE_WRONG_KIND", "INJECTABLE_NO_EXPRESSION",
                "RULE_UNKNOWN_EXPRESSION", "RULE_WRONG_KIND"), codes(RendererChecks.checkExpressions(List.of(r), expressions)));
        List<ConfigIssue> tree = RendererChecks.check(r);
        assertEquals(List.of("IGNORED_HINT"), codes(tree), "no VISIBILITY_EXPRESSION_LATER any more; hints on a"
                + " spliced piece are ignored");
        assertTrue(tree.get(0).message().contains("an Injectable is spliced"), tree.get(0).message());
    }
}

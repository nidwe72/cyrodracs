package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.expression.RendererInjectable;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.TypeRowView;
import sciens.cyrodracs.renderer.format.Format;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static sciens.cyrodracs.renderer.BoxesTest.box;
import static sciens.cyrodracs.renderer.BoxesTest.hints;
import static sciens.cyrodracs.renderer.BoxesTest.vbox;
import static sciens.cyrodracs.renderer.EachTest.each;
import static sciens.cyrodracs.renderer.EachTest.empty;
import static sciens.cyrodracs.renderer.GroupsAndGridsTest.grid;
import static sciens.cyrodracs.renderer.GroupsAndGridsTest.separator;
import static sciens.cyrodracs.renderer.GroupsAndGridsTest.slot;
import static sciens.cyrodracs.renderer.RefsTest.named;
import static sciens.cyrodracs.renderer.RefsTest.ref;
import static sciens.cyrodracs.renderer.RendererKindsTest.*;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * Step 2b of renderables.md (phase R2B, RN14): Icon (the icon list, alt text,
 * decorative icons, an unknown name), Image (sizes, shapes, whenEmpty, the URL
 * check, the default alt text of P99 built as A provisionally), the text roles
 * as run nodes with spans (P82 A, P84 A), the read-only FormLayout with its
 * row nodes ("–" for a child that draws nothing, one row per reference, empty
 * rows left out of a cell and of plain text, P78 A, P87 A, P88 A, P89 A), the
 * full contactCard of RN14.9 in memory, the checker's issues of RN14.10 that
 * belong to R2B, and production unchanged.
 */
class IconsImagesFormsTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private final MetamodelRegistry registry = MetamodelConfiguration.withStep2Kinds();

    /** A contact in memory with the fields the cards read, a picture URL and a flag. */
    public static class Person {
        public Long id;
        public String name;
        public Integer foundedYear;
        public String website;
        public String email;
        public String picture;
        public Boolean member;
        public Person partOf;
        public List<Person> tags = new ArrayList<>();

        Person(long id, String name) {
            this.id = id;
            this.name = name;
        }

        public Long getId() { return id; }
        public String getName() { return name; }
        public Integer getFoundedYear() { return foundedYear; }
        public String getWebsite() { return website; }
        public String getEmail() { return email; }
        public String getPicture() { return picture; }
        public Boolean getMember() { return member; }
        public Person getPartOf() { return partOf; }
        public List<Person> getTags() { return tags; }
    }

    private static Person federation() {
        Person c = new Person(1, "Austrian Chess Federation");
        c.foundedYear = 1920;
        c.website = "https://chess.example.at";
        c.email = "office@chess-federation.example.at";
        c.tags.add(new Person(100, "Partner"));
        return c;
    }

    private static Person club() {
        Person c = new Person(3, "Chess Club Graz");
        c.foundedYear = 1898;
        c.partOf = federation();
        c.tags.add(new Person(101, "Member"));
        return c;
    }

    // ---- builders ----

    static Icon icon(String code, String name) {
        Icon i = new Icon();
        i.setCode(code);
        i.setIcon(name);
        return i;
    }

    static Image image(String code, String source) {
        Image i = new Image();
        i.setCode(code);
        i.setSource(source);
        return i;
    }

    static <P extends IRolePiece> P role(P piece, TextRole role) {
        if (piece instanceof Text t) t.setRole(role);
        else if (piece instanceof Literal l) l.setRole(role);
        else ((FormattedPiece) piece).setRole(role);
        return piece;
    }

    static <P extends AbstractPiece> P labelled(P piece, String label) {
        LayoutHints h = hints(piece.getCode() + "_hints", null, null);
        h.setLabel(label);
        piece.setHints(h);
        return piece;
    }

    static FormLayout form(String code) {
        FormLayout f = new FormLayout();
        f.setCode(code);
        return f;
    }

    static Literal lit(String code, String value) {
        Literal l = new Literal();
        l.setCode(code);
        l.setValue(value);
        return l;
    }

    static Field fieldAs(String code, String path, Format format) {
        Field f = new Field();
        f.setCode(code);
        f.setPath(path);
        f.setFormat(format);
        return f;
    }

    private final EntityRenderer personName = named("personName", "PERSON", field("name", 1));
    private final EntityRenderer tagChip = named("tagChip", "PERSON", EachTest.chipAt("chip", "name"));

    private RenderResult render(EntityRenderer r, Object record, RenderContext ctx) {
        Map<String, EntityRenderer> map = new LinkedHashMap<>();
        for (EntityRenderer e : List.of(personName, tagChip)) map.put(e.getCode(), e);
        Function<String, EntityRenderer> lookup = map::get;
        return new RenderService().withRenderers(lookup).render(r, record, ctx, GB);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> children(Object node) {
        return (List<Object>) ((Map<?, ?>) node).get("children");
    }

    private static List<Object> rootChildren(RenderResult r) {
        return children(r.filled().toJson());
    }

    // ---- production unchanged ----

    @Test
    void theNewKindsAndTheRoleAreNotInProduction() {
        MetamodelRegistry production = MetamodelConfiguration.frameworkRegistry();
        for (String kind : List.of("Icon", "Image", "FormLayout")) {
            assertTrue(production.kind(kind).isEmpty(), kind);
            assertTrue(registry.kind(kind).isPresent(), kind);
        }
        for (String kind : List.of("Text", "Field", "Range", "Literal")) {
            assertTrue(production.kind(kind).orElseThrow().property("role").isEmpty(), kind + ": no role in production");
            assertEquals(TextRole.class, registry.kind(kind).orElseThrow().property("role").orElseThrow().valueType(),
                    kind + ": the role with the step 2 kinds");
        }
        List<String> productionLines = TypeRowView.lines(production);
        assertTrue(productionLines.stream().noneMatch(l -> l.startsWith("TextRole|") || l.startsWith("FieldRole|")),
                "no role type rows in production");
    }

    @Test
    void typeRowsAndDefaultsOfTheNewKinds() {
        List<String> lines = TypeRowView.lines(registry);
        for (String line : List.of(
                "Icon|-|children|1|0|sciens.cyrodracs.renderer.Icon",
                "Image|-|children|1|0|sciens.cyrodracs.renderer.Image",
                "FormLayout|-|layout|0|0|sciens.cyrodracs.renderer.FormLayout",
                "IconIcon|Icon|icon|0|1|java.lang.String",
                "IconSize|Icon|size|0|1|sciens.cyrodracs.renderer.PictureSize",
                "IconTone|Icon|tone|0|1|sciens.cyrodracs.appconfig.DisplayTone",
                "ImageSource|Image|source|0|0|java.lang.String",
                "ImageShape|Image|shape|0|1|sciens.cyrodracs.renderer.ImageShape",
                "ImageWhenEmpty|Image|whenEmpty|0|1|sciens.cyrodracs.renderer.ImageWhenEmpty",
                "FormLayoutSpacing|FormLayout|spacing|0|1|sciens.cyrodracs.renderer.SpacingSize",
                "LayoutHintsLabel|LayoutHints|label|0|0|java.lang.String",
                "LayoutHintsSpanBothColumns|LayoutHints|spanBothColumns|0|0|java.lang.Boolean",
                "TextRole|Text|role|0|1|sciens.cyrodracs.renderer.TextRole",
                "FieldRole|Field|role|0|1|sciens.cyrodracs.renderer.TextRole",
                "RangeRole|Range|role|0|1|sciens.cyrodracs.renderer.TextRole",
                "LiteralRole|Literal|role|0|1|sciens.cyrodracs.renderer.TextRole")) {
            assertTrue(lines.contains(line), line + " in " + lines);
        }
        KindDescriptor icon = registry.kind("Icon").orElseThrow();
        assertTrue(icon.property("icon").orElseThrow().required());
        assertEquals("icon", icon.property("icon").orElseThrow().valueSet(), "the icon list is a value set (RN14.8)");
        assertEquals("icon", icon.property("size").orElseThrow().defaultValue());
        assertNull(icon.property("tone").orElseThrow().defaultValue(), "no tone: the text colour");
        KindDescriptor image = registry.kind("Image").orElseThrow();
        assertEquals(List.of("small", "square", "contain", "hide"), List.of(
                image.property("size").orElseThrow().defaultValue(), image.property("shape").orElseThrow().defaultValue(),
                image.property("fit").orElseThrow().defaultValue(), image.property("whenEmpty").orElseThrow().defaultValue()));
        assertEquals("small", registry.kind("FormLayout").orElseThrow().property("spacing").orElseThrow().defaultValue());
        assertEquals("false", registry.kind("LayoutHints").orElseThrow().property("spanBothColumns").orElseThrow()
                .defaultValue());
        assertNull(registry.kind("Text").orElseThrow().property("role").orElseThrow().defaultValue(),
                "no row: the slot's default");
    }

    @Test
    void loadsIconsRolesAndAFormAndRefusesAnUnknownIcon() {
        MemoryRows rows = new MemoryRows();
        var r = rows.add(1, null, "EntityRenderer", "card");
        var i = rows.add(2, r, "Icon", "kind");
        rows.add(3, i, "IconIcon", "business", "business");
        rows.add(4, i, "IconTone", "PRIMARY", "PRIMARY");
        var name = rows.add(5, r, "Field", "name");
        rows.add(6, name, "FieldPath", "name");
        rows.add(7, name, "FieldRole", "title", "title");
        var b = rows.add(8, r, "Box", "facts");
        var fl = rows.add(9, b, "FormLayout", "facts_layout");
        rows.add(10, fl, "FormLayoutSpacing", "medium", "medium");
        var web = rows.add(11, b, "Field", "website");
        rows.add(12, web, "FieldPath", "website");
        var wh = rows.add(13, web, "LayoutHints", "website_hints");
        rows.add(14, wh, "LayoutHintsLabel", "Website");
        var bad = rows.add(15, r, "Icon", "bad");
        rows.add(16, bad, "IconIcon", "unicorn", "unicorn");

        LoadedTree<EntityRenderer> loaded = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS)
                .load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("UNKNOWN_ICON"), codes(loaded.issues()), "the loader knows the icon list by itself");
        EntityRenderer card = loaded.root();
        Icon kind = (Icon) card.getChildren().get(0);
        assertEquals(List.of("business", DisplayTone.PRIMARY), List.of(kind.getIcon(), kind.getTone()));
        assertEquals(PictureSize.icon, kind.getSize(), "no row: the default");
        assertEquals(TextRole.title, ((Field) card.getChildren().get(1)).getRole());
        Box facts = (Box) card.getChildren().get(2);
        assertEquals(SpacingSize.medium, ((FormLayout) facts.getLayout()).getSpacing());
        assertEquals("Website", ((Field) facts.getChildren().get(0)).getHints().getLabel());
        assertNull(((Icon) card.getChildren().get(3)).getIcon(), "an unknown name is left unset");
        assertEquals(List.of("UNKNOWN_ICON"), codes(RendererChecks.check(card)), "the checker says so too");
    }

    // ---- icons (RN14.8) ----

    @Test
    void theIconListHas59UniqueNames() {
        assertEquals(59, IconNames.NAMES.size());
        assertEquals(59, new HashSet<>(IconNames.NAMES).size());
        assertTrue(IconNames.isKnown("business"));
        assertFalse(IconNames.isKnown("unicorn"));
        assertFalse(IconNames.isKnown(null));
    }

    @Test
    void anIconIsABlockItsAltTextIsItsPlainTextAndAnUnknownNameGivesAnErrorPiece() {
        Person p = federation();
        Icon withAlt = icon("kind", "business");
        withAlt.setAlt("organisation");
        withAlt.setTone(DisplayTone.PRIMARY);
        EntityRenderer r = renderer(icon("deco", "flag"), field("name", 1), withAlt, icon("bad", "unicorn"));
        RenderResult page = render(r, p, RenderContext.PAGE);
        List<Object> kids = rootChildren(page);
        assertEquals(Map.of("kind", "Icon", "code", "deco", "icon", "flag", "size", "icon", "children", List.of()),
                kids.get(0), "decorative: no alt, no tone");
        assertEquals("Austrian Chess Federation", kids.get(1), "an icon is a block: the run ends before it");
        assertEquals(Map.of("kind", "Icon", "code", "kind", "icon", "business", "size", "icon", "tone", "PRIMARY",
                "alt", "organisation", "children", List.of()), kids.get(2));
        assertEquals("Error", ((Map<?, ?>) kids.get(3)).get("kind"), "an unknown name: an error piece");
        assertEquals("Austrian Chess Federation · organisation · ?", page.plain(),
                "the decorative icon gives nothing and no separator (RN14.9)");
    }

    @Test
    void theJavaHelperBuildsADecorativeIcon() {
        RendererInjectable java = new RendererInjectable() {
            @Override
            public void execute() {
                add(icon("business"));
                add(icon("warning", DisplayTone.WARNING));
            }
        };
        java.execute();
        List<?> result = java.getResult();
        Icon first = (Icon) result.get(0);
        assertEquals(List.of("business"), List.of(first.getIcon()));
        assertNull(first.getAlt(), "decorative (duck 15)");
        assertEquals(DisplayTone.WARNING, ((Icon) result.get(1)).getTone());
    }

    // ---- images (RN14.6) ----

    @Test
    void theUrlCheckLetsHttpsAndRelativePathsThroughAndRefusesEverythingElse() {
        for (String ok : List.of("https://cdn.example.at/a.png", "HTTPS://cdn.example.at/a?b=1", "/files/a.png",
                "files/a.png", "a.png", "./a.png", "../pics/a.png")) {
            assertEquals(ok, ImageUrls.check(ok).url(), ok);
        }
        for (String bad : List.of("http://example.at/a.png", "data:image/png;base64,AAAA", "javascript:alert(1)",
                "JavaScript:alert(1)", "//evil.example/a.png", "ftp://example.at/a.png", " https://x.at/a.png",
                "java\tscript:alert(1)", "/\\evil.example/a.png", "\\\\evil/a.png", "https:/x.at", "https://",
                "https://user@evil.at/a.png", "mailto:a@b.at", "a:b/c.png", "vbscript:x", "file:///etc/passwd")) {
            ImageUrls.Checked c = ImageUrls.check(bad);
            assertNull(c.url(), bad);
            assertNotNull(c.refused(), bad);
        }
        assertTrue(ImageUrls.check(null).empty());
        assertTrue(ImageUrls.check("  ").empty());
    }

    @Test
    void anImageSendsAnAllowedUrlRefusesOthersAndHidesOrKeepsItsSpaceWhenEmpty() {
        Person p = federation();
        Image picture = image("picture", "picture");
        picture.setSize(PictureSize.medium);
        picture.setShape(ImageShape.circle);
        picture.setFit(ImageFit.cover);
        EntityRenderer r = renderer(picture, field("name", 1));

        p.picture = "https://cdn.example.at/fed.png";
        List<Object> kids = rootChildren(render(r, p, RenderContext.PAGE));
        assertEquals(Map.of("kind", "Image", "code", "picture", "url", "https://cdn.example.at/fed.png",
                "size", "medium", "shape", "circle", "fit", "cover", "alt", "Austrian Chess Federation",
                "children", List.of()), kids.get(0),
                "the default alt text is the record's plain string, without the image (P99 A, provisional)");

        p.picture = "http://tracker.example/pixel.png";
        Map<?, ?> refused = (Map<?, ?>) rootChildren(render(r, p, RenderContext.PAGE)).get(0);
        assertFalse(refused.containsKey("url"), "refused before it leaves the server: the browser draws the placeholder");
        assertFalse(refused.containsKey("empty"));

        p.picture = null;
        assertEquals(List.of("Austrian Chess Federation"), rootChildren(render(r, p, RenderContext.PAGE)),
                "whenEmpty hide (the default): no node");
        picture.setWhenEmpty(ImageWhenEmpty.keepSpace);
        Map<?, ?> kept = (Map<?, ?>) rootChildren(render(r, p, RenderContext.PAGE)).get(0);
        assertEquals(List.of(true, "medium", ""), List.of(kept.get("empty"), kept.get("size"), kept.get("alt")),
                "keepSpace: a grey box of its size that says nothing");
        assertEquals("Austrian Chess Federation", render(r, p, RenderContext.PLAIN).plain());
    }

    @Test
    void anImageGivesPlainTextOnlyWithAltTextSetByHandAndInARefTheTargetsPlainString() {
        Person p = club();
        p.picture = "/files/graz.png";
        Image picture = image("picture", "picture");
        picture.setAlt("club logo");
        EntityRenderer r = renderer(picture, field("name", 1));
        RenderResult page = render(r, p, RenderContext.PAGE);
        assertEquals("club logo · Chess Club Graz", page.plain(), "alt set by hand: in the plain text (P99 A)");
        assertEquals("club logo", ((Map<?, ?>) rootChildren(page).get(0)).get("alt"));

        p.partOf.picture = "/files/federation.png";
        EntityRenderer withPicture = named("withPicture", "PERSON", image("logo", "picture"), field("name", 2));
        EntityRenderer outer = renderer(field("name", 3), ref("partOf", "partOf", "withPicture"));
        Map<String, EntityRenderer> map = Map.of("withPicture", withPicture);
        RenderResult result = new RenderService().withRenderers(map::get).render(outer, p, RenderContext.PAGE, GB);
        assertEquals("Chess Club Graz · Austrian Chess Federation", result.plain());
        Map<?, ?> logo = (Map<?, ?>) rootChildren(result).get(1);
        assertEquals("Austrian Chess Federation", logo.get("alt"), "in a Ref: the plain string of the target's record");
    }

    // ---- text roles (RN14.7, RN8) ----

    @Test
    void mixedRolesAreOneRunNodeWithSpansAndPlainRunsStayStrings() {
        Person p = federation();
        EntityRenderer r = renderer(role(field("name", 1), TextRole.title),
                group("since", role(literal(" (since ", 2), TextRole.caption),
                        role(fieldAs("year", "foundedYear", Format.year), TextRole.caption),
                        role(literal(")", 3), TextRole.caption)));
        RenderResult page = render(r, p, RenderContext.PAGE);
        assertEquals(List.of(Map.of("kind", "run", "spans", List.of(
                        Map.of("text", "Austrian Chess Federation", "role", "title"),
                        Map.of("text", " (since 1920)", "role", "caption")))),
                rootChildren(page), "one run, neighbouring caption pieces share one span (P84 A)");
        assertEquals("Austrian Chess Federation (since 1920)", page.plain(), "plain joins the spans without a separator");
        assertFalse(page.filled().isOnlyText(), "a run with roles is more than text: the tree is sent (RN8)");

        EntityRenderer bodyOnly = renderer(role(field("name", 1), TextRole.body), literal(" · ", 2), field("foundedYear", 3));
        RenderResult plainRun = render(bodyOnly, p, RenderContext.PAGE);
        assertEquals(List.of("Austrian Chess Federation · 1920"), rootChildren(plainRun), "body only: a JSON string");
        assertTrue(plainRun.filled().isOnlyText(), "no tree for a plain run");

        EntityRenderer mixed = renderer(role(field("name", 1), TextRole.title), literal(" · ", 2),
                role(fieldAs("y", "foundedYear", Format.year), TextRole.caption));
        assertEquals(List.of(Map.of("kind", "run", "spans", List.of(
                Map.of("text", "Austrian Chess Federation", "role", "title"), Map.of("text", " · "),
                Map.of("text", "1920", "role", "caption")))), rootChildren(render(mixed, p, RenderContext.CELL)),
                "a span without role is body; the same in a cell");
    }

    @Test
    void theRoleFollowsPieceThenSlotThenBody() {
        Person p = federation();
        Group g = GroupsAndGridsTest.group("org", GroupFrame.card, null, null, field("website", 4));
        g.setTitle(slot(new GroupTitle(), "org_title", field("name", 1), role(literal(" · club", 2), TextRole.body),
                role(literal(" · note", 3), TextRole.caption)));
        RenderResult page = render(renderer(g), p, RenderContext.PAGE);
        Map<?, ?> title = (Map<?, ?>) children(rootChildren(page).get(0)).get(0);
        assertEquals("GroupTitle", title.get("kind"));
        assertEquals(List.of(Map.of("kind", "run", "spans", List.of(
                Map.of("text", "Austrian Chess Federation", "role", "title"), Map.of("text", " · club"),
                Map.of("text", " · note", "role", "caption")))), title.get("children"),
                "no role: the slot's title; body and caption set on the piece win");
        Map<?, ?> content = (Map<?, ?>) children(rootChildren(page).get(0)).get(1);
        assertEquals(List.of("https://chess.example.at"), content.get("children"), "a content slot: body, a plain string");
    }

    // ---- FormLayout (RN14.3, RN7.2) ----

    private EntityRenderer facts() {
        Box facts = box("facts", form("facts_layout"),
                labelled(fieldAs("founded", "foundedYear", Format.year), "Founded"),
                labelled(field("website", 2), "Website"),
                labelled(field("email", 3), "Email"),
                labelled(ref("partOf", "partOf", "personName"), "Part of"));
        return renderer(facts);
    }

    @Test
    void aFormHasOneRowPerChildWithItsLabelAndADashForAChildThatDrawsNothing() {
        RenderResult page = render(facts(), club(), RenderContext.PAGE);
        Map<?, ?> box = (Map<?, ?>) rootChildren(page).get(0);
        assertEquals(Map.of("kind", "FormLayout", "spacing", "small"), box.get("layout"));
        assertEquals(List.of(
                Map.of("kind", "row", "label", "Founded", "children", List.of("1898")),
                Map.of("kind", "row", "label", "Website", "empty", true, "children", List.of()),
                Map.of("kind", "row", "label", "Email", "empty", true, "children", List.of()),
                Map.of("kind", "row", "label", "Part of", "children", List.of("Austrian Chess Federation"))),
                box.get("children"), "rows cut runs; empty rows stand with \"–\" on a page (P78 A, P87 A)");
        assertEquals("Founded: 1898 · Part of: Austrian Chess Federation", page.plain(),
                "label: value, empty rows left out (P89 A)");

        RenderResult cell = render(facts(), club(), RenderContext.CELL);
        assertEquals(List.of("Founded", "Part of"), children(rootChildren(cell).get(0)).stream()
                .map(c -> ((Map<?, ?>) c).get("label")).toList(), "a cell drops empty rows (duck 15)");
        assertEquals(page.plain(), cell.plain());
        assertEquals(page.plain(), render(facts(), club(), RenderContext.PLAIN).plain());

        RenderResult fed = render(facts(), federation(), RenderContext.PAGE);
        assertEquals("Founded: 1920 · Website: https://chess.example.at · Email: office@chess-federation.example.at",
                fed.plain());
        assertEquals(Map.of("kind", "row", "label", "Part of", "empty", true, "children", List.of()),
                children(rootChildren(fed).get(0)).get(3), "a Ref that returns nothing: \"–\"");
    }

    @Test
    void aRuleHidesTheRowAndTheChildsOwnEmptyLookWins() {
        Person p = new Person(20, "Leitner, Lukas");
        Field website = labelled(field("website", 2), "Website");
        website.setVisibilityRule(rule(70, "website", null));
        Text since = labelled(text("since {foundedYear}", 4), "Since");
        Field member = labelled(field("member", 5), "Member");
        member.setFormat(Format.yesNo);
        member.setCheckMark(true);
        p.member = false;
        Each tags = labelled(each("tags", "tags", "tagChip"), "Tags");
        tags.setEmpty(empty("tags_empty", text("no tags", 6)));
        Literal sign = labelled(lit("sign", "·"), "Sign");
        EntityRenderer r = renderer(box("facts", form("facts_layout"), labelled(field("name", 1), "Name"), website,
                since, member, tags, sign));
        RenderResult page = render(r, p, RenderContext.PAGE);
        List<Object> rows = children(rootChildren(page).get(0));
        assertEquals(List.of("Name", "Since", "Member", "Tags", "Sign"),
                rows.stream().map(c -> ((Map<?, ?>) c).get("label")).toList(),
                "the rule hides the Website row with its label");
        assertEquals(true, ((Map<?, ?>) rows.get(1)).get("empty"), "a Text whose placeholders are all empty");
        assertEquals(true, ((Map<?, ?>) rows.get(2)).get("empty"), "a false check mark counts as empty");
        assertNull(((Map<?, ?>) rows.get(3)).get("empty"), "the Each shows its empty slot: its own look wins");
        assertNull(((Map<?, ?>) rows.get(4)).get("empty"), "a Literal is drawn");
        assertEquals("Name: Leitner, Lukas · Tags: no tags · Sign: ·", page.plain());
    }

    @Test
    void aRefIsOneRowWithEverythingItReturnsAndSpanBothColumnsHasNoLabel() {
        Person p = club();
        EntityRenderer two = named("two", "PERSON", field("name", 1), DisplayLeavesTest.badge("b", "member", null));
        Field note = field("name", 9);
        LayoutHints both = hints("name_hints", null, null);
        both.setSpanBothColumns(true);
        note.setHints(both);
        EntityRenderer r = renderer(box("facts", form("facts_layout"),
                labelled(ref("partOf", "partOf", "two"), "Part of"), separator("s1"), note, separator("s2")));
        Map<String, EntityRenderer> map = Map.of("two", two);
        RenderResult page = new RenderService().withRenderers(map::get).render(r, p, RenderContext.PAGE, GB);
        List<Object> rows = children(rootChildren(page).get(0));
        assertEquals(3, rows.size(), "the second separator ends the form and is dropped");
        Map<?, ?> partOf = (Map<?, ?>) rows.get(0);
        assertEquals("Part of", partOf.get("label"));
        assertEquals(2, ((List<?>) partOf.get("children")).size(), "one row holding the name and the badge (P88 A)");
        assertEquals(Map.of("kind", "row", "spanBothColumns", true, "children", List.of(Map.of("kind", "Separator",
                "code", "s1", "spacing", "none", "direction", "horizontal", "children", List.of()))), rows.get(1));
        assertEquals(Map.of("kind", "row", "spanBothColumns", true, "children", List.of("Chess Club Graz")), rows.get(2));
        assertEquals("Part of: Austrian Chess Federation · member · Chess Club Graz", page.plain());
    }

    // ---- the full contactCard of RN14.9 in memory ----

    /** RN14.9 with a fixed icon for the kind (the demo test runs the Java piece) and the tags as a list path. */
    private EntityRenderer contactCard() {
        Box header = box("header", null, icon("kindIcon", "business"), role(field("name", 1), TextRole.title),
                group("since", role(lit("lit1", " (since "), TextRole.caption),
                        role(fieldAs("sinceYear", "foundedYear", Format.year), TextRole.caption),
                        role(lit("lit2", ")"), TextRole.caption)));
        Group org = GroupsAndGridsTest.group("organisation", GroupFrame.card, DisplayTone.PRIMARY, "Organisation");
        org.setVisibilityRule(rule(71, "foundedYear", null));
        GroupContent content = slot(new GroupContent(), "organisation_content",
                labelled(fieldAs("founded", "foundedYear", Format.year), "Founded"),
                labelled(field("website", 2), "Website"),
                labelled(field("email", 3), "Email"),
                labelled(ref("partOf", "partOf", "personName"), "Part of"));
        content.setLayout(form("organisation_content_layout"));
        org.setContent(content);
        Each tags = each("tags", "tags", "tagChip");
        tags.setEmpty(empty("tags_empty", text("no tags", 4)));
        EntityRenderer r = renderer(header, separator("s1"), org, separator("s2"), tags);
        r.setCode("contactCard");
        VBoxLayout layout = vbox("contactCard_layout");
        r.setLayout(layout);
        return r;
    }

    @Test
    void theFullContactCardGivesThePlainStringsOfRn149InEveryContext() {
        EntityRenderer r = contactCard();
        Map<String, Person> cards = new LinkedHashMap<>();
        cards.put("Austrian Chess Federation (since 1920) · Founded: 1920 · Website: https://chess.example.at"
                + " · Email: office@chess-federation.example.at · Partner", federation());
        cards.put("Chess Club Graz (since 1898) · Founded: 1898 · Part of: Austrian Chess Federation · Member", club());
        cards.put("Leitner, Lukas · no tags", new Person(20, "Leitner, Lukas"));
        for (Map.Entry<String, Person> e : cards.entrySet()) {
            for (RenderContext ctx : RenderContext.values()) {
                assertEquals(e.getKey(), render(r, e.getValue(), ctx).plain(), e.getValue().name + " " + ctx);
            }
        }
        RenderResult graz = render(r, club(), RenderContext.PAGE);
        Map<?, ?> header = (Map<?, ?>) rootChildren(graz).get(0);
        assertEquals("Icon", ((Map<?, ?>) children(header).get(0)).get("kind"));
        assertEquals(Map.of("kind", "run", "spans", List.of(Map.of("text", "Chess Club Graz", "role", "title"),
                Map.of("text", " (since 1898)", "role", "caption"))), children(header).get(1));
        Map<?, ?> group = (Map<?, ?>) rootChildren(graz).get(2);
        Map<?, ?> formSlot = (Map<?, ?>) children(group).get(1);
        assertEquals(List.of("Founded", "Website", "Email", "Part of"),
                children(formSlot).stream().map(c -> ((Map<?, ?>) c).get("label")).toList(), "rows with \"–\"");
        assertEquals(List.of(), RendererChecks.check(r), "the card is clean");
    }

    // ---- checker (RN14.10) ----

    @Test
    void theCheckerKnowsIconsLabelsAndHintCodes() {
        Field inBox = labelled(field("website", 2), "Website");
        Field bothAndLabel = labelled(field("email", 3), "Email");
        ((LayoutHints) bothAndLabel.getHints()).setSpanBothColumns(true);
        Field spanInForm = field("name", 4);
        LayoutHints span = hints("name_hints", null, null);
        span.setColumnSpan(2);
        spanInForm.setHints(span);
        Field twin = labelled(field("foundedYear", 5), "Founded");
        ((LayoutHints) twin.getHints()).setCode("website_hints"); // a hints code taken twice
        Field inGrid = labelled(field("picture", 6), "Picture");
        EntityRenderer r = renderer(icon("bad", "unicorn"), icon("none", null),
                box("b", null, inBox),
                box("f", form("f_layout"), bothAndLabel, spanInForm, labelled(ref("partOf", "partOf", "personName"), "Part of"),
                        labelled(field("member", 7), "Member"), twin),
                box("g", grid("g_layout", 2), inGrid));
        List<String> codes = codes(RendererChecks.check(r));
        assertEquals(List.of("UNKNOWN_ICON", "UNKNOWN_ICON", "IGNORED_HINT", "HINT_ON_INLINE", "IGNORED_HINT",
                "IGNORED_HINT", "HELPER_CODE", "DUPLICATE_CODE", "IGNORED_HINT"), codes,
                "unknown icons; a label under a box layout (and a word piece's hints there); a label beside"
                        + " spanBothColumns; a column span in a form; the twin hints code; a label under a grid;"
                        + " a word piece and a Ref in a form are rows (no HINT_ON_INLINE, no Ref IGNORED_HINT)");

        EntityRenderer labelledTarget = named("labelledTarget", "PERSON", labelled(field("name", 1), "Name"));
        EntityRenderer user = named("user", "PERSON", box("f", form("f_layout"),
                labelled(ref("partOf", "partOf", "labelledTarget"), "Part of")));
        List<String> refCodes = codes(RendererChecks.checkRefs(List.of(labelledTarget, user), t -> null));
        assertEquals(List.of("REF_TARGET_LABELS"), refCodes, "labels on a Ref target's pieces are ignored (P88 A)");
    }

    @Test
    void orphanedLabelKeysAreFound() {
        EntityRenderer card = contactCard();
        assertEquals("app.renderer.contactCard.website.label", RendererChecks.labelKey("contactCard", "website"));
        List<String> keys = List.of("app.renderer.contactCard.website.label", "app.renderer.contactCard.fax.label",
                "app.renderer.gone.website.label", "app.renderer.contactCard.website.words", "app.other.x.label");
        assertEquals(List.of("ORPHAN_LABEL_KEY", "ORPHAN_LABEL_KEY"),
                codes(RendererChecks.orphanedLabelKeys(List.of(card), keys)), "fax and gone; other keys are not labels");
        assertTrue(RendererChecks.orphanedLabelKeys(List.of(card), keys).get(0).message().contains("fax"));
    }
}

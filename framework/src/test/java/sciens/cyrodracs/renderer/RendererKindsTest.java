package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.DescriptorsJson;
import sciens.cyrodracs.metamodel.KindDescriptor;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.PropertyDescriptor;
import sciens.cyrodracs.metamodel.TypeRowView;
import sciens.cyrodracs.renderer.format.DateStyle;
import sciens.cyrodracs.renderer.format.Format;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The word kinds and the optional group of renderables.md step 1a (phase
 * 1a-1): descriptors, loading from rows in memory, refusals.
 */
class RendererKindsTest {

    private final MetamodelRegistry registry = MetamodelConfiguration.frameworkRegistry();
    private final ConfigTreeLoader loader = new ConfigTreeLoader(registry, MemoryRows.VALUE_SETS);
    private final MemoryRows rows = new MemoryRows();

    // ---- production (phase 1a-0; since phase 3-0 with the kinds of steps 1b and 2) ----

    @Test
    void theProductionRegistryHoldsThePieceKindsAndTheOrderedChildrenRelation() {
        MetamodelRegistry production = MetamodelConfiguration.frameworkRegistry();
        assertEquals(List.of("EntityRenderer", "SortField", "Text", "Field", "Literal", "Range", "OptionalGroup",
                "VisibilityRule", "Badge", "Chip", "StatusDot", "Box", "HBoxLayout", "VBoxLayout", "LayoutHints",
                "Stretch", "Spacing", "Ref", "Each", "EachEmpty", "Injectable", "Group", "GroupTitle", "GroupContent",
                "Alert", "AlertTitle", "AlertContent", "GridLayout", "Separator", "Icon", "Image", "FormLayout",
                "DataForm", "FormTitle", "FormContent", "FormMessage", "FormActions", "DataFormElement", "Table",
                "ValidityRule", "EditabilityRule", "ContextBinding", "TableColumn", "Action",
                "TableTitle", "TableActions", "TableRowActions", "TableEmpty", "TableFooter", "Tabs", "Tab", "TabContent",
                "FormRef", "Wizard", "Step", "StepContent"),
                production.kinds().stream().map(KindDescriptor::code).toList(),
                "the pilot, 1a, the 24 kinds (RN15.6, phase 3-0), the form kinds (phase 3-2), the Action (3-7), the Table's slots (3-8), Tabs, Tab, TabContent (3-9), FormRef (3-10) and Wizard, Step, StepContent (3-11)");
        assertTrue(production.kind("EntityRenderer").orElseThrow().relation("children").orElseThrow().ordered());
        assertTrue(production.kind("OptionalGroup").orElseThrow().relation("children").orElseThrow().ordered());
        assertFalse(production.kind("EntityRenderer").orElseThrow().relation("sortFields").orElseThrow().ordered(),
                "legacy rows predate the position column");
    }

    @Test
    void aPieceWithoutPositionIsReportedAndStillLoadedLast() {
        var r = rows.add(1, null, "EntityRenderer", "addressCaption");
        var late = rows.add(2, r, "Literal", "late");
        rows.add(3, late, "LiteralValue", "!");
        var first = rows.add(4, r, "Literal", "first");
        rows.add(5, first, "LiteralValue", "a");
        rows.get(late).setPosition(null);
        rows.get(first).setPosition(1);
        // the loader reads the rows in the order the source gives (AppConfigTreeBuilder sorts, P67 A)
        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("MISSING_POSITION"), codes(loaded.issues()));
        assertEquals(late, loaded.issues().get(0).nodeId());
        assertEquals(2, loaded.root().getChildren().size());
    }

    // ---- descriptors ----

    @Test
    void childrenAllowEveryPieceAndGroupsOnlyInlinePieces() {
        List<String> inline = List.of("Text", "Field", "Literal", "Range", "OptionalGroup");
        List<String> pieces = List.of("Text", "Field", "Literal", "Range", "OptionalGroup", "Badge", "Chip",
                "StatusDot", "Box", "Stretch", "Spacing", "Ref", "Each", "Injectable", "Group", "Alert", "Separator",
                "Icon", "Image", "DataFormElement", "Table", "Action", "Tabs", "Tab", "FormRef", "Wizard", "Step");
        // since phase 3-11 Wizard and Step are form pieces (only a form draws them; a Step only in a Wizard);
        // since phase 3-10 the FormRef is a form piece (it draws fields, so it stands where they stand);
        // since phase 3-9 Tabs and Tab are form pieces (only a form draws them; a Tab only in a Tabs);
        // since phase 3-7 the Action leaf is a form piece as well;
        // since phase 3-6 Input (DataFormElement) and Table are pieces too (a form's Group or Box holds
        // them); a renderer never draws them, the checker warns FIELD_OUTSIDE_CONTENT
        assertEquals(pieces, registry.kind("EntityRenderer").orElseThrow().relation("children").orElseThrow().allowedKinds());
        assertTrue(registry.kind("OptionalGroup").orElseThrow().relation("children").orElseThrow().allowedKinds()
                .containsAll(inline), "all step-1a kinds are inline (RN2.9)");
        assertFalse(registry.kind("OptionalGroup").orElseThrow().relation("children").orElseThrow().allowedKinds()
                .contains("EntityRenderer"), "a renderer is only a root (RN1)");
    }

    @Test
    void theTypeRowsAreThoseOfTheWorkedExample() {
        List<String> lines = TypeRowView.lines(registry);
        // metamodel.md MM5: no parent type, field_name children, a collection
        for (String kind : List.of("Field", "Literal", "Text", "OptionalGroup", "Range")) {
            assertTrue(lines.contains(kind + "|-|children|1|0|sciens.cyrodracs.renderer." + kind), kind + " in " + lines);
        }
        assertTrue(lines.contains("FieldPath|Field|path|0|0|java.lang.String"));
        assertTrue(lines.contains("FieldFormat|Field|format|0|1|sciens.cyrodracs.renderer.format.Format"));
        assertTrue(lines.contains("LiteralValue|Literal|value|0|0|java.lang.String"));
        assertTrue(lines.contains("TextWords|Text|words|0|0|java.lang.String"));
        assertTrue(lines.contains("RangeToPath|Range|toPath|0|0|java.lang.String"));
        assertTrue(lines.contains("RangeStyle|Range|style|0|1|sciens.cyrodracs.renderer.format.DateStyle"));
        assertTrue(lines.stream().noneMatch(l -> l.startsWith("OptionalGroup") && !l.startsWith("OptionalGroup|")),
                "a group has no properties in step 1a");
        // step 0's rows are unchanged
        assertTrue(lines.containsAll(TypeRowView.lines(MetamodelConfiguration.frameworkRegistry())));
    }

    @Test
    void formatOptionsAndDefaults() {
        KindDescriptor field = registry.kind("Field").orElseThrow();
        assertEquals(List.of("path", "format", "pattern", "digits", "currency", "currencyPath", "style", "seconds",
                "yesWord", "noWord", "checkMark", "role"), field.properties().stream().map(PropertyDescriptor::name).toList());
        assertTrue(field.property("path").orElseThrow().required());
        assertEquals("asIs", field.property("format").orElseThrow().defaultValue());
        assertEquals("false", field.property("checkMark").orElseThrow().defaultValue());
        KindDescriptor range = registry.kind("Range").orElseThrow();
        assertEquals("\u2013", range.property("separator").orElseThrow().defaultValue());
        assertTrue(range.property("toPath").orElseThrow().required());
        assertNull(range.property("openEndWord").orElseThrow().defaultValue());
        assertTrue(registry.kind("Literal").orElseThrow().property("value").orElseThrow().required());
        assertTrue(registry.kind("Text").orElseThrow().property("words").orElseThrow().required());
        assertEquals(List.of("asIs", "number", "decimal", "money", "year", "date", "time", "dateTime", "enumText", "yesNo"),
                java.util.Arrays.stream(Format.values()).map(Enum::name).toList(), "the names of RN2.7");
    }

    // ---- loading ----

    /** The running example of metamodel.md MM5 without its visibility rule (phase 1a-2). */
    @Test
    void loadsTheAddressCaptionInSiblingOrder() {
        var r = rows.add(300, null, "EntityRenderer", "addressCaption");
        rows.add(301, r, "EntityRendererEntityType", "ADDRESS", "ADDRESS");
        rows.add(302, r, "EntityRendererTemplate", "{{street}}, …");
        var street = rows.add(310, r, "Field", "street");
        rows.add(311, street, "FieldPath", "street");
        var lit1 = rows.add(312, r, "Literal", "lit1");
        rows.add(313, lit1, "LiteralValue", ", ");
        var postal = rows.add(314, r, "Field", "postalCode");
        rows.add(315, postal, "FieldPath", "postalCode");
        var group = rows.add(320, r, "OptionalGroup", "country");
        var lit3 = rows.add(321, group, "Literal", "lit3");
        rows.add(322, lit3, "LiteralValue", " (");
        var code = rows.add(323, group, "Field", "country_code");
        rows.add(324, code, "FieldPath", "country.code");
        var lit4 = rows.add(325, group, "Literal", "lit4");
        rows.add(326, lit4, "LiteralValue", ")");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        EntityRenderer renderer = loaded.root();
        assertEquals("{{street}}, …", renderer.getTemplate(), "the template stays beside the tree (RN11)");
        assertEquals(List.of("street", "lit1", "postalCode", "country"),
                renderer.getChildren().stream().map(IPiece::getCode).toList());
        Field f = (Field) renderer.getChildren().get(0);
        assertEquals(310L, f.getId());
        assertEquals("street", f.getPath());
        assertEquals(Format.asIs, f.getFormat(), "without a format: asIs (RN2.1)");
        assertEquals(Boolean.FALSE, f.getCheckMark());
        assertEquals(", ", ((Literal) renderer.getChildren().get(1)).getValue(), "blanks kept (MM4)");
        OptionalGroup g = (OptionalGroup) renderer.getChildren().get(3);
        assertEquals(List.of("lit3", "country_code", "lit4"), g.getChildren().stream().map(IPiece::getCode).toList());
        assertEquals("country.code", ((Field) g.getChildren().get(1)).getPath());
        assertEquals(List.of(311L), loaded.nodeIds().all(310L, "path"));
        assertEquals(List.of(), RendererChecks.check(renderer));
    }

    @Test
    void loadsFormatOptionsAndARange() {
        var r = rows.add(1, null, "EntityRenderer", "event");
        var range = rows.add(2, r, "Range", "price");
        rows.add(3, range, "RangePath", "price");
        rows.add(4, range, "RangeToPath", "maxPrice");
        rows.add(5, range, "RangeFormat", "money", "money");
        rows.add(6, range, "RangeCurrency", "EUR");
        rows.add(7, range, "RangeSeparator", "-");
        rows.add(8, range, "RangeOpenEndWord", "or more");
        var date = rows.add(9, r, "Field", "start");
        rows.add(10, date, "FieldPath", "startDate");
        rows.add(11, date, "FieldFormat", "date", "date");
        rows.add(12, date, "FieldStyle", "LONG", "LONG");
        rows.add(13, date, "FieldPattern", "EEE d. MMM");
        var active = rows.add(14, r, "Field", "active");
        rows.add(15, active, "FieldPath", "active");
        rows.add(16, active, "FieldFormat", "yesNo", "yesNo");
        rows.add(17, active, "FieldYesWord", "active");
        rows.add(18, active, "FieldNoWord", "inactive");
        var text = rows.add(19, r, "Text", "from");
        rows.add(20, text, "TextWords", "from {price:money}");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of(), loaded.issues());
        List<IPiece> children = loaded.root().getChildren();
        Range rg = (Range) children.get(0);
        assertEquals(List.of("price", "maxPrice", Format.money, "EUR", "-", "or more"),
                List.of(rg.getPath(), rg.getToPath(), rg.getFormat(), rg.getCurrency(), rg.getSeparator(), rg.getOpenEndWord()));
        Field d = (Field) children.get(1);
        assertEquals(List.of(Format.date, DateStyle.LONG, "EEE d. MMM"), List.of(d.getFormat(), d.getStyle(), d.getPattern()));
        Field a = (Field) children.get(2);
        assertEquals(List.of(Format.yesNo, "active", "inactive"), List.of(a.getFormat(), a.getYesWord(), a.getNoWord()));
        assertEquals("from {price:money}", ((Text) children.get(3)).getWords());
        assertEquals(List.of(), RendererChecks.check(loaded.root()));
    }

    @Test
    void aRangeWithoutSeparatorGetsTheDash() {
        var r = rows.add(1, null, "EntityRenderer", "camera");
        var range = rows.add(2, r, "Range", "years");
        rows.add(3, range, "RangePath", "foundedYear");
        rows.add(4, range, "RangeToPath", "closedYear");
        Range loaded = (Range) loader.load(EntityRenderer.class, rows.get(r), rows).root().getChildren().get(0);
        assertEquals("\u2013", loaded.getSeparator());
        assertNull(loaded.getOpenEndWord());
        assertEquals(Format.asIs, loaded.getFormat());
    }

    // ---- refusals ----

    @Test
    void missingRequiredValuesAndUnknownFormatsAreReported() {
        var r = rows.add(1, null, "EntityRenderer", "x");
        rows.add(2, r, "Field", "noPath");
        rows.add(3, r, "Literal", "noValue");
        var range = rows.add(4, r, "Range", "half");
        rows.add(5, range, "RangePath", "price");
        var bad = rows.add(6, r, "Field", "badFormat");
        rows.add(7, bad, "FieldPath", "price");
        rows.add(8, bad, "FieldFormat", "shouting", "shouting");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("MISSING_REQUIRED", "MISSING_REQUIRED", "MISSING_REQUIRED", "UNKNOWN_ENUM_VALUE"),
                codes(loaded.issues()));
        assertTrue(loaded.issues().get(2).message().contains("toPath (RangeToPath)"), loaded.issues().get(2).message());
        assertNull(((Field) loaded.root().getChildren().get(3)).getFormat(), "a bad value is NULL, not the default (MM4)");
    }

    @Test
    void aRendererIsNeverAChildAndAGroupHoldsOnlyInlinePieces() {
        var r = rows.add(1, null, "EntityRenderer", "outer");
        rows.add(2, r, "EntityRenderer", "inner");
        var group = rows.add(3, r, "OptionalGroup", "g");
        rows.add(4, group, "EntityRenderer", "nested");
        var f = rows.add(5, group, "Field", "name");
        rows.add(6, f, "FieldPath", "name");

        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, rows.get(r), rows);
        assertEquals(List.of("UNKNOWN_CHILD", "UNKNOWN_CHILD"), codes(loaded.issues()));
        assertEquals(List.of("g"), loaded.root().getChildren().stream().map(IPiece::getCode).toList());
        assertEquals(List.of("name"),
                ((OptionalGroup) loaded.root().getChildren().get(0)).getChildren().stream().map(IPiece::getCode).toList());
    }

    @Test
    void aGroupNeedsAValuePiece() {
        EntityRenderer renderer = renderer(
                group("onlyLiterals", literal("(", 11), literal(")", 12)),
                group("plainText", literal(" (", 21), text("no country", 22), literal(")", 23)),
                group("withField", literal(" (", 31), field("country.code", 32), literal(")", 33)),
                group("withText", text("from {price:money}", 41)),
                group("withRange", range("price", "maxPrice", 51)),
                group("outer", literal(" (", 61), group("inner", field("company.name", 62)), literal(")", 63)),
                group("outerOfEmpty", group("innerEmpty", literal("·", 72))));

        List<ConfigIssue> issues = RendererChecks.check(renderer);
        assertEquals(List.of("GROUP_WITHOUT_VALUE onlyLiterals", "GROUP_WITHOUT_VALUE plainText",
                        "GROUP_WITHOUT_VALUE outerOfEmpty", "GROUP_WITHOUT_VALUE innerEmpty"),
                issues.stream().map(i -> i.code() + " " + i.message().replaceAll(".*OptionalGroup '([^']+)'.*", "$1")).toList());
        assertTrue(issues.get(0).message().startsWith("Renderer 'r', OptionalGroup 'onlyLiterals'"), issues.get(0).message());
    }

    @Test
    void invalidPatternsAndUnknownPlaceholderFormatsAreReported() {
        Field date = field("start", 1);
        date.setFormat(Format.date);
        date.setPattern("yyyy-MM-dd'");
        Field number = field("price", 2);
        number.setFormat(Format.decimal);
        number.setPattern("#,##0.00.0");
        Field asIs = field("name", 3);
        asIs.setPattern("not read by asIs");
        Field good = field("time", 4);
        good.setFormat(Format.time);
        good.setPattern("HH:mm");

        List<ConfigIssue> issues = RendererChecks.check(renderer(date, number, asIs, good,
                text("at {start:time:HH:mm}", 5), text("at {start:when}", 6), text("on {start:date:qqqqqq}", 7)));
        assertEquals(List.of("INVALID_PATTERN", "INVALID_PATTERN", "UNKNOWN_FORMAT", "INVALID_PATTERN"), codes(issues));
        assertEquals(List.of(1L, 2L, 6L, 7L), issues.stream().map(ConfigIssue::nodeId).toList());
    }

    // ---- Text placeholders ----

    @Test
    void textSplitsIntoWordsAndPlaceholders() {
        assertEquals(List.of(new Text.Words("surface "), new Text.Placeholder("index", null, null)),
                Text.parse("surface {index}"));
        assertEquals(List.of(new Text.Words("from "), new Text.Placeholder("price", "money", null)),
                Text.parse("from {price:money}"));
        assertEquals(List.of(new Text.Placeholder("startTime", "time", "HH:mm")), Text.parse("{startTime:time:HH:mm}"),
                "the pattern keeps its colons");
        assertEquals(List.of(new Text.Words("a { b } {} {1x}")), Text.parse("a { b } {} {1x}"), "no placeholder: words");
        assertEquals(List.of(), Text.parse(null));
        assertEquals(Format.asIs, new Text.Placeholder("x", null, null).format());
        assertEquals(Format.dateTime, new Text.Placeholder("x", "dateTime", null).format());
        assertNull(new Text.Placeholder("x", "datetime", null).format(), "names are exact");
        assertEquals("company.name", Text.parse("{company.name}").get(0) instanceof Text.Placeholder p ? p.path() : null);
    }

    // ---- helpers ----

    static List<String> codes(List<ConfigIssue> issues) {
        return issues.stream().map(ConfigIssue::code).toList();
    }

    static EntityRenderer renderer(IPiece... pieces) {
        EntityRenderer r = new EntityRenderer();
        r.setCode("r");
        r.setChildren(List.of(pieces));
        return r;
    }

    static OptionalGroup group(String code, IInlinePiece... pieces) {
        OptionalGroup g = new OptionalGroup();
        g.setCode(code);
        g.setChildren(List.of(pieces));
        return g;
    }

    static Literal literal(String value, long id) {
        Literal l = new Literal();
        l.setId(id);
        l.setCode("lit" + id);
        l.setValue(value);
        return l;
    }

    static Text text(String words, long id) {
        Text t = new Text();
        t.setId(id);
        t.setCode("text" + id);
        t.setWords(words);
        return t;
    }

    static Field field(String path, long id) {
        Field f = new Field();
        f.setId(id);
        f.setCode(path.replace('.', '_'));
        f.setPath(path);
        f.setFormat(Format.asIs);
        return f;
    }

    static Range range(String from, String to, long id) {
        Range r = new Range();
        r.setId(id);
        r.setCode(from);
        r.setPath(from);
        r.setToPath(to);
        return r;
    }
}

package sciens.cyrodracs.metamodel;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The generic loader on rows built in memory (metamodel.md MM6). */
class ConfigTreeLoaderTest {

    enum Format { AS_IS, UPPER }

    interface Piece {}

    @ConfigKind("Literal")
    public static class Literal implements Piece {
        String code;
        @ConfigProperty(required = true) String value;
    }

    @ConfigKind("Text")
    public static class Text implements Piece {
        @ConfigProperty String words;
    }

    @ConfigKind("Rule")
    public static class Rule {
        Long id;
        @ConfigProperty String path;
        Long pathNodeId;
        @ConfigProperty Boolean negate;
    }

    @ConfigKind("Box")
    public static class Box {
        Long id;
        String code;
        @ConfigProperty(required = true) String path;
        Long pathNodeId;
        @ConfigProperty(defaultValue = "AS_IS") Format format;
        Long formatNodeId;
        @ConfigProperty Integer width;
        @ConfigProperty(defaultValue = "true") Boolean visible;
        @ConfigProperty List<String> tags = new ArrayList<>();
        @ConfigProperty List<Format> formats;
        @ConfigChild Rule rule;
        @ConfigChildren(allowed = Piece.class) List<Piece> pieces;
        @ConfigChildren(typeCode = "BoxOldRule", propertyPrefix = "BoxOldRule") List<Rule> oldRules;
    }

    @ConfigKind("Gauge")
    public static class Gauge {
        @ConfigProperty(required = true) Integer level;
        Long levelNodeId;
        @ConfigProperty(defaultValue = "false") Boolean flag;
        Long flagNodeId;
        @ConfigProperty Boolean strict;
        @ConfigProperty List<Integer> sizes;
    }

    /** A kind that may hold itself: rows could form a cycle. */
    @ConfigKind("Node")
    public static class Node {
        Long id;
        @ConfigProperty String label;
        @ConfigChildren List<Node> nodes;
    }

    private final MetamodelRegistry registry = MetamodelRegistry.of(Box.class, Rule.class, Literal.class, Text.class,
            Gauge.class, Node.class);
    private final ConfigTreeLoader loader = new ConfigTreeLoader(registry, Map.of());
    private final Rows rows = new Rows();

    @Test
    void loadsPropertiesChildrenDefaultsAndNodeIds() {
        var box = rows.add(1, null, "Box", "box1", null);
        rows.add(2, box, "BoxPath", "  street ", null);
        rows.add(3, box, "BoxFormat", "box1_format", "UPPER", true);
        rows.add(4, box, "BoxWidth", "12", null);
        rows.add(5, box, "BoxTags", "a", null);
        rows.add(6, box, "BoxTags", "b", null);
        rows.add(7, box, "BoxFormats", "x", "UPPER", true);
        rows.add(8, box, "BoxFormats", "y", "AS_IS", true);
        var rule = rows.add(9, box, "Rule", "rule", null);
        rows.add(10, rule, "RulePath", "country", null);
        rows.add(11, rule, "RuleNegate", "true", null);
        var lit = rows.add(12, box, "Literal", "lit1", null);
        rows.add(13, lit, "LiteralValue", ", ", null);
        var text = rows.add(14, box, "Text", "no", null);
        rows.add(15, text, "TextWords", "no country", null);
        var old = rows.add(16, box, "BoxOldRule", "old", null);
        rows.add(17, old, "BoxOldRulePath", "city", null);

        LoadedTree<Box> loaded = loader.load(Box.class, rows.get(box), rows);
        Box b = loaded.root();

        assertEquals(List.of(), loaded.issues());
        assertEquals(1L, b.id);
        assertEquals("box1", b.code);
        assertEquals("  street ", b.path, "texts are kept as written, blanks included (MM4)");
        assertEquals(Format.UPPER, b.format);
        assertEquals(12, b.width);
        assertEquals(Boolean.TRUE, b.visible, "default for a property without a row");
        assertEquals(List.of("a", "b"), b.tags);
        assertEquals(List.of(Format.UPPER, Format.AS_IS), b.formats, "a null list is created");

        assertEquals("country", b.rule.path);
        assertEquals(Boolean.TRUE, b.rule.negate);
        assertEquals(9L, b.rule.id);
        assertEquals(10L, b.rule.pathNodeId);

        assertEquals(2, b.pieces.size());
        assertEquals(", ", ((Literal) b.pieces.get(0)).value);
        assertEquals("lit1", ((Literal) b.pieces.get(0)).code);
        assertEquals("no country", ((Text) b.pieces.get(1)).words);

        assertEquals(1, b.oldRules.size(), "legacy relation code with prefixed property codes");
        assertEquals("city", b.oldRules.get(0).path);

        assertEquals(2L, b.pathNodeId);
        assertEquals(3L, b.formatNodeId);
        assertEquals(2L, loaded.nodeIds().of(b, "path"));
        assertEquals(List.of(5L, 6L), loaded.nodeIds().all(b, "tags"));
        assertEquals(17L, loaded.nodeIds().of(b.oldRules.get(0), "path"));
        assertNull(loaded.nodeIds().of(b, "visible"), "a default has no row");
    }

    @Test
    void reportsUnknownChildrenBadValuesAndMissingRequiredProperties() {
        var box = rows.add(1, null, "Box", "box1", null);
        rows.add(2, box, "Nonsense", "n", null);
        rows.add(3, box, "BoxFormat", "f", "SIDEWAYS", true);
        rows.add(4, box, "BoxWidth", "wide", null);
        rows.add(5, box, "BoxFormats", "x", null, true);  // an enum row without value counts as no row
        rows.add(6, box, "RulePath", "misplaced", null);  // a property of another kind
        var lit = rows.add(7, box, "Literal", "lit1", null);
        rows.add(8, box, null, "typeless", null);       // reported by the source, skipped here

        LoadedTree<Box> loaded = loader.load(Box.class, rows.get(box), rows);
        Box b = loaded.root();

        assertEquals(List.of(
                ConfigIssue.warning("UNKNOWN_CHILD", 2L,
                        "Row 2 ('n', Nonsense) is neither a property nor a child of Box 'box1'; ignored"),
                ConfigIssue.warning("UNKNOWN_ENUM_VALUE", 3L, "Row 3 (BoxFormat): 'SIDEWAYS' is not a value of Format; ignored"),
                ConfigIssue.warning("INVALID_VALUE", 4L, "Row 4 (BoxWidth): 'wide' is not a Integer value; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 6L,
                        "Row 6 ('misplaced', RulePath) is neither a property nor a child of Box 'box1'; ignored"),
                ConfigIssue.warning("MISSING_REQUIRED", 7L,
                        "Literal 'lit1' (row 7): the required property value (LiteralValue) is missing"),
                ConfigIssue.warning("MISSING_REQUIRED", 1L,
                        "Box 'box1' (row 1): the required property path (BoxPath) is missing")),
                loaded.issues());
        assertNull(b.format, "an unknown enum value leaves the property unset, not defaulted");
        assertEquals(3L, b.formatNodeId, "but its row is known, so the editor can fix it");
        assertNull(b.width);
        assertNull(b.formats);
        assertNull(b.rule);
    }

    @Test
    void loadsTheEntityRendererPilotWithLegacyCodesAndAValueSet() {
        MetamodelRegistry pilot = MetamodelRegistry.of(EntityRenderer.class, SortField.class);
        ValueSet entityTypes = new ValueSet() {
            @Override public boolean contains(String value) { return Set.of("ADDRESS").contains(value); }
            @Override public String issueCode() { return "UNKNOWN_ENTITY_TYPE"; }
            @Override public String describe() { return "an entity type of demo.model"; }
        };
        ConfigTreeLoader pilotLoader = new ConfigTreeLoader(pilot, Map.of("entityType", entityTypes));

        var r = rows.add(300, null, "EntityRenderer", "addressCaption", null);
        rows.add(301, r, "EntityRendererEntityType", "addressCaption_entityType", "ADDRESS", true);
        rows.add(302, r, "EntityRendererTemplate", "{{street}}, {{city}}", null);
        rows.add(303, r, "EntityRendererSearchField", "street", null);
        rows.add(304, r, "EntityRendererSearchField", "city", null);
        var s = rows.add(305, r, "EntityRendererSortField", "bycity", null);
        rows.add(306, s, "EntityRendererSortFieldField", "city", null);
        rows.add(307, s, "EntityRendererSortFieldDirection", "bycity_dir", "DESC", true);
        var other = rows.add(310, null, "EntityRenderer", "other", null);
        rows.add(311, other, "EntityRendererEntityType", "other_entityType", "NO_SUCH", true);
        rows.add(312, other, "SortField", "wrongParent", null);

        EntityRenderer renderer = pilotLoader.load(EntityRenderer.class, rows.get(r), rows).root();
        assertEquals(300L, renderer.getId());
        assertEquals("addressCaption", renderer.getCode());
        assertEquals("ADDRESS", renderer.getEntityType(), "from enum_value, not code");
        assertEquals(301L, renderer.getEntityTypeNodeId());
        assertEquals("{{street}}, {{city}}", renderer.getTemplate());
        assertEquals(302L, renderer.getTemplateNodeId());
        assertEquals(List.of("street", "city"), renderer.getSearchFields());
        SortField sort = renderer.getSortFields().get(0);
        assertEquals(305L, sort.getId());
        assertEquals("bycity", sort.getCode());
        assertEquals("city", sort.getField());
        assertEquals(306L, sort.getFieldNodeId());
        assertEquals(SortDirection.DESC, sort.getDirection());
        assertEquals(307L, sort.getDirectionNodeId());

        LoadedTree<EntityRenderer> broken = pilotLoader.load(EntityRenderer.class, rows.get(other), rows);
        assertNull(broken.root().getEntityType());
        assertEquals(311L, broken.root().getEntityTypeNodeId());
        assertTrue(broken.root().getSortFields().isEmpty(), "a provider's SortField code is not a renderer's");
        assertEquals(List.of(
                ConfigIssue.warning("UNKNOWN_ENTITY_TYPE", 311L,
                        "Row 311 (EntityRendererEntityType): 'NO_SUCH' is not an entity type of demo.model; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 312L,
                        "Row 312 ('wrongParent', SortField) is neither a property nor a child of EntityRenderer 'other'; ignored")),
                broken.issues());
    }

    @Test
    void aBadValueOfAMultiValuedPropertyIsLeftOutWithItsNodeId() { // B1
        var box = rows.add(1, null, "Box", "box1", null);
        rows.add(2, box, "BoxPath", "p", null);
        rows.add(3, box, "BoxFormats", "a", "UPPER", true);
        rows.add(4, box, "BoxFormats", "b", "SIDEWAYS", true);
        rows.add(5, box, "BoxFormats", "c", "AS_IS", true);

        LoadedTree<Box> loaded = loader.load(Box.class, rows.get(box), rows);

        assertEquals(List.of(Format.UPPER, Format.AS_IS), loaded.root().formats);
        assertEquals(List.of(3L, 5L), loaded.nodeIds().all(loaded.root(), "formats"),
                "values and node ids stay in step");
        assertEquals(List.of(ConfigIssue.warning("UNKNOWN_ENUM_VALUE", 4L,
                "Row 4 (BoxFormats): 'SIDEWAYS' is not a value of Format; ignored")), loaded.issues());
    }

    @Test
    void aBlankNumberOrBooleanCountsAsNoRow() { // B2
        var g = rows.add(1, null, "Gauge", "g", null);
        rows.add(2, g, "GaugeLevel", "", null);
        rows.add(3, g, "GaugeFlag", "   ", null);
        rows.add(4, g, "GaugeSizes", " ", null);
        rows.add(5, g, "GaugeSizes", "7", null);

        LoadedTree<Gauge> loaded = loader.load(Gauge.class, rows.get(g), rows);
        Gauge gauge = loaded.root();

        assertNull(gauge.level);
        assertNull(gauge.levelNodeId, "a blank row has no node id");
        assertEquals(Boolean.FALSE, gauge.flag, "the default applies");
        assertNull(gauge.flagNodeId);
        assertEquals(List.of(7), gauge.sizes);
        assertEquals(List.of(5L), loaded.nodeIds().all(gauge, "sizes"));
        assertEquals(List.of(ConfigIssue.warning("MISSING_REQUIRED", 1L,
                "Gauge 'g' (row 1): the required property level (GaugeLevel) is missing")), loaded.issues());
    }

    @Test
    void aBooleanIsOnlyTrueOrFalse() { // B3
        var g = rows.add(1, null, "Gauge", "g", null);
        rows.add(2, g, "GaugeLevel", "3", null);
        rows.add(3, g, "GaugeFlag", " TRUE ", null);
        rows.add(4, g, "GaugeStrict", "yes", null);

        LoadedTree<Gauge> loaded = loader.load(Gauge.class, rows.get(g), rows);
        assertEquals(Boolean.TRUE, loaded.root().flag, "any case, trimmed");
        assertNull(loaded.root().strict, "'yes' is not a Boolean: no silent false");
        assertEquals(List.of(ConfigIssue.warning("INVALID_VALUE", 4L,
                "Row 4 (GaugeStrict): 'yes' is not a Boolean value; ignored")), loaded.issues());

        var h = rows.add(10, null, "Gauge", "h", null);
        rows.add(11, h, "GaugeLevel", "1", null);
        rows.add(12, h, "GaugeFlag", "False", null);
        rows.add(13, h, "GaugeStrict", "1", null);
        LoadedTree<Gauge> second = loader.load(Gauge.class, rows.get(h), rows);
        assertEquals(Boolean.FALSE, second.root().flag);
        assertEquals(12L, second.root().flagNodeId);
        assertNull(second.root().strict);
        assertEquals("INVALID_VALUE", second.issues().get(0).code());
    }

    @Test
    void aSecondSingleChildIsReportedAndSkippedWithItsSubtree() { // B4
        var box = rows.add(1, null, "Box", "box1", null);
        rows.add(2, box, "BoxPath", "p", null);
        var first = rows.add(3, box, "Rule", "first", null);
        rows.add(4, first, "RulePath", "country", null);
        var second = rows.add(5, box, "Rule", "second", null);
        rows.add(6, second, "RulePath", "city", null);
        rows.add(7, second, "RuleNegate", "maybe", null);   // would be an issue if loaded

        LoadedTree<Box> loaded = loader.load(Box.class, rows.get(box), rows);
        Rule rule = loaded.root().rule;

        assertEquals(3L, rule.id, "the first one wins");
        assertEquals("country", rule.path);
        assertEquals(4L, rule.pathNodeId);
        assertEquals(List.of(4L), loaded.nodeIds().all(rule, "path"));
        assertEquals(List.of(ConfigIssue.warning("DUPLICATE_CHILD", 5L,
                "Row 5 ('second', Rule) is a second rule of Box 'box1'; the first one is kept, this one ignored")),
                loaded.issues(), "nothing from the skipped subtree");
    }

    @Test
    void aCycleIsReportedAndCut() { // B5
        var a = rows.add(1, null, "Node", "a", null);
        var b = rows.add(2, a, "Node", "b", null);
        rows.add(3, b, "NodeLabel", "B", null);
        rows.get(a).setParentObject(rows.get(b));          // a under b under a
        var self = rows.add(4, null, "Node", "self", null);
        rows.get(self).setParentObject(rows.get(self));    // a row that is its own parent

        LoadedTree<Node> loaded = loader.load(Node.class, rows.get(a), rows);
        assertEquals(1, loaded.root().nodes.size());
        assertEquals("B", loaded.root().nodes.get(0).label);
        assertNull(loaded.root().nodes.get(0).nodes, "cut: a is not loaded again below b");
        assertEquals(List.of(ConfigIssue.warning("CONFIG_CYCLE", 1L,
                "Row 1 ('a', Node) is met a second time below Node 'b' (the rows form a cycle); cut here")),
                loaded.issues());

        LoadedTree<Node> own = loader.load(Node.class, rows.get(self), rows);
        assertNull(own.root().nodes);
        assertEquals("CONFIG_CYCLE", own.issues().get(0).code());
        assertEquals(4L, own.issues().get(0).nodeId());
    }

    /** Rows in memory, children in id order. */
    private static final class Rows implements ConfigRows {
        private final Map<Long, AppConfigObjectEntity> byId = new LinkedHashMap<>();
        private final Map<String, AppConfigTypeEntity> types = new LinkedHashMap<>();

        Long add(long id, Long parent, String typeCode, String code, String enumValue) {
            return add(id, parent, typeCode, code, enumValue, false);
        }

        Long add(long id, Long parent, String typeCode, String code, String enumValue, boolean isEnum) {
            AppConfigObjectEntity row = new AppConfigObjectEntity();
            ReflectionTestUtils.setField(row, "id", id);
            if (typeCode != null) {
                AppConfigTypeEntity type = types.computeIfAbsent(typeCode, c -> {
                    AppConfigTypeEntity t = new AppConfigTypeEntity();
                    t.setCode(c);
                    return t;
                });
                type.setEnumType(isEnum);
                row.setType(type);
            }
            row.setCode(code);
            row.setEnumValue(enumValue);
            if (parent != null) row.setParentObject(byId.get(parent));
            byId.put(id, row);
            return id;
        }

        AppConfigObjectEntity get(Long id) {
            return byId.get(id);
        }

        @Override
        public List<AppConfigObjectEntity> childrenOf(Long parentId) {
            return byId.values().stream().filter(r -> parentId.equals(r.getParentObjectId())).toList();
        }

        @Override
        public String typeOf(AppConfigObjectEntity row) {
            return row.getType() == null ? null : row.getType().getCode();
        }
    }
}

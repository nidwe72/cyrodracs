package sciens.cyrodracs.metamodel;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The registry reads descriptors from annotations and refuses broken descriptions (metamodel.md MM3). */
class MetamodelRegistryTest {

    // ---- good kinds ----

    interface Piece {}

    @ConfigKind("Literal")
    public static class Literal implements Piece {
        @ConfigProperty(required = true) String value;
    }

    @ConfigKind("Text")
    public static class Text implements Piece {
        @ConfigProperty String words;
    }

    @ConfigKind("Group")
    public static class Group {
        Long id;
        String code;
        @ConfigProperty(defaultValue = "3") Integer depth;
        Long depthNodeId;
        @ConfigProperty(typeCode = "GroupOldTags") List<String> tags;
        @ConfigChildren(allowed = Piece.class) List<Piece> children;
    }

    @Test
    void readsKindsPropertiesAndRelations() {
        MetamodelRegistry registry = MetamodelRegistry.of(Group.class, Literal.class, Text.class);

        KindDescriptor group = registry.kind("Group").orElseThrow();
        assertSame(group, registry.kindOf(Group.class).orElseThrow());
        assertEquals(List.of("depth", "tags"), group.properties().stream().map(PropertyDescriptor::name).toList());

        PropertyDescriptor depth = group.property("depth").orElseThrow();
        assertEquals("GroupDepth", depth.typeCode(), "default code: kind code + field name with a capital");
        assertEquals(Integer.class, depth.valueType());
        assertEquals("3", depth.defaultValue());
        assertFalse(depth.multiValued());
        assertNotNull(depth.nodeIdField());

        PropertyDescriptor tags = group.property("tags").orElseThrow();
        assertEquals("GroupOldTags", tags.typeCode());
        assertTrue(tags.multiValued());
        assertEquals(String.class, tags.valueType());

        RelationDescriptor children = group.relation("children").orElseThrow();
        assertTrue(children.multiple());
        assertEquals(List.of("Literal", "Text"), children.allowedKinds(), "a marker interface stands for its kinds");
        assertNull(children.typeCode());
        assertTrue(registry.kind("Literal").orElseThrow().property("value").orElseThrow().required());
    }

    @Test
    void readsThePilotWithItsLegacyCodes() {
        MetamodelRegistry registry = MetamodelRegistry.of(EntityRenderer.class, SortField.class);
        KindDescriptor renderer = registry.kind("EntityRenderer").orElseThrow();
        assertEquals("EntityRendererSearchField", renderer.property("searchFields").orElseThrow().typeCode());
        assertTrue(renderer.property("entityType").orElseThrow().enumValued(), "a value set is stored in enum_value");
        RelationDescriptor sortFields = renderer.relation("sortFields").orElseThrow();
        assertEquals("EntityRendererSortField", sortFields.typeCode());
        PropertyDescriptor direction = registry.kind("SortField").orElseThrow().property("direction").orElseThrow();
        assertEquals("SortDirection", direction.typeCode());
        assertEquals(SortDirection.class, direction.valueType());
        assertEquals("EntityRendererSortFieldDirection", direction.typeCodeUnder(sortFields.propertyPrefix()));

        // legacy placement of the type rows (P68 A), as in AppConfigTypeSeeder.seedTypes()
        assertEquals("AppConfig", renderer.legacyParent());
        assertEquals("entityRenderers", renderer.fieldName());
        assertTrue(renderer.collection());
        KindDescriptor sortField = registry.kind("SortField").orElseThrow();
        assertEquals("EntityProvider", sortField.legacyParent());
        assertEquals("sortFields", sortField.fieldName());
        assertTrue(sortField.collection());
    }

    @Test
    void newKindsHaveNoLegacyPlaceAndTheKindsCannotBeChanged() {
        MetamodelRegistry registry = MetamodelRegistry.of(Group.class, Literal.class, Text.class);
        KindDescriptor group = registry.kind("Group").orElseThrow();
        assertNull(group.legacyParent());
        assertNull(group.fieldName());
        assertFalse(group.collection());
        assertThrows(UnsupportedOperationException.class, () -> registry.kinds().clear());
    }

    // ---- broken kinds ----

    public static class NotAKind {}

    @ConfigKind("Group")
    public static class SecondGroup {}

    @ConfigKind("NoCtor")
    public static class NoCtor {
        public NoCtor(String x) {}
    }

    @ConfigKind("BadType")
    public static class BadType {
        @ConfigProperty LocalDate when;
    }

    @ConfigKind("BadDefault")
    public static class BadDefault {
        @ConfigProperty(defaultValue = "many") Integer count;
    }

    @ConfigKind("CodeTwice")
    public static class CodeTwice {
        @ConfigProperty(typeCode = "Text") String text;
    }

    @ConfigKind("MissingChild")
    public static class MissingChild {
        @ConfigChildren List<Text> texts;
    }

    @ConfigKind("ChildrenNotList")
    public static class ChildrenNotList {
        @ConfigChildren Text text;
    }

    @ConfigKind("PrefixWithoutCode")
    public static class PrefixWithoutCode {
        @ConfigChildren(propertyPrefix = "Old") List<Text> texts;
    }

    @ConfigKind("Ambiguous")
    public static class Ambiguous {
        @ConfigChildren List<Text> first;
        @ConfigChild Text second;
    }

    @ConfigKind("LegacyTwoKinds")
    public static class LegacyTwoKinds {
        @ConfigChildren(allowed = Piece.class, typeCode = "OldPiece") List<Piece> pieces;
    }

    @ConfigKind("PrefixClash")
    public static class PrefixClash {
        @ConfigChildren(typeCode = "PrefixClashText", propertyPrefix = "Literal") List<Text> texts;
    }

    @ConfigKind("SetOnNumber")
    public static class SetOnNumber {
        @ConfigProperty(valueSet = "entityType") Long id;
    }

    @ConfigKind("BadBoolean")
    public static class BadBoolean {
        @ConfigProperty(defaultValue = "maybe") Boolean on;
    }

    @ConfigKind("YesBoolean")
    public static class YesBoolean {
        @ConfigProperty(defaultValue = "yes") Boolean on;
    }

    @ConfigKind("BadEnumDefault")
    public static class BadEnumDefault {
        @ConfigProperty(defaultValue = "SIDEWAYS") SortDirection direction;
    }

    @ConfigKind("Hidden")
    static class Hidden {}

    @ConfigKind("HiddenCtor")
    public static class HiddenCtor {
        HiddenCtor() {}
    }

    @Test
    void refusesBrokenDescriptions() {
        assertRefused("not annotated with @ConfigKind", NotAKind.class);
        assertRefused("Kind code 'Group' is used by two classes", Group.class, SecondGroup.class, Literal.class, Text.class);
        assertRefused("NoCtor: a kind needs a public no-argument constructor", NoCtor.class);
        assertRefused("BadType.when: a property value cannot be a java.time.LocalDate", BadType.class);
        assertRefused("BadDefault.count: default 'many' is not a Integer value", BadDefault.class);
        assertRefused("Type code 'Text' is used twice", CodeTwice.class, Text.class);
        assertRefused("MissingChild.texts: allowed " + Text.class.getName() + " is not a registered kind", MissingChild.class);
        assertRefused("ChildrenNotList.text: @ConfigChildren needs a List field", ChildrenNotList.class, Text.class);
        assertRefused("PrefixWithoutCode.texts: propertyPrefix needs a legacy typeCode", PrefixWithoutCode.class, Text.class);
        assertRefused("kind Text is allowed in two relations, first and second", Ambiguous.class, Text.class);
        assertRefused("LegacyTwoKinds.pieces: a legacy typeCode needs exactly one allowed kind",
                LegacyTwoKinds.class, Literal.class, Text.class);
        assertRefused("Type code 'LiteralWords' is used twice", PrefixClash.class, Text.class, LiteralWithWords.class);
        assertRefused("SetOnNumber.id: a value set needs a String property", SetOnNumber.class);
        assertRefused("BadBoolean.on: default 'maybe' is not a Boolean value", BadBoolean.class);
        assertRefused("YesBoolean.on: default 'yes' is not a Boolean value", YesBoolean.class);
        assertRefused("BadEnumDefault.direction: default 'SIDEWAYS' is not a SortDirection value", BadEnumDefault.class);
        assertRefused(Hidden.class.getName() + ": a kind class must be public", Hidden.class);
        assertRefused(HiddenCtor.class.getName() + ": the no-argument constructor of a kind must be public",
                HiddenCtor.class);
    }

    /**
     * A relation whose only allowed entry is a marker no registered kind
     * implements yet is left out (the EntityRenderer's children before the
     * piece kinds, renderables.md step 1a); a concrete class stays refused.
     */
    @Test
    void aMarkerWithoutRegisteredKindsLeavesTheRelationOut() {
        KindDescriptor alone = MetamodelRegistry.of(Group.class).kind("Group").orElseThrow();
        assertTrue(alone.relation("children").isEmpty(), alone.relations().toString());
        assertEquals(List.of(), alone.relations());

        KindDescriptor withLiteral = MetamodelRegistry.of(Group.class, Literal.class).kind("Group").orElseThrow();
        assertEquals(List.of("Literal"), withLiteral.relation("children").orElseThrow().allowedKinds());
    }

    @ConfigKind("Literal")
    public static class LiteralWithWords {
        @ConfigProperty String words;
    }

    @Test
    void theLoaderRefusesAnUnknownValueSet() {
        MetamodelRegistry registry = MetamodelRegistry.of(EntityRenderer.class, SortField.class);
        MetamodelException e = assertThrows(MetamodelException.class,
                () -> new ConfigTreeLoader(registry, java.util.Map.of()));
        assertTrue(e.getMessage().contains("unknown value set 'entityType'"), e.getMessage());
    }

    private static void assertRefused(String expected, Class<?>... classes) {
        MetamodelException e = assertThrows(MetamodelException.class, () -> MetamodelRegistry.of(classes));
        assertTrue(e.getMessage().contains(expected), "expected '" + expected + "' in: " + e.getMessage());
    }
}

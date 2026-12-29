package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.PropertyDescriptor;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The write path by descriptor (renderables.md phase 1a-0b, metamodel.md MM6,
 * parley P70 A) without a database: which rows fit their parent (the
 * registry first, then the type rows) and which values are defaults (not
 * stored). The writing itself is tested in the demo
 * ({@code sciens.cyrodracs.appconfig.WriteByDescriptorTest} in {@code cyrodracs_demo}).
 */
class WriteByDescriptorTest {

    private final MetamodelRegistry registry = MetamodelConfiguration.frameworkRegistry();

    @Test
    void theRegistryAllowsPiecesPropertiesAndRulesBelowTheirKinds() {
        assertTrue(registry.allowsChild("EntityRenderer", "Field"));
        assertTrue(registry.allowsChild("EntityRenderer", "OptionalGroup"));
        assertTrue(registry.allowsChild("OptionalGroup", "Literal"));
        assertTrue(registry.allowsChild("Field", "FieldPath"));
        assertTrue(registry.allowsChild("Field", "VisibilityRule"));
        assertTrue(registry.allowsChild("VisibilityRule", "VisibilityRuleNegate"));
        assertTrue(registry.allowsChild("EntityRenderer", "EntityRendererSortField"), "legacy relation by its type code");
        assertTrue(registry.allowsChild("EntityRendererSortField", "EntityRendererSortFieldDirection"), "prefixed property");
        assertFalse(registry.allowsChild("EntityRenderer", "SortField"), "the kind's own code is not the relation's");
        assertFalse(registry.allowsChild("Field", "Literal"), "a leaf has no children");
        assertFalse(registry.allowsChild("OptionalGroup", "EntityRenderer"));
        assertFalse(registry.allowsChild("DataForm", "DataFormElement"), "an Input belongs into the content slot (V0073)");
        assertTrue(registry.allowsChild("FormContent", "DataFormElement"));
        assertTrue(registry.allowsChild("FormContent", "Table"));
        assertTrue(registry.allowsChild("DataForm", "FormContent"));
    }

    @Test
    void fitsParentAsksTheRegistryFirstThenTheTypeRows() {
        AppConfigTypeEntity renderer = type(1, "EntityRenderer", null);
        AppConfigTypeEntity field = type(2, "Field", null);
        AppConfigTypeEntity dataForm = type(3, "DataForm", null);
        AppConfigTypeEntity element = type(4, "DataFormElement", dataForm);
        assertTrue(AppConfigMutationService.fitsParent(field, renderer, c -> false, registry));
        assertFalse(AppConfigMutationService.fitsParent(field, renderer, c -> false, null),
                "a piece has no parent type row");
        assertFalse(AppConfigMutationService.fitsParent(field, dataForm, c -> false, registry));
        assertTrue(AppConfigMutationService.fitsParent(element, dataForm, c -> false, registry), "old types by type rows");
        // since phase 3-6 an Input is a piece (a form's Group or Box holds it); the checker
        // (FIELD_OUTSIDE_CONTENT) and the tree editor's structure rule keep it out of renderers
        assertTrue(AppConfigMutationService.fitsParent(element, renderer, c -> false, registry));
    }

    @Test
    void defaultsAreRecognisedByType() {
        PropertyDescriptor negate = registry.property("VisibilityRule", "VisibilityRuleNegate").orElseThrow();
        assertTrue(AppConfigMutationService.holdsDefault(negate, new ChildValue("VisibilityRuleNegate", "false", null)));
        assertTrue(AppConfigMutationService.holdsDefault(negate, new ChildValue("VisibilityRuleNegate", " FALSE ", null)));
        assertFalse(AppConfigMutationService.holdsDefault(negate, new ChildValue("VisibilityRuleNegate", "true", null)));
        PropertyDescriptor separator = registry.property("Range", "RangeSeparator").orElseThrow();
        assertTrue(AppConfigMutationService.holdsDefault(separator, new ChildValue("RangeSeparator", separator.defaultValue(), null)));
        assertFalse(AppConfigMutationService.holdsDefault(separator, new ChildValue("RangeSeparator", "-", null)));
        PropertyDescriptor path = registry.property("Field", "FieldPath").orElseThrow();
        assertFalse(AppConfigMutationService.holdsDefault(path, new ChildValue("FieldPath", "city", null)), "no default");
        PropertyDescriptor format = registry.property("Field", "FieldFormat").orElseThrow();
        assertTrue(format.enumValued());
        assertEquals(format.defaultValue() != null, AppConfigMutationService.holdsDefault(format,
                new ChildValue("FieldFormat", format.defaultValue(), format.defaultValue())));
        assertTrue(registry.property("EntityRenderer", "EntityRendererSearchField").orElseThrow().multiValued());
        assertTrue(registry.property("ViewNode", "ViewNodeLabel").isEmpty(), "an old type: no descriptor");
    }

    @Test
    void aRendererHasATreeWhenOneOfItsRowsIsAPiece() {
        assertTrue(AppConfigMutationService.hasTree(registry,
                java.util.List.of("EntityRendererTemplate", "Field")));
        assertTrue(AppConfigMutationService.hasTree(registry, java.util.List.of("OptionalGroup")));
        assertFalse(AppConfigMutationService.hasTree(registry,
                java.util.List.of("EntityRendererTemplate", "EntityRendererEntityType", "EntityRendererSearchField",
                        "EntityRendererSortField")), "a new renderer: only properties");
        assertFalse(AppConfigMutationService.hasTree(registry, java.util.List.of()));
        assertFalse(AppConfigMutationService.hasTree(null, java.util.List.of("Field")), "no registry: no tree");
    }

    private static AppConfigTypeEntity type(long id, String code, AppConfigTypeEntity parent) {
        AppConfigTypeEntity t = new AppConfigTypeEntity();
        ReflectionTestUtils.setField(t, "id", id);
        t.setCode(code);
        t.setParentType(parent);
        return t;
    }
}

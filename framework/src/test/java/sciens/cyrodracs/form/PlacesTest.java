package sciens.cyrodracs.form;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Group;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a place holds, read from the kind descriptions (formDesigner.md DS3.8; phase D2a, item a2). */
class PlacesTest {

    @Test
    void everyPlaceSaysWhatItHolds() {
        assertEquals(Holds.FIELDS, Places.holds("FormContent"));
        assertEquals(Holds.FIELDS, Places.holds("GroupContent"));
        assertEquals(Holds.FIELDS, Places.holds("Box"));
        assertEquals(Holds.FIELDS, Places.holds("TabContent"));
        assertEquals(Holds.FIELDS, Places.holds("StepContent"));
        assertEquals(Holds.TABS, Places.holds("Tabs"));
        assertEquals(Holds.STEPS, Places.holds("Wizard"));
        assertEquals(Holds.ACTIONS, Places.holds("TableActions"));
        assertEquals(List.of("ADD"), Places.actionTypes("TableActions"));
        assertEquals(List.of("EDIT", "DELETE"), Places.actionTypes("TableRowActions"));
        for (String display : List.of("FormTitle", "GroupTitle", "AlertTitle", "AlertContent", "TableTitle",
                "TableEmpty", "TableFooter", "EntityRenderer", "EachEmpty")) {
            assertEquals(Holds.DISPLAY, Places.holds(display), display);
        }
        assertEquals(Holds.NONE, Places.holds("Group"));
        assertEquals(Holds.NONE, Places.holds("NoSuchKind"));
        assertTrue(Places.isFieldPlace("GroupContent"));
        assertFalse(Places.isFieldPlace("TableFooter"));
        assertTrue(Places.isSlot("TableActions"));
        assertFalse(Places.isSlot("Box"));
    }

    @Test
    void aContainerHoldsThroughItsContentSlot() {
        assertEquals(Holds.FIELDS, Places.holdsInside(new Group()));
        assertEquals(Holds.FIELDS, Places.holdsInside(new Box()));
        assertEquals(Holds.FIELDS, Places.holdsInside(new Tab()));
        assertEquals(Holds.TABS, Places.holdsInside(new Tabs()));
        assertEquals(Holds.STEPS, Places.holdsInside(new Wizard()));
    }

    @Test
    void theDescriptionsOfTheRegistryCarryTheSameValues() {
        var registry = MetamodelConfiguration.frameworkRegistry();
        var groupContent = registry.kind("GroupContent").orElseThrow().relation("children").orElseThrow();
        assertEquals(Holds.FIELDS, groupContent.holds());
        var rowActions = registry.kind("TableRowActions").orElseThrow().relation("children").orElseThrow();
        assertEquals(Holds.ACTIONS, rowActions.holds());
        assertEquals(List.of("EDIT", "DELETE"), rowActions.actionTypes());
        assertEquals(Holds.TABS, registry.kind("Tabs").orElseThrow().relation("children").orElseThrow().holds());
        assertTrue(registry.kind("Table").orElseThrow().properties().stream()
                .anyMatch(p -> p.name().equals("dataFormRef") && p.askOnAdd()));
    }
}

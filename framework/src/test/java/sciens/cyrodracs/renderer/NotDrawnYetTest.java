package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code NOT_DRAWN_YET} (renderables.md RN15.3, parley P109 A; phase 3-0):
 * after V0072 all 24 kinds of steps 1b and 2 can be stored and checked, but
 * no place draws them yet; the checker warns on every stored node of such a
 * kind, one set per context next to {@code FRAMEWORK_KINDS}.
 */
class NotDrawnYetTest {

    @Test
    void listCellsAndSelectsDrawEveryKindSinceTheSwitch() {
        // phase 1b-8 (renderables.md RN15.3): the places draw the trees
        assertEquals(Set.of(), MetamodelConfiguration.NOT_DRAWN_IN_CELL);
        assertEquals(Set.of(), MetamodelConfiguration.NOT_DRAWN_IN_SELECT);
        List<Class<?>> kinds = new ArrayList<>(MetamodelConfiguration.STEP_1B_KINDS);
        kinds.addAll(MetamodelConfiguration.STEP_2_KINDS);
        assertEquals(24, kinds.size());
        kinds.remove(FormLayout.class);
        assertEquals(List.copyOf(kinds), List.copyOf(MetamodelConfiguration.NOT_DRAWN_IN_FORM),
                "a form draws its FormLayout (the content slot's default), Inputs and Tables");
        assertTrue(MetamodelConfiguration.FRAMEWORK_KINDS.containsAll(MetamodelConfiguration.NOT_DRAWN_IN_FORM));
    }

    @Test
    void aRendererTreeIsDrawnByTheListsAndSelects() {
        Badge badge = new Badge();
        badge.setId(11L);
        badge.setCode("kindBadge");
        badge.setWords("x");
        HBoxLayout layout = new HBoxLayout();
        layout.setId(12L);
        layout.setCode("box_layout");
        Text text = new Text();
        text.setId(13L);
        text.setCode("name");
        Box box = new Box();
        box.setId(10L);
        box.setCode("box");
        box.setLayout(layout);
        box.setChildren(new ArrayList<>(List.of(badge, text)));
        Literal literal = new Literal();
        literal.setId(14L);
        literal.setCode("lit");
        EntityRenderer r = new EntityRenderer();
        r.setCode("contactCard");
        r.setChildren(new ArrayList<>(List.of(box, literal)));

        assertEquals(List.of(), RendererChecks.notDrawnYet(r),
                "since phase 1b-8 a list cell and a select draw the Box, its layout and the Badge");
    }

    @Test
    void aRendererOfStepOneAKindsHasNoIssue() {
        Literal literal = new Literal();
        literal.setCode("lit");
        EntityRenderer r = new EntityRenderer();
        r.setCode("plain");
        r.setChildren(new ArrayList<>(List.of(literal)));
        assertEquals(List.of(), RendererChecks.notDrawnYet(r));
    }
}

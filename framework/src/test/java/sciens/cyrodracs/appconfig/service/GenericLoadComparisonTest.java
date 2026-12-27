package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The comparison behind {@code genericLoadDifferences()} (metamodel.md MM9) sees differences. */
class GenericLoadComparisonTest {

    @Test
    void equalRenderersHaveNoDifference() {
        List<String> out = new ArrayList<>();
        AppConfigTreeBuilder.compareFields(renderer(), renderer(), "r", out);
        assertEquals(List.of(), out);
    }

    @Test
    void aNodeIdOrASortFieldDifferenceIsReported() {
        EntityRenderer other = renderer();
        other.setTemplateNodeId(99L);
        other.getSortFields().get(0).setDirection(SortDirection.DESC);
        List<String> out = new ArrayList<>();
        AppConfigTreeBuilder.compareFields(renderer(), other, "r", out);
        assertEquals(2, out.size(), out.toString());
        assertTrue(out.get(0).startsWith("r.templateNodeId"), out.toString());
        assertTrue(out.get(1).startsWith("r.sortFields[0].direction"), out.toString());
    }

    private static EntityRenderer renderer() {
        EntityRenderer r = new EntityRenderer();
        r.setCode("eventCaption");
        r.setTemplate("{{year}}");
        r.setTemplateNodeId(1L);
        SortField s = new SortField();
        s.setField("year");
        s.setDirection(SortDirection.ASC);
        r.getSortFields().add(s);
        return r;
    }
}

package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;

import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.metamodel.ConfigRows;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.ValueSet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    @Test
    void aDifferenceInsideASingleKindValueIsFoundByRecursion() {
        // compareFields recurses into any registered kind, not only list elements
        SortField a = renderer().getSortFields().get(0);
        SortField b = renderer().getSortFields().get(0);
        b.setFieldNodeId(7L);
        List<String> out = new ArrayList<>();
        AppConfigTreeBuilder.compareFields(a, b, "s", out);
        assertEquals(List.of("s.fieldNodeId: null vs 7"), out);
    }

    @Test
    void theSideMapIsComparedWithTheExpectedNodeIdsAndValueCounts() {
        // a generic load of the same renderer, so its side map is real
        EntityRenderer expected = renderer();
        expected.getSearchFields().add("year");
        expected.setId(1L);
        MetamodelRegistry registry = MetamodelRegistry.of(EntityRenderer.class, SortField.class);
        ValueSet anything = new ValueSet() {
            @Override public boolean contains(String value) { return true; }
            @Override public String issueCode() { return "X"; }
            @Override public String describe() { return "x"; }
        };
        ConfigTreeLoader loader = new ConfigTreeLoader(registry, Map.of("entityType", anything));
        Map<Long, AppConfigObjectEntity> rows = new LinkedHashMap<>();
        AppConfigObjectEntity root = row(rows, 1, null, "EntityRenderer", "eventCaption");
        row(rows, 2, 1L, "EntityRendererTemplate", "{{year}}");
        row(rows, 3, 1L, "EntityRendererSearchField", "year");
        row(rows, 4, 1L, "EntityRendererSortField", null);
        row(rows, 5, 4L, "EntityRendererSortFieldField", "year");
        AppConfigObjectEntity dir = row(rows, 6, 4L, "EntityRendererSortFieldDirection", "d");
        dir.setEnumValue("ASC");
        ConfigRows source = new ConfigRows() {
            @Override public List<AppConfigObjectEntity> childrenOf(Long parentId) {
                return rows.values().stream().filter(r -> parentId.equals(r.getParentObjectId())).toList();
            }
            @Override public String typeOf(AppConfigObjectEntity r) { return r.getType().getCode(); }
        };
        LoadedTree<EntityRenderer> loaded = loader.load(EntityRenderer.class, root, source);
        // the expected object (as the builder would give it) with the builder's node ids
        expected.setTemplateNodeId(2L);
        expected.getSortFields().get(0).setId(4L);
        expected.getSortFields().get(0).setFieldNodeId(5L);
        expected.getSortFields().get(0).setDirectionNodeId(6L);

        List<String> out = new ArrayList<>();
        AppConfigTreeBuilder.compareFields(expected, loaded.root(), loaded.nodeIds(), "r", out);
        assertEquals(List.of(), out);

        // a side map that disagrees with the object it describes is reported
        loaded.root().getSearchFields().add("extra");
        expected.getSearchFields().add("extra");
        expected.setTemplateNodeId(9L);
        loaded.root().setTemplateNodeId(9L);
        out.clear();
        AppConfigTreeBuilder.compareFields(expected, loaded.root(), loaded.nodeIds(), "r", out);
        assertEquals(List.of("r side map template: 9 vs 2", "r side map searchFields: 2 values vs 1 node ids"), out);
    }

    private static AppConfigObjectEntity row(Map<Long, AppConfigObjectEntity> rows, long id, Long parent,
                                             String type, String code) {
        AppConfigObjectEntity row = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(row, "id", id);
        AppConfigTypeEntity t = new AppConfigTypeEntity();
        t.setCode(type);
        row.setType(t);
        row.setCode(code);
        if (parent != null) row.setParentObject(rows.get(parent));
        rows.put(id, row);
        return row;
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

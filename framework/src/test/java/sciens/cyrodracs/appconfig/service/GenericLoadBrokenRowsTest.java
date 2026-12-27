package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Broken renderer rows loaded both ways, hand-written builder and generic
 * loader (metamodel.md MM6, MM9), on rows in memory: where both must agree
 * they do; where the generic loader reports more on purpose (UNKNOWN_CHILD,
 * new compared with the builder, MM6) the difference is asserted explicitly.
 * DUPLICATE_CHILD and CONFIG_CYCLE cannot occur on the pilot (it has no single
 * child and no kind that holds itself); ConfigTreeLoaderTest covers them.
 */
class GenericLoadBrokenRowsTest {

    private final List<AppConfigObjectEntity> rows = new ArrayList<>();
    private final Map<Long, AppConfigObjectEntity> byId = new HashMap<>();
    private final Map<String, AppConfigTypeEntity> types = new HashMap<>();

    private final AppConfigTreeBuilder builder;

    GenericLoadBrokenRowsTest() {
        EntityTypeRegistry entityTypes = mock(EntityTypeRegistry.class);
        when(entityTypes.contains("contact")).thenReturn(true);
        when(entityTypes.modelPackage()).thenReturn("demo.model");
        builder = new AppConfigTreeBuilder(null, entityTypes);
    }

    @Test
    void brokenRowsLoadTheSameExceptForIssuesThatAreNewOnPurpose() {
        add(1, null, "AppConfig", "default", null);

        add(10, 1L, "EntityRenderer", "unknownType", null);
        add(11, 10L, "EntityRendererEntityType", "unknownType_entityType", "NO_SUCH");
        add(12, 10L, "EntityRendererTemplate", "{{name}}", null);

        add(20, 1L, "EntityRenderer", "nullEnum", null);
        add(21, 20L, "EntityRendererEntityType", "nullEnum_entityType", null);
        add(22, 20L, "EntityRendererSortField", "s", null);
        add(23, 22L, "EntityRendererSortFieldDirection", "s_dir", null);

        add(30, 1L, "EntityRenderer", "twoTemplates", null);
        add(31, 30L, "EntityRendererEntityType", "twoTemplates_entityType", "contact");
        add(32, 30L, "EntityRendererTemplate", "{{first}}", null);
        add(33, 30L, "EntityRendererTemplate", "{{second}}", null);

        add(40, 1L, "EntityRenderer", "stray", null);
        add(41, 40L, "Nonsense", "n", null);
        add(42, 40L, "SortField", "providerCode", null);
        add(43, 40L, "EntityRendererSortField", "s", null);
        add(44, 43L, "EntityRendererSortFieldField", "name", null);
        add(45, 43L, "Other", "o", null);

        add(50, 1L, "EntityRenderer", "typeless", null);
        add(51, 50L, null, "noType", null);
        add(52, 50L, "EntityRendererSearchField", "name", null);

        add(60, 1L, "EntityRenderer", "duplicateSortCodes", null);
        add(61, 60L, "EntityRendererSortField", "byName", null);
        add(62, 61L, "EntityRendererSortFieldField", "name", null);
        add(63, 60L, "EntityRendererSortField", "byName", null);
        add(64, 63L, "EntityRendererSortFieldField", "city", null);
        add(65, 63L, "EntityRendererSortFieldDirection", "d", "DESC");

        List<AppConfigTreeBuilder.RendererLoads> loads = builder.loadEntityRenderersBothWays(rows);
        assertEquals(6, loads.size());

        // the one difference, on purpose: stray rows are UNKNOWN_CHILD in the generic loader, silent in the builder
        List<ConfigIssue> strayIssues = List.of(
                ConfigIssue.warning("UNKNOWN_CHILD", 41L,
                        "Row 41 ('n', Nonsense) is neither a property nor a child of EntityRenderer 'stray'; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 42L,
                        "Row 42 ('providerCode', SortField) is neither a property nor a child of EntityRenderer 'stray'; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 45L,
                        "Row 45 ('o', Other) is neither a property nor a child of SortField 's'; ignored"));
        assertEquals(List.of("renderer stray: issues [] vs " + strayIssues),
                AppConfigTreeBuilder.differences(loads));

        // what both report alike
        assertEquals(List.of(ConfigIssue.warning("UNKNOWN_ENTITY_TYPE", 11L,
                "Row 11 (EntityRendererEntityType): 'NO_SUCH' is not an entity type of demo.model; ignored")),
                loads.get(0).genericIssues());
        assertEquals(loads.get(0).handWrittenIssues(), loads.get(0).genericIssues());
        assertNull(loads.get(0).generic().getEntityType());
        assertEquals(11L, loads.get(0).generic().getEntityTypeNodeId(), "the bad row stays reachable");

        assertNull(loads.get(1).generic().getEntityTypeNodeId(), "a NULL enum_value is no row");
        assertNull(loads.get(1).generic().getSortFields().get(0).getDirectionNodeId());
        assertEquals(List.of(), loads.get(1).genericIssues());

        assertEquals("{{second}}", loads.get(2).generic().getTemplate(), "the last row wins");
        assertEquals(33L, loads.get(2).generic().getTemplateNodeId());

        assertEquals(List.of(ConfigIssue.warning("MISSING_TYPE", 51L, "Row 51 ('noType') has no type; ignored")),
                loads.get(4).genericIssues());
        assertEquals(loads.get(4).handWrittenIssues(), loads.get(4).genericIssues());

        assertEquals(2, loads.get(5).generic().getSortFields().size(), "duplicate sort-field codes: both kept, like the builder");
        assertEquals(List.of(), loads.get(5).genericIssues());
    }

    private void add(long id, Long parent, String typeCode, String code, String enumValue) {
        AppConfigObjectEntity row = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(row, "id", id);
        if (typeCode != null) {
            row.setType(types.computeIfAbsent(typeCode, c -> {
                AppConfigTypeEntity t = new AppConfigTypeEntity();
                t.setCode(c);
                return t;
            }));
        }
        row.setCode(code);
        row.setEnumValue(enumValue);
        if (parent != null) row.setParentObject(byId.get(parent));
        byId.put(id, row);
        rows.add(row);
    }
}

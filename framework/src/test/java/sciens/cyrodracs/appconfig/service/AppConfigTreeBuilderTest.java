package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigRows;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.ValueSet;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppConfigTreeBuilderTest {

    @Mock
    AppConfigObjectRepository objectRepo;

    @Mock
    EntityTypeRegistry entityTypes;

    AppConfigTreeBuilder builder;

    // Type entities
    AppConfigTypeEntity appConfigType;
    AppConfigTypeEntity dataFormType;
    AppConfigTypeEntity dataFormElementType;
    AppConfigTypeEntity dataFormElementEnumType;

    @BeforeEach
    void setUpTypes() {
        builder = new AppConfigTreeBuilder(objectRepo, entityTypes, MetamodelConfiguration.frameworkRegistry());
        appConfigType         = typeEntity(1L, "AppConfig");
        dataFormType          = typeEntity(2L, "DataForm");
        dataFormElementType   = typeEntity(3L, "DataFormElement");
        dataFormElementEnumType = typeEntity(4L, "DataFormElementType");
    }

    @Test
    void returnsNullWhenNoObjectsExist() {
        when(objectRepo.findAll(any(Sort.class))).thenReturn(List.of());
        assertNull(builder.buildTree());
    }

    @Test
    void returnsRootWithNoDataFormsWhenOnlyRootExists() {
        AppConfigObjectEntity root = objectEntity(1L, appConfigType, "default", null);
        when(objectRepo.findAll(any(Sort.class))).thenReturn(List.of(root));

        AppConfig config = builder.buildTree();

        assertNotNull(config);
        assertEquals(1L, config.getId());
        assertEquals("default", config.getCode());
        assertTrue(config.getDataForms().isEmpty());
    }

    @Test
    void buildsFullTreeWithDataFormsAndElements() {
        // Root
        AppConfigObjectEntity root = objectEntity(1L, appConfigType, "default", null);

        // DataForms
        AppConfigObjectEntity form1 = objectEntity(2L, dataFormType, "userRegistration", root);
        AppConfigObjectEntity form2 = objectEntity(3L, dataFormType, "productSearch", root);

        // Elements under form1
        AppConfigObjectEntity elem1 = objectEntity(4L, dataFormElementType, "firstName", form1);
        AppConfigObjectEntity elem1Type = enumTypeEntity(5L, dataFormElementEnumType, "firstName_type", elem1, "INPUT_STRING");
        AppConfigObjectEntity elem2 = objectEntity(6L, dataFormElementType, "lastName", form1);
        AppConfigObjectEntity elem2Type = enumTypeEntity(7L, dataFormElementEnumType, "lastName_type", elem2, "INPUT_STRING");

        // Elements under form2
        AppConfigObjectEntity elem3 = objectEntity(8L, dataFormElementType, "keyword", form2);
        AppConfigObjectEntity elem3Type = enumTypeEntity(9L, dataFormElementEnumType, "keyword_type", elem3, "INPUT_STRING");

        when(objectRepo.findAll(any(Sort.class))).thenReturn(
                List.of(root, form1, form2, elem1, elem1Type, elem2, elem2Type, elem3, elem3Type));

        AppConfig config = builder.buildTree();

        assertNotNull(config);
        assertEquals("default", config.getCode());
        assertEquals(2, config.getDataForms().size());

        var userReg = config.getDataForms().get("userRegistration");
        assertNotNull(userReg);
        assertEquals(2L, userReg.getId());
        assertEquals(2, userReg.getElements().size());

        var firstName = userReg.getElements().get("firstName");
        assertNotNull(firstName);
        assertEquals(4L, firstName.getId());
        assertEquals(DataFormElementType.INPUT_STRING, firstName.getType());

        var lastName = userReg.getElements().get("lastName");
        assertNotNull(lastName);
        assertEquals(DataFormElementType.INPUT_STRING, lastName.getType());

        var productSearch = config.getDataForms().get("productSearch");
        assertNotNull(productSearch);
        assertEquals(1, productSearch.getElements().size());
        assertNotNull(productSearch.getElements().get("keyword"));
    }

    @Test
    void elementWithNoEnumChildHasNullType() {
        AppConfigObjectEntity root = objectEntity(1L, appConfigType, "default", null);
        AppConfigObjectEntity form = objectEntity(2L, dataFormType, "myForm", root);
        AppConfigObjectEntity elem = objectEntity(3L, dataFormElementType, "field1", form);
        // No DataFormElementType child added

        when(objectRepo.findAll(any(Sort.class))).thenReturn(List.of(root, form, elem));

        AppConfig config = builder.buildTree();
        assertNull(config.getDataForms().get("myForm").getElements().get("field1").getType());
    }

    // ---- visibility rules: hand-written for form elements, read alike by the generic loader ----

    /**
     * A form element's rule is still built by hand (phase 1a-2 leaves the form
     * path unchanged); the generic loader reads the same rows into an equal
     * rule (renderables.md RN3.1: the builder and the loader read it alike).
     */
    @Test
    void aFormElementsRuleIsReadAsTheGenericLoaderReadsIt() {
        Rows r = new Rows();
        r.add(1, null, "AppConfig", "default", null);
        r.add(2, 1L, "DataForm", "contactForm", null);
        r.add(3, 2L, "DataFormElement", "company", null);
        r.add(4, 3L, "DataFormElementType", "company_type", "INPUT_STRING");
        r.add(5, 3L, "VisibilityRule", "company_visibility", null);
        r.add(6, 5L, "VisibilityExpressionRef", "isOrganisation", null);
        when(objectRepo.findAll(any(Sort.class))).thenReturn(r.rows);

        AppConfigTreeBuilder.BuildResult result = builder.build();
        assertEquals(List.of(), result.issues());
        VisibilityRule built = result.config().getDataForms().get("contactForm").getElements().get("company")
                .getVisibilityRule();
        assertEquals(List.of(5L, "company_visibility", "isOrganisation", 6L),
                List.of(built.getId(), built.getCode(), built.getExpressionRef(), built.getExpressionRefNodeId()));
        assertNull(built.getPath());

        ConfigRows rows = new ConfigRows() {
            @Override public List<AppConfigObjectEntity> childrenOf(Long parentId) {
                return r.rows.stream().filter(x -> parentId.equals(x.getParentObjectId())).toList();
            }
            @Override public String typeOf(AppConfigObjectEntity row) {
                return row.getType() == null ? null : row.getType().getCode();
            }
        };
        AppConfigObjectEntity ruleRow = r.rows.stream().filter(x -> x.getId() == 5L).findFirst().orElseThrow();
        LoadedTree<VisibilityRule> loaded = new ConfigTreeLoader(MetamodelConfiguration.frameworkRegistry(),
                Map.of("entityType", new ValueSet() {
                    @Override public boolean contains(String value) { return false; }
                    @Override public String issueCode() { return "UNKNOWN_ENTITY_TYPE"; }
                    @Override public String describe() { return "an entity type"; }
                })).load(VisibilityRule.class, ruleRow, rows);
        assertEquals(List.of(), loaded.issues());
        VisibilityRule generic = loaded.root();
        assertEquals(List.of(built.getId(), built.getCode(), built.getExpressionRef(), built.getExpressionRefNodeId()),
                List.of(generic.getId(), generic.getCode(), generic.getExpressionRef(), generic.getExpressionRefNodeId()));
        assertNull(generic.getPath());
    }

    // ---- renderers: loaded by the generic loader (metamodel.md MM6, MM9; S0-2) ----

    @Test
    void loadsARendererWithItsNodeIds() {
        when(entityTypes.contains("contact")).thenReturn(true);
        Rows r = new Rows();
        r.add(1, null, "AppConfig", "default", null);
        r.add(10, 1L, "EntityRenderer", "contactCaption", null);
        r.add(11, 10L, "EntityRendererEntityType", "contactCaption_entityType", "contact");
        r.add(12, 10L, "EntityRendererTemplate", "{{name}}", null);
        r.add(13, 10L, "EntityRendererSearchField", "name", null);
        r.add(14, 10L, "EntityRendererSearchField", "city", null);
        r.add(15, 10L, "EntityRendererSortField", "byName", null);
        r.add(16, 15L, "EntityRendererSortFieldField", "name", null);
        r.add(17, 15L, "EntityRendererSortFieldDirection", "byName_dir", "DESC");
        when(objectRepo.findAll(any(Sort.class))).thenReturn(r.rows);

        AppConfigTreeBuilder.BuildResult result = builder.build();

        assertEquals(List.of(), result.issues());
        EntityRenderer renderer = result.config().getEntityRenderers().get("contactCaption");
        assertEquals(10L, renderer.getId());
        assertEquals("contact", renderer.getEntityType());
        assertEquals(11L, renderer.getEntityTypeNodeId());
        assertEquals("{{name}}", renderer.getTemplate());
        assertEquals(12L, renderer.getTemplateNodeId());
        assertEquals(List.of("name", "city"), renderer.getSearchFields());
        assertEquals(1, renderer.getSortFields().size());
        var sort = renderer.getSortFields().get(0);
        assertEquals(15L, sort.getId());
        assertEquals("byName", sort.getCode());
        assertEquals("name", sort.getField());
        assertEquals(16L, sort.getFieldNodeId());
        assertEquals(SortDirection.DESC, sort.getDirection());
        assertEquals(17L, sort.getDirectionNodeId());
    }

    /**
     * Broken renderer rows (formerly loaded both ways in GenericLoadBrokenRowsTest):
     * build() reports what the hand-written builder reported, plus UNKNOWN_CHILD
     * for stray rows, new on purpose (MM6). DUPLICATE_CHILD and CONFIG_CYCLE
     * cannot occur on the pilot; ConfigTreeLoaderTest covers them.
     */
    @Test
    void reportsBrokenRendererRows() {
        when(entityTypes.contains("contact")).thenReturn(true);
        when(entityTypes.contains("NO_SUCH")).thenReturn(false);
        when(entityTypes.modelPackage()).thenReturn("demo.model");
        Rows r = new Rows();
        r.add(1, null, "AppConfig", "default", null);

        r.add(10, 1L, "EntityRenderer", "unknownType", null);
        r.add(11, 10L, "EntityRendererEntityType", "unknownType_entityType", "NO_SUCH");
        r.add(12, 10L, "EntityRendererTemplate", "{{name}}", null);

        r.add(20, 1L, "EntityRenderer", "nullEnum", null);
        r.add(21, 20L, "EntityRendererEntityType", "nullEnum_entityType", null);
        r.add(22, 20L, "EntityRendererSortField", "s", null);
        r.add(23, 22L, "EntityRendererSortFieldDirection", "s_dir", null);

        r.add(30, 1L, "EntityRenderer", "twoTemplates", null);
        r.add(31, 30L, "EntityRendererEntityType", "twoTemplates_entityType", "contact");
        r.add(32, 30L, "EntityRendererTemplate", "{{first}}", null);
        r.add(33, 30L, "EntityRendererTemplate", "{{second}}", null);

        r.add(40, 1L, "EntityRenderer", "stray", null);
        r.add(41, 40L, "Nonsense", "n", null);
        r.add(42, 40L, "SortField", "providerCode", null);
        r.add(43, 40L, "EntityRendererSortField", "s", null);
        r.add(44, 43L, "EntityRendererSortFieldField", "name", null);
        r.add(45, 43L, "Other", "o", null);

        r.add(50, 1L, "EntityRenderer", "typeless", null);
        r.add(51, 50L, null, "noType", null);
        r.add(52, 50L, "EntityRendererSearchField", "name", null);

        r.add(60, 1L, "EntityRenderer", "duplicateSortCodes", null);
        r.add(61, 60L, "EntityRendererSortField", "byName", null);
        r.add(62, 61L, "EntityRendererSortFieldField", "name", null);
        r.add(63, 60L, "EntityRendererSortField", "byName", null);
        r.add(64, 63L, "EntityRendererSortFieldField", "city", null);
        r.add(65, 63L, "EntityRendererSortFieldDirection", "d", "DESC");

        r.add(70, 1L, "EntityRenderer", "nullEnum", null);
        r.add(71, 70L, "EntityRendererTemplate", "{{later}}", null);
        when(objectRepo.findAll(any(Sort.class))).thenReturn(r.rows);

        AppConfigTreeBuilder.BuildResult result = builder.build();

        assertEquals(List.of(
                ConfigIssue.warning("UNKNOWN_ENTITY_TYPE", 11L,
                        "Row 11 (EntityRendererEntityType): 'NO_SUCH' is not an entity type of demo.model; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 41L,
                        "Row 41 ('n', Nonsense) is neither a property nor a child of EntityRenderer 'stray'; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 42L,
                        "Row 42 ('providerCode', SortField) is neither a property nor a child of EntityRenderer 'stray'; ignored"),
                ConfigIssue.warning("UNKNOWN_CHILD", 45L,
                        "Row 45 ('o', Other) is neither a property nor a child of SortField 's'; ignored"),
                ConfigIssue.warning("MISSING_TYPE", 51L, "Row 51 ('noType') has no type; ignored"),
                ConfigIssue.warning("DUPLICATE_CODE", 70L,
                        "Two renderers have the code 'nullEnum'; row 70 hides the earlier one")),
                result.issues());

        Map<String, EntityRenderer> renderers = result.config().getEntityRenderers();
        assertEquals(List.of("unknownType", "nullEnum", "twoTemplates", "stray", "typeless", "duplicateSortCodes"),
                new ArrayList<>(renderers.keySet()));

        EntityRenderer unknownType = renderers.get("unknownType");
        assertNull(unknownType.getEntityType());
        assertEquals(11L, unknownType.getEntityTypeNodeId(), "the bad row stays reachable");

        assertEquals("{{later}}", renderers.get("nullEnum").getTemplate(), "a duplicate code: the later one wins");

        assertEquals("{{second}}", renderers.get("twoTemplates").getTemplate(), "the last row wins");
        assertEquals(33L, renderers.get("twoTemplates").getTemplateNodeId());

        EntityRenderer stray = renderers.get("stray");
        assertEquals(1, stray.getSortFields().size());
        assertEquals("name", stray.getSortFields().get(0).getField());

        assertEquals(List.of("name"), renderers.get("typeless").getSearchFields());
        assertEquals(2, renderers.get("duplicateSortCodes").getSortFields().size(),
                "duplicate sort-field codes: both kept, like the old builder");
    }

    @Test
    void aNullEnumValueIsNoRow() {
        Rows r = new Rows();
        r.add(1, null, "AppConfig", "default", null);
        r.add(20, 1L, "EntityRenderer", "nullEnum", null);
        r.add(21, 20L, "EntityRendererEntityType", "nullEnum_entityType", null);
        r.add(22, 20L, "EntityRendererSortField", "s", null);
        r.add(23, 22L, "EntityRendererSortFieldDirection", "s_dir", null);
        when(objectRepo.findAll(any(Sort.class))).thenReturn(r.rows);

        AppConfigTreeBuilder.BuildResult result = builder.build();

        assertEquals(List.of(), result.issues());
        EntityRenderer renderer = result.config().getEntityRenderers().get("nullEnum");
        assertNull(renderer.getEntityTypeNodeId());
        assertNull(renderer.getSortFields().get(0).getDirectionNodeId());
    }

    /** Siblings by position, NULL last, then id, for every type (metamodel.md MM4, P67 A; phase 1a-0). */
    @Test
    void siblingsAreReadByPositionWithNullLastThenById() {
        AppConfigObjectEntity root = objectEntity(1L, appConfigType, "default", null);
        AppConfigObjectEntity form = objectEntity(2L, dataFormType, "f", root);
        AppConfigObjectEntity a = objectEntity(3L, dataFormElementType, "a", form);
        AppConfigObjectEntity b = objectEntity(4L, dataFormElementType, "b", form);
        AppConfigObjectEntity c = objectEntity(5L, dataFormElementType, "c", form);
        AppConfigObjectEntity d = objectEntity(6L, dataFormElementType, "d", form);
        b.setPosition(1);
        a.setPosition(2);
        // c and d: written by a script without a position, behind the positioned ones in id order
        when(objectRepo.findAll(any(Sort.class))).thenReturn(List.of(root, form, a, b, c, d));

        AppConfig config = builder.buildTree();

        assertEquals(List.of("b", "a", "c", "d"), new ArrayList<>(config.getDataForms().get("f").getElements().keySet()));
    }

    /** The path form on a form element is read, so the checker can refuse it (renderables.md RN3.4, P7 A). */
    @Test
    void thePathFormOfAFormElementsRuleIsRead() {
        Rows rows = new Rows();
        rows.add(1, null, "AppConfig", "default", null);
        rows.add(2, 1L, "DataForm", "f", null);
        rows.add(3, 2L, "DataFormElement", "name", null);
        rows.add(4, 3L, "VisibilityRule", "rule", null);
        rows.add(5, 4L, "VisibilityRulePath", "company", null);
        rows.add(6, 4L, "VisibilityRuleNegate", "true", null);
        when(objectRepo.findAll(any(Sort.class))).thenReturn(rows.rows);

        VisibilityRule rule = builder.buildTree().getDataForms().get("f").getElements().get("name").getVisibilityRule();

        assertEquals("company", rule.getPath());
        assertEquals(5L, rule.getPathNodeId());
        assertEquals(Boolean.TRUE, rule.getNegate());
        assertNull(rule.getExpressionRef());
    }

    /** Rows in memory, in id order, as the repository returns them. */
    private static final class Rows {
        final List<AppConfigObjectEntity> rows = new ArrayList<>();
        private final Map<Long, AppConfigObjectEntity> byId = new HashMap<>();
        private final Map<String, AppConfigTypeEntity> types = new HashMap<>();

        void add(long id, Long parent, String typeCode, String code, String enumValue) {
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

    // ---- helpers ----

    private AppConfigTypeEntity typeEntity(Long id, String code) {
        AppConfigTypeEntity t = new AppConfigTypeEntity();
        ReflectionTestUtils.setField(t, "id", id);
        t.setCode(code);
        return t;
    }

    private AppConfigObjectEntity objectEntity(Long id, AppConfigTypeEntity type,
                                               String code, AppConfigObjectEntity parent) {
        AppConfigObjectEntity e = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(e, "id", id);
        e.setType(type);
        e.setCode(code);
        e.setParentObject(parent);
        return e;
    }

    private AppConfigObjectEntity enumTypeEntity(Long id, AppConfigTypeEntity type,
                                                  String code, AppConfigObjectEntity parent,
                                                  String enumValue) {
        AppConfigObjectEntity e = objectEntity(id, type, code, parent);
        e.setEnumValue(enumValue);
        return e;
    }
}

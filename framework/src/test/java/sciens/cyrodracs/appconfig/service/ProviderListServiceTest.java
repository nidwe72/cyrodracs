package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.ProviderListItem;
import sciens.cyrodracs.appconfig.ProviderListPage;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The generic list query without a database (`widgetLibrary.md` WG5.2,
 * WG5.3, phase WB2): the renderer must fit the provider, the page size is
 * capped, the provider's filter follows the list-view rule B4 (fixed
 * conditions only, an expression filter is flagged), and the prefix
 * {@code cy:} names the framework's built-in lists only. The query on the
 * demo's database: {@code ProviderListQueryTest} in cyrodracs_demo.
 */
class ProviderListServiceTest {

    /** A service for the parts that need no database (built-in lists and the refusals before any query). */
    private final ProviderListService service = new ProviderListService(null, null, null, null);

    // ── renderer fits provider ───────────────────────────────────────

    @Test
    void aRendererOfTheProvidersEntityTypeFits() {
        var plan = ProviderListService.plan(config(), "persons", "personName", "  ");
        assertEquals("Person", plan.rows().getEntityType());
        assertEquals("personName", plan.renderer().getCode());
        assertNull(plan.search(), "a blank search narrows nothing");
        assertFalse(plan.formFiltered());
    }

    @Test
    void aRendererOfAnotherEntityTypeIsRefused() {
        var refused = assertThrows(ProviderListRefusedException.class,
                () -> ProviderListService.plan(config(), "persons", "countryName", null));
        assertEquals("Renderer 'countryName' does not fit provider 'persons': it draws Country,"
                + " the provider lists Person", refused.getMessage());
    }

    @Test
    void unknownNamesAndARendererWithoutTreeAreRefused() {
        assertEquals("Unknown provider 'nobody'", assertThrows(ProviderListRefusedException.class,
                () -> ProviderListService.plan(config(), "nobody", "personName", null)).getMessage());
        assertEquals("Unknown renderer 'nothing'", assertThrows(ProviderListRefusedException.class,
                () -> ProviderListService.plan(config(), "persons", "nothing", null)).getMessage());
        assertEquals("Renderer 'empty' has no tree", assertThrows(ProviderListRefusedException.class,
                () -> ProviderListService.plan(config(), "persons", "empty", null)).getMessage());
        assertThrows(ProviderListRefusedException.class, () -> service.list("", "personName", null, null, null));
        assertThrows(ProviderListRefusedException.class, () -> service.list("persons", " ", null, null, null));
    }

    @Test
    void theSearchRunsOverTheRenderersSearchFields() {
        FilterNode search = ProviderListService.plan(config(), "persons", "personName", " ann ").search();
        assertEquals(FilterNodeType.OR_GROUP, search.getType());
        assertEquals(List.of("lastName", "firstName"), search.getChildren().stream().map(FilterNode::getField).toList());
        assertEquals(FilterOperator.LIKE, search.getChildren().get(0).getOperator());
        assertEquals("%ann%", search.getChildren().get(0).getValue());
    }

    // ── cap ──────────────────────────────────────────────────────────

    @Test
    void thePageSizeIsCapped() {
        assertEquals(ProviderListService.DEFAULT_PAGE_SIZE, ProviderListService.pageSize(null));
        assertEquals(25, ProviderListService.DEFAULT_PAGE_SIZE);
        assertEquals(50, ProviderListService.MAX_PAGE_SIZE);
        assertEquals(EntitySelectService.SEARCH_THRESHOLD, ProviderListService.MAX_PAGE_SIZE,
                "the cap is the searchable select's limit");
        assertEquals(7, ProviderListService.pageSize(7));
        assertEquals(50, ProviderListService.pageSize(50));
        assertEquals(50, ProviderListService.pageSize(50_000), "never more than the cap");
        assertThrows(ProviderListRefusedException.class, () -> ProviderListService.pageSize(0));
        assertThrows(ProviderListRefusedException.class, () -> service.list("cy:elementTypes", "code", null, -1, 5));
        assertThrows(ProviderListRefusedException.class,
                () -> service.list("cy:elementTypes", "code", null, Integer.MAX_VALUE, 50));
    }

    @Test
    void aBuiltInListIsPagedAndTheAnswerNamesTheSizeUsed() {
        int types = DataFormElementType.values().length;
        ProviderListPage first = service.list("cy:elementTypes", "code", null, 0, 1000);
        assertEquals(types, first.getTotalCount());
        assertEquals(50, first.getSize(), "the size used, after the cap");
        assertEquals(types, first.getItems().size());

        ProviderListPage second = service.list("cy:elementTypes", "code", null, 1, 5);
        assertEquals(1, second.getPage());
        assertEquals(List.of("SELECT", "MULTI_SELECT", "CHECKBOX_GROUP", "RADIO_GROUP", "CHECKBOX"),
                second.getItems().stream().map(ProviderListItem::getCode).toList());
        assertEquals(types, second.getTotalCount(), "the count of all matches, not of the page");

        ProviderListPage past = service.list("cy:elementTypes", "code", null, 99, 5);
        assertEquals(List.of(), past.getItems());
        assertEquals(types, past.getTotalCount());
    }

    // ── B4 ───────────────────────────────────────────────────────────

    @Test
    void theFilterKeepsItsFixedConditionsAndDropsTheExpressionParts() {
        var plan = ProviderListService.plan(config(), "activePersonsOfEditor", "personName", null);
        FilterNode rows = plan.rows().getFilter();
        assertEquals(FilterNodeType.AND_GROUP, rows.getType());
        assertEquals(1, rows.getChildren().size(), "the group keeps its fixed condition only");
        assertEquals("active", rows.getChildren().get(0).getField());
        assertEquals("true", rows.getChildren().get(0).getValue());
        assertNull(plan.rows().getFilterInjectableRef(), "the provider's filter expression does not run");
        assertTrue(plan.formFiltered(), "a filter that needs a form is flagged");
        assertEquals(List.of("lastName"), plan.rows().getSortFields().stream().map(f -> f.getField()).toList());
    }

    @Test
    void aProviderWithOnlyAnInjectableFilterListsAllRowsAndIsFlagged() {
        var plan = ProviderListService.plan(config(), "injected", "personName", null);
        assertNull(plan.rows().getFilter());
        assertTrue(plan.formFiltered());
        assertFalse(ProviderListService.plan(config(), "persons", "personName", null).formFiltered());
    }

    // ── cy: built-ins and the reserved prefix ────────────────────────

    @Test
    void elementTypesInWordsOrAsCodes() {
        ProviderListPage words = service.list("cy:elementTypes", "elementType", "select", null, null);
        assertEquals(List.of("SELECT Select", "MULTI_SELECT Multi select", "ENTITY_SELECT Entity select"),
                words.getItems().stream().map(i -> i.getCode() + " " + i.getLabel()).toList());
        assertEquals(3, words.getTotalCount());
        assertNull(words.getItems().get(0).getId(), "built-in entries have no record id");
        assertEquals("Date picker year month", BuiltInLists.words("DATE_PICKER__YEAR_MONTH"));

        ProviderListPage codes = service.list("cy:elementTypes", "code", "GRI", null, null);
        assertEquals(List.of("GRID"), codes.getItems().stream().map(ProviderListItem::getLabel).toList());
    }

    @Test
    void enumValuesOfTheConfigurationsEnums() {
        ProviderListPage operators = service.list("cy:enumValues:FilterOperator", "code", null, null, 50);
        assertEquals(Arrays.stream(FilterOperator.values()).map(Enum::name).toList(),
                operators.getItems().stream().map(ProviderListItem::getCode).toList());
        assertFalse(operators.isFormFiltered());
        assertEquals(9, BuiltInLists.ENUMS.size());

        var unknownEnum = assertThrows(ProviderListRefusedException.class,
                () -> service.list("cy:enumValues:Person", "code", null, null, null));
        assertTrue(unknownEnum.getMessage().startsWith("Unknown built-in list 'cy:enumValues:Person'"),
                unknownEnum.getMessage());
    }

    @Test
    void aBuiltInListTakesOnlyItsOwnRenderers() {
        var refused = assertThrows(ProviderListRefusedException.class,
                () -> service.list("cy:elementTypes", "personName", null, null, null));
        assertEquals("Renderer 'personName' does not fit the list 'cy:elementTypes'; it is drawn by"
                + " [code, elementType]", refused.getMessage());
        assertThrows(ProviderListRefusedException.class,
                () -> service.list("cy:enumValues:SortDirection", "elementType", null, null, null));
    }

    @Test
    void theReservedPrefixNeverReachesAnApplicationsProvider() {
        // an app provider named with the prefix (the checker warns, RESERVED_PREFIX) is not listed
        var refused = assertThrows(ProviderListRefusedException.class,
                () -> service.list("cy:persons", "personName", null, null, null));
        assertTrue(refused.getMessage().startsWith("Unknown built-in list 'cy:persons'"), refused.getMessage());
        assertTrue(BuiltInLists.isReserved("cy:texts"));
        assertFalse(BuiltInLists.isReserved("cyPersons"));
        assertFalse(BuiltInLists.isReserved(null));
    }

    // ── a configuration ──────────────────────────────────────────────

    private static AppConfig config() {
        AppConfig config = new AppConfig();
        config.setEntityProviders(Map.of(
                "persons", provider("persons", "Person", null, null),
                "activePersonsOfEditor", provider("activePersonsOfEditor", "Person",
                        and(comparison("active", "true", null), comparison("company.id", null, "editorCompany")),
                        "onlyMine"),
                "injected", provider("injected", "Person", null, "onlyMine")));
        config.setEntityRenderers(Map.of(
                "personName", renderer("personName", "Person", "lastName", "lastName", "firstName"),
                "countryName", renderer("countryName", "Country", "name", "name"),
                "empty", renderer("empty", "Person", null)));
        return config;
    }

    private static EntityProvider provider(String code, String type, FilterNode filter, String injectable) {
        EntityProvider p = new EntityProvider();
        p.setCode(code);
        p.setEntityType(type);
        p.setFilter(filter);
        p.setFilterInjectableRef(injectable);
        var sort = new sciens.cyrodracs.appconfig.SortField();
        sort.setField("lastName");
        p.setSortFields(List.of(sort));
        return p;
    }

    /** A renderer whose tree is one Field on {@code path}; none (no tree) for a null path. */
    private static EntityRenderer renderer(String code, String type, String path, String... searchFields) {
        EntityRenderer r = new EntityRenderer();
        r.setCode(code);
        r.setEntityType(type);
        if (path != null) {
            sciens.cyrodracs.renderer.Field field = new sciens.cyrodracs.renderer.Field();
            field.setCode(path);
            field.setPath(path);
            r.setChildren(List.of(field));
        }
        r.getSearchFields().addAll(List.of(searchFields));
        return r;
    }

    private static FilterNode comparison(String field, String value, String expression) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField(field);
        n.setOperator(FilterOperator.EQUALS);
        n.setValue(value);
        n.setExpressionRef(expression);
        return n;
    }

    private static FilterNode and(FilterNode... children) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.AND_GROUP);
        n.setChildren(List.of(children));
        return n;
    }
}

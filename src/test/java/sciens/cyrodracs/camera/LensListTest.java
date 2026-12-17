package sciens.cyrodracs.camera;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.ElementState;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.EntitySelectService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The lenses list of phase L4b (migration V0014; lenses.md L6.1, L13).
 * Facts from the lens data of V0009 after V0024: 11,296 lenses, 246 of
 * them by Leitz, 943 on the mount "Barrel" (source "Fassung
 * (Messing/Tubus)"), none without mount (666 on "Unknown mount").
 */
@SpringBootTest
class LensListTest {

    @Autowired ViewDataService viewData;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired EntitySelectService selects;
    @Autowired CameraLensMountRepository mounts;
    @Autowired CameraLensRepository lenses;

    private static FilterNode compare(String field, FilterOperator operator, String value) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField(field);
        n.setOperator(operator);
        n.setValue(value);
        return n;
    }

    private static SortField sort(String field, SortDirection direction) {
        SortField f = new SortField();
        f.setField(field);
        f.setDirection(direction);
        return f;
    }

    @Test
    void theListPagesThroughAllLenses() {
        ViewDataService.PagedResult first = viewData.getDataPaged("lenses", 0, 25);
        assertEquals(11296, first.totalCount());
        assertEquals(25, first.items().size());
        Map<String, Object> row = first.items().get(0);
        assertEquals("7Artisans", row.get("model.producer.company.name"), row.toString());
        assertTrue(row.containsKey("model.name") && row.containsKey("mount.name") && row.containsKey("model.fromEarliest"),
                row.toString());
        ViewDataService.PagedResult last = viewData.getDataPaged("lenses", 11296 / 25, 25);
        assertEquals(11296 % 25, last.items().size());
    }

    @Test
    void theListFiltersByProducerAndSortsByMount() {
        ViewDataService.PagedResult leitz = viewData.getDataPaged("lenses", 0, 300,
                compare("model.producer.company.name", FilterOperator.EQUALS, "Leitz"),
                List.of(sort("mount.name", SortDirection.ASC)));
        assertEquals(246, leitz.totalCount());
        List<String> shown = leitz.items().stream().map(r -> Objects.toString(r.get("mount.name"), "")).toList();
        List<String> withMount = shown.stream().filter(s -> !s.isEmpty()).toList();
        assertEquals(withMount.stream().sorted().toList(), withMount, "sorted by mount name");
    }

    @Test
    void lensesWithoutAKnownMountAreListedOnTheUnknownMount() {
        ViewDataService.PagedResult none = viewData.getDataPaged("lenses", 0, 5,
                compare("mount", FilterOperator.IS_NULL, null), null);
        assertEquals(0, none.totalCount(), "V0024 moved them to the Unknown mount");
        ViewDataService.PagedResult unknown = viewData.getDataPaged("lenses", 0, 5,
                compare("mount.name", FilterOperator.EQUALS, "Unknown mount"), null);
        assertEquals(666, unknown.totalCount());
        assertEquals("Unknown mount", unknown.items().get(0).get("mount.name"));
    }

    @Test
    @Transactional(readOnly = true)
    void aLensCreatedFromTheListChoosesItsModelBySearching() {
        Map<String, ElementState> states = evaluation.evaluate("lensForm", null, null, Map.of());
        assertTrue(states.get("model").isSearchable());
        assertEquals(7789L, states.get("model").getTotalCount());
        var narrowed = selects.candidatesFor("lensForm", "model", null, Map.of(), "summilux", null);
        assertTrue(narrowed.getTotalCount() > 0 && narrowed.getTotalCount() < 100, "typing narrows: " + narrowed.getTotalCount());
        assertTrue(narrowed.getItems().stream().allMatch(o -> o.getLabel().toLowerCase().contains("summilux")),
                narrowed.getItems().toString());
    }

    @Test
    void deletingAMountThatLensesUseIsRefused() {
        long barrel = mounts.findBySourceKey("mount:barrel").orElseThrow().getId();
        long before = lenses.count();
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> viewData.delete("cameraLensMounts", barrel));
        assertTrue(ex.getMessage().startsWith("Cannot delete CameraLensMount " + barrel + ": still referenced by 943 CameraLens"),
                ex.getMessage());
        assertTrue(mounts.existsById(barrel));
        assertEquals(before, lenses.count());
    }
}

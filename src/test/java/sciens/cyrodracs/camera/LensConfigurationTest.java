package sciens.cyrodracs.camera;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataFormData;
import sciens.cyrodracs.appconfig.ElementState;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.ParentLink;
import sciens.cyrodracs.appconfig.PendingChild;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.EntitySelectService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lens configuration of phase L4a (migration V0013; lenses.md L6.1, L13):
 * the views lensModels and companies, the searchable selects, the lens
 * table of a model (parentReference model) and saving lenses through it.
 * Facts from the lens data of V0009: 7,789 models, 325 companies, 34
 * models of Astro-Berlin, 4 models named Telastan; the model "7Artisans
 * MF 12 mm f/2,8 II" has one lens without a known mount (on "Unknown
 * mount" since V0024).
 */
@SpringBootTest
class LensConfigurationTest {

    private static final String NO_MOUNT_MODEL = "lens:7artisans-7artisans-12mm-f2.8-ii-mf-2022";
    private static final String TWO_MOUNT_MODEL = "lens:7artisans-7artisans-10mm-f2.5-af-2026";

    @Autowired ViewDataService viewData;
    @Autowired GridDataService grids;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired EntitySelectService selects;
    @Autowired DataFormSaveService saveService;
    @Autowired CameraLensRepository lenses;
    @Autowired CameraLensModelRepository models;
    @Autowired CameraLensMountRepository mounts;
    @Autowired AppConfigStore store;
    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
    }

    private long modelId(String sourceKey) {
        return tx.execute(s -> em.createQuery("select m.id from CameraLensModel m where m.sourceKey = :k", Long.class)
                .setParameter("k", sourceKey).getSingleResult());
    }

    private long mountId(String sourceKey) {
        return mounts.findBySourceKey(sourceKey).orElseThrow().getId();
    }

    private long lensProducerOf(String companySourceKey) {
        return tx.execute(s -> em.createQuery(
                "select p.id from CameraLensProducer p where p.company.sourceKey = :k", Long.class)
                .setParameter("k", companySourceKey).getSingleResult());
    }

    private static FilterNode like(String field, String value) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField(field);
        n.setOperator(FilterOperator.LIKE);
        n.setValue(value);
        return n;
    }

    private static SortField sort(String field, SortDirection direction) {
        SortField f = new SortField();
        f.setField(field);
        f.setDirection(direction);
        return f;
    }

    // ── views ─────────────────────────────────────────────────────

    @Test
    void theModelListPagesFiltersOnTheProducersCompanyAndSorts() {
        ViewDataService.PagedResult page = viewData.getDataPaged("lensModels", 0, 20);
        assertEquals(7789, page.totalCount());
        assertEquals(20, page.items().size());
        // ordered by the provider: producer's company name, then model name
        assertEquals("7Artisans", page.items().get(0).get("producer.company.name"), page.items().get(0).toString());

        ViewDataService.PagedResult astro = viewData.getDataPaged("lensModels", 0, 50,
                like("producer.company.name", "astro-berlin"), List.of(sort("fromEarliest", SortDirection.DESC)));
        assertEquals(34, astro.totalCount());
        assertTrue(astro.items().stream().allMatch(r -> "Astro-Berlin".equals(r.get("producer.company.name"))));
        List<Integer> years = astro.items().stream().map(r -> (Integer) r.get("fromEarliest")).filter(Objects::nonNull).toList();
        assertEquals(years.stream().sorted((a, b) -> b - a).toList(), years, "sorted by from earliest (A2c), newest first");
    }

    @Test
    void theCompanyListIsSortedByName() {
        ViewDataService.PagedResult page = viewData.getDataPaged("companies", 0, 400);
        assertEquals(325, page.totalCount());
        List<String> names = page.items().stream().map(r -> (String) r.get("name")).toList();
        assertEquals(names.stream().sorted().toList(), names, "SQLite sorts by the binary text");
        assertTrue(names.contains("Leitz") && names.contains("Zeiss Ikon"), names.toString());
    }

    // ── selects ───────────────────────────────────────────────────

    @Test
    @Transactional(readOnly = true)
    void theModelAndMountSelectsOfTheLensFormAreSearchable() {
        Map<String, ElementState> states = evaluation.evaluate("lensForm", null, null, Map.of());
        assertTrue(states.get("model").isSearchable());
        assertEquals(7789L, states.get("model").getTotalCount());
        assertTrue(states.get("mount").isSearchable());
        assertEquals(125L, states.get("mount").getTotalCount());

        var telastan = selects.candidatesFor("lensForm", "model", null, Map.of(), "telastan", null);
        assertEquals(4, telastan.getTotalCount());
        assertTrue(telastan.getItems().stream().anyMatch(o -> o.getLabel().matches("Telastan .* \\(\\d{4}\\)")),
                "the model label shows the from earliest year (A2c): " + telastan.getItems());
        // the producer's company is a search field too
        assertEquals(34, selects.candidatesFor("lensForm", "model", null, Map.of(), "astro-berlin", null).getTotalCount());
    }

    @Test
    @Transactional(readOnly = true)
    void theCompanyAndLensProducerSelectsShowCompanyNames() {
        Map<String, ElementState> lensProducer = evaluation.evaluate("lensModelForm", null, null, Map.of());
        assertTrue(lensProducer.get("producer").isSearchable(), "321 lens producers");
        var leitz = selects.candidatesFor("lensModelForm", "producer", null, Map.of(), "leitz", null);
        assertTrue(leitz.getItems().stream().anyMatch(o -> o.getLabel().equals("Leitz")), leitz.getItems().toString());
        var names = selects.candidatesFor("companyNameForm", "company", null, Map.of(), "zeiss ikon", null);
        assertTrue(names.getItems().stream().anyMatch(o -> o.getLabel().equals("Zeiss Ikon")), names.getItems().toString());
    }

    // ── the lens table of a model ────────────────────────────────

    @Test
    void aLensOnTheUnknownMountRendersWithoutError() {
        long model = modelId(NO_MOUNT_MODEL);
        GridDataService.GridPagedResult rows = grids.getGridData("lensModelForm", "lenses", model, Map.of(), 0, 50);
        assertEquals(1, rows.totalCount());
        Object lensId = rows.items().get(0).get("id");
        assertEquals("Unknown mount", Objects.toString(rows.items().get(0).get("mount"), ""), rows.items().toString());
        assertEquals("7Artisans MF 12 mm f/2,8 II (Unknown mount)",
                selects.renderOne("lensesOfModel", "lensCaption", ((Number) lensId).longValue()).orElseThrow());
    }

    @Test
    void theLensTableShowsOnlyTheModelsLensesSortedByMount() {
        long model = modelId(TWO_MOUNT_MODEL);
        GridDataService.GridPagedResult rows = grids.getGridData("lensModelForm", "lenses", model, Map.of(), 0, 50);
        assertEquals(3, rows.totalCount());
        List<String> shown = rows.items().stream().map(r -> (String) r.get("mount")).toList();
        assertEquals(shown.stream().sorted().toList(), shown);
        assertEquals(0, grids.getGridData("lensModelForm", "lenses", null, Map.of(), 0, 50).totalCount(),
                "an unsaved model has no rows");
    }

    @Test
    void aNewLensGetsItsModelFromTheServerAndAForgedValueIsIgnored() {
        long model = modelId(TWO_MOUNT_MODEL);
        long forged = modelId(NO_MOUNT_MODEL);
        DataFormData data = new DataFormData();
        data.setDataFormCode("lensForm");
        long barrel = mountId("mount:barrel");
        // version and generation are required since A3a-2 (V0031, IB; review 10)
        data.setValues(new LinkedHashMap<>(Map.of("model", forged, "mount", barrel, "fromYear", 2025,
                "version", versionOf(model), "generation", generationOf(barrel),
                "focalKind", "UNKNOWN"))); // focal kind: mandatory on the lens form since A3b-2 (V0033)
        data.setParent(new ParentLink("lensModelForm", "lenses", model));
        long id = saveService.save(data).getEntityId();
        undo.add(() -> tx.executeWithoutResult(s -> lenses.deleteById(id)));
        tx.executeWithoutResult(s -> {
            CameraLens lens = lenses.findById(id).orElseThrow();
            assertEquals(model, lens.getModel().getId());
            assertEquals("Barrel", lens.getMount().getName());
            assertEquals(2025, lens.getFromYear());
        });
    }

    @Test
    void aNewModelIsSavedWithItsPendingVersions() {
        // A3a-2 (V0031): a new model has no version yet, so its lenses come after the first save
        // (a pending lens cannot name a pending version); its versions can be added before
        long before = tx.execute(s -> em.createQuery("select count(v) from CameraLensVersion v", Long.class)
                .getSingleResult());
        DataFormData data = new DataFormData();
        data.setDataFormCode("lensModelForm");
        data.setValues(new LinkedHashMap<>(Map.of("producer", lensProducerOf("maker:astro-berlin"),
                "name", "e2e-model-" + System.nanoTime(), "fromEarliest", 2024, "toOngoing", true, "datingCertainty", "GUESSED")));
        data.setPendingChildren(new ArrayList<>(List.of(pendingVersion("I"), pendingVersion("II"))));
        long model = saveService.save(data).getEntityId();
        undo.add(() -> tx.executeWithoutResult(s -> {
            em.createQuery("delete from CameraLensVersion v where v.model.id = :m").setParameter("m", model)
                    .executeUpdate();
            models.deleteById(model);
        }));

        assertEquals((Long) (before + 2), tx.execute(s -> em.createQuery("select count(v) from CameraLensVersion v", Long.class)
                .getSingleResult()));
        GridDataService.GridPagedResult rows = grids.getGridData("lensModelForm", "versions", model, Map.of(), 0, 50);
        assertEquals(Set.of("I", "II"), Set.copyOf(rows.items().stream().map(r -> (String) r.get("name")).toList()));
        tx.executeWithoutResult(s -> {
            CameraLensModel saved = models.findById(model).orElseThrow();
            assertEquals("Astro-Berlin", saved.getProducer().getCompany().getName());
            // the form binds the dating fields since A2c (V0028); fromCirca keeps its default
            assertEquals(2024, saved.getFromEarliest());
            assertEquals(Certainty.GUESSED, saved.getDatingCertainty());
            assertEquals(Boolean.FALSE, saved.getFromCirca());
            assertEquals(Boolean.TRUE, saved.getToOngoing());
        });

        // a lens is then added in the model's lens table, with one of its versions
        long m42 = mountId("mount:m42");
        long version = tx.execute(s -> em.createQuery(
                "select v.id from CameraLensVersion v where v.model.id = :m and v.name = 'II'", Long.class)
                .setParameter("m", model).getSingleResult());
        DataFormData lens = new DataFormData();
        lens.setDataFormCode("lensForm");
        lens.setValues(new LinkedHashMap<>(Map.of("mount", m42, "version", version, "generation", generationOf(m42),
                "focalKind", "UNKNOWN"))); // focal kind: mandatory on the lens form since A3b-2 (V0033)
        lens.setParent(new ParentLink("lensModelForm", "lenses", model));
        long id = saveService.save(lens).getEntityId();
        undo.add(() -> tx.executeWithoutResult(s -> lenses.deleteById(id)));
        GridDataService.GridPagedResult lensRows = grids.getGridData("lensModelForm", "lenses", model, Map.of(), 0, 50);
        assertEquals(List.of("M42"), lensRows.items().stream().map(r -> (String) r.get("mount")).toList());
    }

    @Test
    void aPendingLensWithoutVersionAndGenerationIsRefused() {
        long before = lenses.count();
        DataFormData data = new DataFormData();
        data.setDataFormCode("lensModelForm");
        data.setValues(new LinkedHashMap<>(Map.of("producer", lensProducerOf("maker:astro-berlin"),
                "name", "e2e-model-" + System.nanoTime(), "datingCertainty", "GUESSED")));
        PendingChild child = new PendingChild();
        child.setDataFormCode("lensForm");
        child.setSourceElementCode("lenses");
        child.setValues(new LinkedHashMap<>(Map.of("mount", mountId("mount:m42"))));
        data.setPendingChildren(new ArrayList<>(List.of(child)));
        long models0 = models.count();
        RuntimeException e = assertThrows(RuntimeException.class, () -> saveService.save(data));
        assertTrue(String.valueOf(e.getMessage()).contains("'version' is mandatory"), e.getMessage());
        assertEquals(before, lenses.count());
        assertEquals(models0, models.count(), "nothing saved");
    }

    private static PendingChild pendingVersion(String name) {
        PendingChild child = new PendingChild();
        child.setDataFormCode("lensVersionForm");
        child.setSourceElementCode("versions");
        child.setValues(new LinkedHashMap<>(Map.of("name", name, "datingCertainty", "UNKNOWN")));
        return child;
    }

    /** The model's one version (V0030) and the mount's "unknown" generation: required on a lens since A3a-2 (V0031). */
    private long versionOf(long model) {
        return tx.execute(s -> em.createQuery("select v.id from CameraLensVersion v where v.model.id = :m", Long.class)
                .setParameter("m", model).getSingleResult());
    }

    private long generationOf(long mount) {
        return tx.execute(s -> em.createQuery("select g.id from CameraLensMountGeneration g where g.mount.id = :m", Long.class)
                .setParameter("m", mount).getSingleResult());
    }

    // ── configuration ─────────────────────────────────────────────

    @Test
    void theLensConfigurationHasNoIssues() {
        List<String> codes = List.of("lensModels", "companies", "companyForm", "companyNameForm",
                "lensProducerForm", "lensModelForm", "lensForm", "companiesByName", "namesOfCompany",
                "cameraRolesOfCompany", "lensRolesOfCompany", "allLensProducers", "lensModelsByProducer",
                "allLensModels", "lensesOfModel", "lensProducerName", "lensModelCaption", "lensCaption");
        List<ConfigIssue> mine = store.getIssues().stream()
                .filter(i -> codes.stream().anyMatch(c -> i.message().contains("'" + c + "'") || i.message().contains(" " + c + " ")
                        || i.message().contains(c + ":") || i.message().contains(c + ".")))
                .toList();
        assertTrue(mine.isEmpty(), mine.toString());
    }

    /** V0015 (CW51A W3): the two enum fields are editable dropdowns over their enum's constants. */
    @Test
    void theEnumFieldsAreEditableSelectsOfTheirEnumValues() {
        var kind = store.getAppConfig().getDataForms().get("lensModelForm").getElements().get("kind");
        assertEquals(sciens.cyrodracs.appconfig.DataFormElementType.SELECT, kind.getType());
        assertTrue(kind.canWrite());
        assertEquals(List.of("NORMAL", "WIDE", "TELE", "ZOOM", "MACRO", "FISHEYE", "MIRROR", "CONVERTER",
                "ENLARGER", "SPECIAL", "OTHER"), kind.getOptions());
        var certainty = store.getAppConfig().getDataForms().get("lensForm").getElements().get("mountCertainty");
        assertEquals(sciens.cyrodracs.appconfig.DataFormElementType.SELECT, certainty.getType());
        assertTrue(certainty.canWrite());
        assertEquals(List.of("SURE", "PROBABLE", "GUESSED", "UNKNOWN"), certainty.getOptions());
    }

    @Test
    void aChosenKindIsSaved() {
        long model = modelId(TWO_MOUNT_MODEL);
        CameraLensKind before = tx.execute(s -> models.findById(model).orElseThrow().getKind());
        undo.add(() -> tx.executeWithoutResult(s -> models.findById(model).orElseThrow().setKind(before)));
        DataFormData data = new DataFormData();
        data.setDataFormCode("lensModelForm");
        data.setEntityId(model);
        data.setValues(new LinkedHashMap<>(Map.of("kind", "WIDE")));
        saveService.save(data);
        assertEquals(CameraLensKind.WIDE, tx.execute(s -> models.findById(model).orElseThrow().getKind()));
        assertEquals("7Artisans AF 10 mm f/2,5", tx.execute(s -> models.findById(model).orElseThrow().getName()),
                "fields not sent keep their value");
    }

    @Test
    void everyFormElementHasAnEditableRow() {
        Number missing = tx.execute(s -> (Number) em.createNativeQuery("""
                SELECT count(*) FROM app_config_object e JOIN app_config_type et ON et.id = e.type_id
                WHERE et.code = 'DataFormElement' AND e.id < 100000 AND NOT EXISTS (
                  SELECT 1 FROM app_config_object c JOIN app_config_type ct ON ct.id = c.type_id
                  WHERE c.parent_object_id = e.id AND ct.code = 'Editable')""").getSingleResult());
        assertEquals(0, missing.intValue());
    }
}

package sciens.cyrodracs.camera;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormData;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.ElementState;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.ValidityResult;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.expression.ExpressionContext;
import sciens.cyrodracs.expression.ExpressionResolver;
import sciens.cyrodracs.expression.ValidityOutcome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The lens model form and the two lens lists after V0018/V0019 (topic
 * CW51A, phase W8; lenses.md L17.8; the approved W4 mock-ups, decisions
 * N3-N11). Real rows of the snapshot: 202 "Sony Carl Zeiss Vario-Sonnar
 * T* 24–70 mm f/2,8 ZA SSM" (ZOOM, VARIOFOCAL 24–70, f/2.8–2.8, 17/13),
 * 80 "7Artisans 25 mm f/0,95" (UNIFOCAL 25, f/0.95), 1824 "Dagor" (RANGE
 * 40–900, note "Focal: ca. 40–900"). Saved records are put back or
 * deleted afterwards.
 */
@SpringBootTest
class LensModelFormTest {

    private static final long ZOOM = 202L;
    private static final long PRIME = 80L;
    private static final String DECIMALS = "At least 0.5, at most 2 decimals.";

    @Autowired AppConfigStore store;
    @Autowired ExpressionResolver expressions;
    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormSaveService saveService;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired CameraLensModelRepository models;
    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
    }

    private DataForm form() {
        return store.getAppConfig().getDataForms().get("lensModelForm");
    }

    // ── order and configuration (V0019, R6-4) ─────────────────────────

    @Test
    void theFormElementsAreInMockUpOrder() {
        assertEquals(List.of("producer", "company", "name", "focalKind", "focalFrom", "focalTo", "apertureFrom",
                "apertureTo", "kind", "fromEarliest", "fromLatest", "fromCirca", "toEarliest", "toLatest", "toOngoing",
                "datingCertainty", "datingReason", "elements", "groups", "design", "note", "milestone", "versions", "lenses"), List.copyOf(form().getElements().keySet()));
    }

    private static List<String> headers(ViewNode view) {
        return view.getTableColumns().stream().map(TableColumn::getHeader).toList();
    }

    /** The view with this code anywhere in the tree: the lists sit in menu groups (V0023). */
    private ViewNode view(String code) {
        return java.util.Objects.requireNonNull(find(store.getAppConfig().getViewTree().values(), code), code);
    }

    private static ViewNode find(java.util.Collection<ViewNode> nodes, String code) {
        for (ViewNode n : nodes) {
            if (code.equals(n.getCode())) return n;
            ViewNode hit = find(n.getChildren(), code);
            if (hit != null) return hit;
        }
        return null;
    }

    @Test
    void theListsShowNumberColumnsAndTheNoteInTheDecidedOrder() {
        assertEquals(List.of("Producer", "Lens", "Focal from", "Focal to", "Aperture from", "Aperture to", "Kind",
                "From", "Dating certainty", "Note"), headers(view("lensModels")));
        assertEquals(List.of("Producer", "Lens", "Mount", "Application area", "Focal from", "Focal to", "Aperture from", "Aperture to",
                "Kind", "From", "Note"), headers(view("lenses")));
        assertEquals(List.of("producer.company.name", "name", "focalMin", "focalMax", "apertureMin", "apertureMax",
                "kind", "fromEarliest", "datingCertainty", "note"),
                view("lensModels").getTableColumns().stream().map(TableColumn::getKey).toList());
    }

    @Test
    void theMovedElementsKeptTheirEarlierSettings() {
        Map<String, DataFormElement> e = form().getElements();
        assertEquals(DataFormElementType.SELECT, e.get("kind").getType(), "V0015");
        assertTrue(e.get("kind").canWrite(), "V0015");
        assertEquals("design", e.get("design").bindingPath());
        assertEquals("lensForm", e.get("lenses").getDataFormRef());
        assertEquals("model", e.get("lenses").getParentReference());
        // Version and Generation since A3a-2 (V0031, mock-up MA3A = A)
        assertEquals(6, e.get("lenses").getTableColumns().size());
    }

    @Test
    void theFocalKindIsAMandatoryRadioAndOnlyFocalToIsMandatory() {
        Map<String, DataFormElement> e = form().getElements();
        assertEquals(DataFormElementType.RADIO_GROUP, e.get("focalKind").getType());
        assertTrue(e.get("focalKind").isMandatory());
        assertEquals(List.of("UNIFOCAL", "VARIOFOCAL", "RANGE", "UNKNOWN"), e.get("focalKind").getOptions());
        assertTrue(e.get("focalTo").isMandatory());
        assertFalse(e.get("apertureTo").isMandatory());
        assertFalse(e.get("company").isEditable(), "the read-only element of the chain (N5)");
        assertEquals("producer.company.name", e.get("company").bindingPath());
        assertEquals(List.of("producer", "focalKind"), List.copyOf(e.get("company").getReloadOnChangeOf()));
        assertEquals(List.of("company"), List.copyOf(e.get("focalTo").getReloadOnChangeOf()));
        assertEquals(List.of("company"), List.copyOf(e.get("apertureTo").getReloadOnChangeOf()));
        assertEquals(DataFormElementType.TEXTAREA, e.get("note").getType());
        assertNull(e.get("focal"));
        assertNull(e.get("aperture"));
        assertTrue(store.getIssues().stream().noneMatch(i -> i.toString().contains("lensModel")),
                store.getIssues().toString());
    }

    // ── the chain over "company" (R4-2 fix b, R5-6) ───────────────────

    private static Map<String, String> zoomState(String focalKind) {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("producer", null);
        s.put("name", "Sony Carl Zeiss Vario-Sonnar T* 24–70 mm f/2,8 ZA SSM");
        s.put("focalKind", focalKind);
        s.put("focalMin", "24");
        s.put("focalMax", "70");
        s.put("apertureMin", "2.8");
        s.put("apertureMax", "2.8");
        s.values().removeIf(java.util.Objects::isNull);
        return s;
    }

    @Test
    void changingTheFocalKindReachesTheToFieldsThroughCompany() {
        Map<String, ElementState> opened = evaluation.evaluate("lensModelForm", ZOOM, null, Map.of());
        assertTrue(opened.get("focalTo").isVisible());
        assertEquals("Sony", opened.get("company").getValue());

        Map<String, ElementState> prime = evaluation.evaluate("lensModelForm", ZOOM, "focalKind",
                zoomState("UNIFOCAL"));
        assertEquals(Set.of("company", "focalTo", "apertureTo"), prime.keySet());
        assertFalse(prime.get("focalTo").isVisible());
        assertFalse(prime.get("apertureTo").isVisible());

        Map<String, ElementState> range = evaluation.evaluate("lensModelForm", ZOOM, "focalKind",
                zoomState("RANGE"));
        assertTrue(range.get("focalTo").isVisible());
        assertTrue(range.get("apertureTo").isVisible());
    }

    // ── messages (N10) ────────────────────────────────────────────────

    private Map<String, String> check(Long id, Object... kv) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) values.put((String) kv[i], kv[i + 1]);
        DataFormData d = new DataFormData();
        d.setDataFormCode("lensModelForm");
        d.setEntityId(id);
        d.setValues(values);
        Map<String, String> out = new LinkedHashMap<>();
        for (ValidityResult r : persistence.check(d)) out.put(r.getElement(), r.getMessage());
        return out;
    }

    @Test
    void theNumberRulesGiveTheirMessages() {
        assertEquals(Map.of(), check(ZOOM));
        assertEquals(Map.of("focalTo", "Must not be before focalFrom."), check(ZOOM, "focalTo", 20));
        assertEquals(Map.of("apertureFrom", DECIMALS), check(PRIME, "apertureFrom", 0.955));
        assertEquals(Map.of("focalFrom", DECIMALS), check(PRIME, "focalFrom", 0.4));
        assertEquals(Map.of(), check(PRIME, "focalFrom", 0.62), "a converter factor with 2 decimals");
        assertEquals(Map.of("apertureTo", "Fill in 'to' as well."), check(ZOOM, "apertureTo", null));
        assertEquals(Map.of(), check(ZOOM, "apertureFrom", null, "apertureTo", null), "no aperture at all");
        assertEquals(Map.of("elements", "At least 1."), check(ZOOM, "elements", 0));
        assertEquals(Map.of("groups", "At least 1."), check(ZOOM, "groups", 0));
        // A prime has no "to": its hidden rules do not apply
        assertEquals(Map.of(), check(PRIME, "apertureTo", null, "focalTo", 3));
    }

    // ── saving a zoom and a prime ─────────────────────────────────────

    private long saveNew(Object... kv) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("producer", tx.execute(s -> models.findById(PRIME).orElseThrow().getProducer().getId()));
        values.put("name", "e2e-w8-" + System.nanoTime());
        for (int i = 0; i < kv.length; i += 2) values.put((String) kv[i], kv[i + 1]);
        DataFormData d = new DataFormData();
        d.setDataFormCode("lensModelForm");
        d.setValues(values);
        long id = saveService.save(d).getEntityId();
        undo.add(() -> tx.executeWithoutResult(s -> models.deleteById(id)));
        return id;
    }

    @Test
    void aZoomAndAPrimeAreSaved() {
        long zoom = saveNew("focalKind", "VARIOFOCAL", "focalFrom", 24, "focalTo", 70, "apertureFrom", 2.8,
                "apertureTo", 4, "elements", 17, "groups", 13, "note", "e2e");
        CameraLensModel z = models.findById(zoom).orElseThrow();
        assertEquals(FocalKind.VARIOFOCAL, z.getFocalKind());
        assertEquals(70.0, z.getFocalMax());
        assertEquals(4.0, z.getApertureMax());
        assertEquals(17, z.getElements());
        assertEquals("e2e", z.getNote());

        // The prime's "to" fields are hidden: saved empty although sent
        long prime = saveNew("focalKind", "UNIFOCAL", "focalFrom", 25, "focalTo", 70, "apertureFrom", 0.95,
                "apertureTo", 16);
        CameraLensModel p = models.findById(prime).orElseThrow();
        assertEquals(FocalKind.UNIFOCAL, p.getFocalKind());
        assertEquals(25.0, p.getFocalMin());
        assertNull(p.getFocalMax());
        assertNull(p.getApertureMax());
    }

    @Test
    void aZoomNeedsFocalToAndAModelNeedsAFocalKind() {
        String noTo = assertThrows(IllegalArgumentException.class,
                () -> saveNew("focalKind", "VARIOFOCAL", "focalFrom", 24)).getMessage();
        assertEquals("Field 'focalTo' is mandatory and must not be empty", noTo);
        String noKind = assertThrows(IllegalArgumentException.class, () -> saveNew("focalFrom", 24)).getMessage();
        assertEquals("Field 'focalKind' is mandatory and must not be empty", noKind);
    }

    @Test
    void aStoredZoomSwitchedToUnifocalAndBackKeepsItsFocalTo() {
        CameraLensModel before = models.findById(ZOOM).orElseThrow();
        undo.add(() -> tx.executeWithoutResult(s -> {
            CameraLensModel m = models.findById(ZOOM).orElseThrow();
            m.setFocalKind(before.getFocalKind());
            m.setFocalMax(before.getFocalMax());
            m.setApertureMax(before.getApertureMax());
        }));
        // Back and forth before saving: the values sent are those of a zoom
        DataFormData d = new DataFormData();
        d.setDataFormCode("lensModelForm");
        d.setEntityId(ZOOM);
        d.setValues(new LinkedHashMap<>(Map.of("focalKind", "VARIOFOCAL", "focalTo", 70)));
        saveService.save(d);
        assertEquals(70.0, models.findById(ZOOM).orElseThrow().getFocalMax());
        // Saved as a prime: "to" is emptied (K12 A)
        d.setValues(new LinkedHashMap<>(Map.of("focalKind", "UNIFOCAL", "focalTo", 70)));
        saveService.save(d);
        assertNull(models.findById(ZOOM).orElseThrow().getFocalMax());
    }

    // ── data fit (VR9, R5-2): every stored row passes every rule ──────

    @Test
    void everyStoredLensModelPassesEveryRuleAndTheMandatoryCheck() {
        DataForm form = form();
        List<DataFormElement> elements = List.copyOf(form.getElements().values());
        List<String> failures = new ArrayList<>();
        Map<String, Integer> kinds = new TreeMap<>();
        TransactionTemplate readOnly = new TransactionTemplate(tx.getTransactionManager());
        readOnly.setReadOnly(true);
        readOnly.executeWithoutResult(s -> {
            List<CameraLensModel> rows = em.createQuery("select m from CameraLensModel m", CameraLensModel.class)
                    .getResultList();
            for (CameraLensModel row : rows) {
                kinds.merge(String.valueOf(row.getFocalKind()), 1, Integer::sum);
                ExpressionContext context = new ExpressionContext();
                context.put("editor", row);
                context.put("formState", Map.of());
                for (DataFormElement e : elements) {
                    if (!e.canWrite()) continue;
                    if (e.getVisibilityRule() != null) {
                        Boolean visible = expressions.resolveBoolean(e.getVisibilityRule().getExpressionRef(), context);
                        if (visible == null) failures.add(row.getId() + " " + e.getCode() + ": visibility undecided");
                        if (!Boolean.TRUE.equals(visible)) {
                            if (value(row, e) != null) failures.add(row.getId() + " " + e.getCode() + ": hidden but filled");
                            continue;
                        }
                    }
                    if (e.isMandatory() && value(row, e) == null) {
                        failures.add(row.getId() + " " + e.getCode() + ": mandatory but empty");
                    }
                    if (e.getValidityRule() != null) {
                        ValidityOutcome o = expressions.resolveValidity(e.getValidityRule().getExpressionRef(), context);
                        if (!Boolean.TRUE.equals(o.valid())) {
                            failures.add(row.getId() + " " + e.getCode() + ": " + o.valid() + " " + o.message());
                        }
                    }
                }
            }
            em.clear();
        });
        assertEquals(List.of(), failures, "stored lens models that break a rule");
        assertEquals(1615, kinds.get("VARIOFOCAL"));
        assertEquals(570, kinds.get("RANGE"));
        assertEquals(4877, kinds.get("UNIFOCAL"));
        assertEquals(727, kinds.get("UNKNOWN"));
        assertNull(kinds.get("null"), "every row has a focal kind");
    }

    private static Object value(CameraLensModel row, DataFormElement e) {
        Object v = switch (e.bindingPath()) {
            case "producer" -> row.getProducer();
            case "name" -> row.getName();
            case "focalKind" -> row.getFocalKind();
            case "focalMin" -> row.getFocalMin();
            case "focalMax" -> row.getFocalMax();
            case "apertureMin" -> row.getApertureMin();
            case "apertureMax" -> row.getApertureMax();
            case "kind" -> row.getKind();
            case "fromEarliest" -> row.getFromEarliest();
            case "fromLatest" -> row.getFromLatest();
            case "fromCirca" -> row.getFromCirca();
            case "toEarliest" -> row.getToEarliest();
            case "toLatest" -> row.getToLatest();
            case "toOngoing" -> row.getToOngoing();
            case "datingCertainty" -> row.getDatingCertainty();
            case "datingReason" -> row.getDatingReason();
            case "elements" -> row.getElements();
            case "groups" -> row.getGroups();
            case "design" -> row.getDesign();
            case "note" -> row.getNote();
            case "milestone" -> row.getMilestone();
            default -> throw new IllegalStateException("no value for " + e.bindingPath());
        };
        return v instanceof String str && str.isBlank() ? null : v;
    }
}

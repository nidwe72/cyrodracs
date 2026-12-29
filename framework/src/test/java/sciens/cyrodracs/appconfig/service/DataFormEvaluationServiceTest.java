package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DataFormEvaluationServiceTest {

    private final DataFormEvaluationService service =
            new DataFormEvaluationService(null, null, null, null, null, null, null, null, null);

    @Test
    void twoLevelChain() {
        DataForm form = new DataForm();
        form.getElements().put("producer", element("producer"));
        form.getElements().put("mount", element("mount", "producer"));

        List<DataFormElement> affected = service.resolveAffectedElements(form, "producer");

        assertEquals(1, affected.size());
        assertEquals("mount", affected.get(0).getCode());
    }

    @Test
    void threeLevelChain() {
        DataForm form = new DataForm();
        form.getElements().put("producer", element("producer"));
        form.getElements().put("mount", element("mount", "producer"));
        form.getElements().put("lenses", element("lenses", "mount"));

        List<DataFormElement> affected = service.resolveAffectedElements(form, "producer");

        assertEquals(2, affected.size());
        assertEquals("mount", affected.get(0).getCode());
        assertEquals("lenses", affected.get(1).getCode());
    }

    @Test
    void diamondDependency() {
        // producer → mount, producer → sensor, mount + sensor → lens
        DataForm form = new DataForm();
        form.getElements().put("producer", element("producer"));
        form.getElements().put("mount", element("mount", "producer"));
        form.getElements().put("sensor", element("sensor", "producer"));
        form.getElements().put("lens", element("lens", "mount", "sensor"));

        List<DataFormElement> affected = service.resolveAffectedElements(form, "producer");

        assertEquals(3, affected.size());
        // lens appears only once, after both mount and sensor
        List<String> codes = affected.stream().map(DataFormElement::getCode).toList();
        assertTrue(codes.indexOf("mount") < codes.indexOf("lens"));
        assertTrue(codes.indexOf("sensor") < codes.indexOf("lens"));
    }

    @Test
    void noAffectedElements() {
        DataForm form = new DataForm();
        form.getElements().put("name", element("name"));
        form.getElements().put("producer", element("producer"));

        List<DataFormElement> affected = service.resolveAffectedElements(form, "name");

        assertTrue(affected.isEmpty());
    }

    @Test
    void changeInMiddleOfChain() {
        DataForm form = new DataForm();
        form.getElements().put("producer", element("producer"));
        form.getElements().put("mount", element("mount", "producer"));
        form.getElements().put("lenses", element("lenses", "mount"));

        List<DataFormElement> affected = service.resolveAffectedElements(form, "mount");

        assertEquals(1, affected.size());
        assertEquals("lenses", affected.get(0).getCode());
    }

    /** LB5 (gridElement.md G9.8.3): a changed table (a row deleted) is evaluated itself, first. */
    @Test
    void aChangedGridComesFirstItself() {
        DataForm form = new DataForm();
        DataFormElement grid = element("adapters");
        grid.setType(sciens.cyrodracs.appconfig.DataFormElementType.GRID);
        form.getElements().put("adapters", grid);
        form.getElements().put("note", element("note", "adapters"));

        List<String> codes = service.resolveAffectedElements(form, "adapters").stream()
                .map(DataFormElement::getCode).toList();

        assertEquals(List.of("adapters", "note"), codes);
    }

    private DataFormElement element(String code, String... reloadOnChangeOf) {
        DataFormElement el = new DataFormElement();
        el.setCode(code);
        el.setReloadOnChangeOf(List.of(reloadOnChangeOf));
        return el;
    }

    /** A record with one field (public: the path reader reads it by reflection). */
    public static class Rec {
        public String name;
    }

    /** A path rule in a form (renderables.md RN3.4, phase 3-6): set shows, empty hides; no record or a failure counts as "not set". */
    @Test
    void aPathRuleHoldsWhenItsValueIsSet() {
        sciens.cyrodracs.appconfig.VisibilityRule rule = new sciens.cyrodracs.appconfig.VisibilityRule();
        rule.setPath("name");
        Rec rec = new Rec();
        assertFalse(DataFormEvaluationService.pathHolds(rule, rec));
        rec.name = "Jazz";
        assertTrue(DataFormEvaluationService.pathHolds(rule, rec));
        assertFalse(DataFormEvaluationService.pathHolds(rule, null));
        rule.setPath("noSuchField");
        assertFalse(DataFormEvaluationService.pathHolds(rule, rec));
        rule.setNegate(true);
        assertTrue(DataFormEvaluationService.pathHolds(rule, null), "negated: not set shows");
    }
}

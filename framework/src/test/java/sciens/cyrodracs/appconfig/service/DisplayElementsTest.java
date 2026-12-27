package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EditabilityRule;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * The display element types (`widgetLibrary.md` WG8.1, phase WB6): ALERT,
 * BADGE, CHIP, CARD and STATUS_DOT are configurable types that show their
 * value and are never written; their colour role is the element's
 * DisplayTone. The tree builder reads the tone, the checker warns about an
 * editable display element and a tone on another element.
 */
@ExtendWith(MockitoExtension.class)
class DisplayElementsTest {

    static final EnumSet<DataFormElementType> DISPLAY = EnumSet.of(DataFormElementType.ALERT,
            DataFormElementType.BADGE, DataFormElementType.CHIP, DataFormElementType.CARD,
            DataFormElementType.STATUS_DOT);

    @Mock AppConfigObjectRepository objectRepo;
    AppConfigTreeBuilder builder;

    @BeforeEach
    void setUpBuilder() {
        builder = new AppConfigTreeBuilder(objectRepo, null, MetamodelConfiguration.frameworkRegistry());
    }

    @Test
    void exactlyTheFiveDisplayTypesAreDisplayTypes() {
        for (DataFormElementType t : DataFormElementType.values()) {
            assertEquals(DISPLAY.contains(t), t.display(), t.name());
        }
    }

    @Test
    void aDisplayElementIsNeverWrittenEvenWhenEditable() {
        for (DataFormElementType t : DISPLAY) {
            DataFormElement el = element(t);
            el.setEditable(true);
            assertFalse(el.canWrite(), t.name());
            el.setEditabilityRule(new EditabilityRule());
            assertFalse(el.canWrite(), t.name());
        }
        DataFormElement text = element(DataFormElementType.INPUT_STRING);
        text.setEditable(true);
        assertTrue(text.canWrite(), "other types keep their rule");
    }

    @Test
    void theTreeBuilderReadsTheTone() {
        AppConfigTypeEntity root = type(1L, "AppConfig"), form = type(2L, "DataForm"),
                element = type(3L, "DataFormElement"), elementType = type(4L, "DataFormElementType"),
                tone = type(5L, "DisplayTone");
        AppConfigObjectEntity r = object(1L, root, "default", null, null);
        AppConfigObjectEntity f = object(2L, form, "contactOverview", r, null);
        AppConfigObjectEntity a = object(3L, element, "note", f, null);
        AppConfigObjectEntity aType = object(4L, elementType, "note_type", a, "ALERT");
        AppConfigObjectEntity aTone = object(5L, tone, "note_tone", a, "WARNING");
        AppConfigObjectEntity b = object(6L, element, "kind", f, null);
        AppConfigObjectEntity bType = object(7L, elementType, "kind_type", b, "BADGE");
        when(objectRepo.findAll(any(Sort.class))).thenReturn(List.of(r, f, a, aType, aTone, b, bType));

        var elements = builder.buildTree().getDataForms().get("contactOverview").getElements();

        assertEquals(DataFormElementType.ALERT, elements.get("note").getType());
        assertEquals(DisplayTone.WARNING, elements.get("note").getTone());
        assertEquals(5L, elements.get("note").getToneNodeId());
        assertEquals(DataFormElementType.BADGE, elements.get("kind").getType());
        assertNull(elements.get("kind").getTone(), "no tone row: null, drawn as NEUTRAL");
    }

    @Test
    void anEditableDisplayElementIsAWarning() {
        DataFormElement el = element(DataFormElementType.BADGE);
        el.setEditable(true);
        el.setEditableNodeId(12L);
        List<ConfigIssue> issues = new ArrayList<>();
        ConfigIntegrityChecker.displayElement(issues, "Form 'f', element 'e'", el);
        assertEquals(List.of(ConfigIssue.warning("DISPLAY_EDITABLE", 12L, "Form 'f', element 'e': a BADGE only"
                + " shows its value; its editability does nothing, set Editable to false")), issues);
    }

    @Test
    void aToneOnAnotherElementIsAWarning() {
        DataFormElement el = element(DataFormElementType.INPUT_STRING);
        el.setTone(DisplayTone.SUCCESS);
        el.setToneNodeId(13L);
        List<ConfigIssue> issues = new ArrayList<>();
        ConfigIntegrityChecker.displayElement(issues, "Form 'f', element 'e'", el);
        assertEquals(List.of(ConfigIssue.warning("TONE_WITHOUT_DISPLAY", 13L, "Form 'f', element 'e': the tone"
                + " SUCCESS is used by display elements only (ALERT, BADGE, CHIP, CARD, STATUS_DOT); remove it")),
                issues);
    }

    @Test
    void aDisplayElementWithAToneAndNoEditabilityIsFine() {
        for (DataFormElementType t : DISPLAY) {
            DataFormElement el = element(t);
            el.setTone(DisplayTone.ERROR);
            List<ConfigIssue> issues = new ArrayList<>();
            ConfigIntegrityChecker.displayElement(issues, "Form 'f', element 'e'", el);
            assertEquals(List.of(), issues, t.name());
        }
    }

    private static DataFormElement element(DataFormElementType t) {
        DataFormElement el = new DataFormElement();
        el.setId(11L);
        el.setCode("e");
        el.setType(t);
        return el;
    }

    private static AppConfigTypeEntity type(Long id, String code) {
        AppConfigTypeEntity t = new AppConfigTypeEntity();
        ReflectionTestUtils.setField(t, "id", id);
        t.setCode(code);
        return t;
    }

    private static AppConfigObjectEntity object(Long id, AppConfigTypeEntity type, String code,
                                                AppConfigObjectEntity parent, String enumValue) {
        AppConfigObjectEntity o = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(o, "id", id);
        o.setType(type);
        o.setCode(code);
        o.setParentObject(parent);
        o.setEnumValue(enumValue);
        return o;
    }
}

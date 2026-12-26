package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataForm;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Form codes with the prefix of the config editor's coded forms
 * (`widgetLibrary.md` WG6, {@code cyConfig_}): the checker warns
 * (RESERVED_PREFIX; a warning, like every check of the checker).
 */
class ReservedCodesTest {

    @Test
    void aConfiguredFormWithTheCodedFormsPrefixIsAProblem() {
        AppConfig config = new AppConfig();
        Map<String, DataForm> forms = new LinkedHashMap<>();
        forms.put("cyConfig_sortField", form(7L, "cyConfig_sortField"));
        forms.put("contact", form(8L, "contact"));
        forms.put("cyConfigNotes", form(9L, "cyConfigNotes"));
        config.setDataForms(forms);
        config.setEntityProviders(Map.of());
        config.setEntityRenderers(Map.of());

        List<ConfigIssue> issues = new ArrayList<>();
        ConfigIntegrityChecker.reservedCodes(config, issues);

        assertEquals(List.of(ConfigIssue.warning("RESERVED_PREFIX", 7L, "Form 'cyConfig_sortField' starts with"
                + " 'cyConfig_', the prefix of the config editor's coded forms; rename it")), issues);
    }

    private static DataForm form(Long id, String code) {
        DataForm f = new DataForm();
        f.setId(id);
        f.setCode(code);
        return f;
    }
}

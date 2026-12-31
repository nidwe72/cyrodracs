package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * "Same rule" on the rule rows (formDesigner.md DS4.3; phase D3a, item a0):
 * a rule read from its rows, compared, named, and written as
 * {@code <piece>_visibility} with its value rows.
 */
class RuleRowsTest {

    private final List<AppConfigObjectEntity> rows = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong();
    private final AppConfigObjectRepository repo = mock(AppConfigObjectRepository.class);
    private final AppConfigTypeRepository types = mock(AppConfigTypeRepository.class);

    RuleRowsTest() {
        when(repo.findByParentObject(any())).thenAnswer(inv -> rows.stream()
                .filter(r -> r.getParentObject() == inv.getArgument(0)).toList());
        when(repo.save(any())).thenAnswer(inv -> {
            AppConfigObjectEntity r = inv.getArgument(0);
            if (r.getId() == null) {
                org.springframework.test.util.ReflectionTestUtils.setField(r, "id", ids.incrementAndGet());
                rows.add(r);
            }
            return r;
        });
        when(types.findByCode(any())).thenAnswer(inv -> Optional.of(type(inv.getArgument(0))));
    }

    private static AppConfigTypeEntity type(String code) {
        AppConfigTypeEntity t = new AppConfigTypeEntity();
        t.setCode(code);
        return t;
    }

    private AppConfigObjectEntity row(String type, String code, AppConfigObjectEntity parent) {
        AppConfigObjectEntity r = new AppConfigObjectEntity();
        r.setType(type(type));
        r.setCode(code);
        r.setParentObject(parent);
        return repo.save(r);
    }

    @Test
    void aRuleIsReadComparedAndNamed() {
        AppConfigObjectEntity organisation = row("DataFormElement", "organisation", null);
        AppConfigObjectEntity rule = row("VisibilityRule", "organisation_visibility", organisation);
        row("VisibilityExpressionRef", "isOrganisation", rule);
        AppConfigObjectEntity website = row("DataFormElement", "website", null);
        row("VisibilityExpressionRef", "isOrganisation", row("VisibilityRule", "website_rule", website));
        AppConfigObjectEntity note = row("DataFormElement", "note", null);

        RuleRows.RuleKey a = RuleRows.of(repo, organisation);
        assertEquals(new RuleRows.RuleKey("isOrganisation", null, false), a);
        assertTrue(RuleRows.same(a, RuleRows.of(repo, website)));
        assertNull(RuleRows.of(repo, note));
        assertFalse(RuleRows.same(null, null), "no rule is never the same rule");
        assertEquals("isOrganisation", RuleRows.name(a));
    }

    @Test
    void aPathRuleWithNotIsAnotherRuleAndNamesItsTrigger() {
        AppConfigObjectEntity inactive = row("Text", "inactive", null);
        AppConfigObjectEntity rule = row("VisibilityRule", "inactive_rule", inactive);
        row("VisibilityRulePath", "partOf.name", rule);
        row("VisibilityRuleNegate", "true", rule);
        RuleRows.RuleKey k = RuleRows.of(repo, inactive);
        assertEquals("not partOf.name", RuleRows.name(k));
        assertEquals("partOf", k.pathField());
        assertFalse(RuleRows.same(k, new RuleRows.RuleKey(null, "partOf.name", false)));
    }

    @Test
    void writeNamesTheRowAfterThePiece() {
        AppConfigObjectEntity email = row("DataFormElement", "email", null);
        RuleRows.write(repo, types, email, new RuleRows.RuleKey(null, "newsletter", true));
        AppConfigObjectEntity rule = RuleRows.ruleRow(repo, email);
        assertEquals("email_visibility", rule.getCode());
        assertEquals(List.of("VisibilityRulePath newsletter", "VisibilityRuleNegate true"),
                repo.findByParentObject(rule).stream().map(r -> r.getType().getCode() + " " + r.getCode()).toList());
        assertTrue(RuleRows.same(RuleRows.of(repo, email), new RuleRows.RuleKey(null, "newsletter", true)));
    }

    @Test
    void eachKindHasItsOwnReloadRowType() {
        var metamodel = sciens.cyrodracs.metamodel.MetamodelConfiguration.frameworkRegistry();
        assertEquals("GroupReloadOnChangeOf", sciens.cyrodracs.appconfig.ConfigReferenceIndex.reloadTypeOf(metamodel, "Group"));
        assertEquals("BoxReloadOnChangeOf", sciens.cyrodracs.appconfig.ConfigReferenceIndex.reloadTypeOf(metamodel, "Box"));
        assertEquals("ReloadOnChangeOf", sciens.cyrodracs.appconfig.ConfigReferenceIndex.reloadTypeOf(metamodel, "DataFormElement"));
        assertEquals("TableReloadOnChangeOf", sciens.cyrodracs.appconfig.ConfigReferenceIndex.reloadTypeOf(metamodel, "Table"));
        assertNull(sciens.cyrodracs.appconfig.ConfigReferenceIndex.reloadTypeOf(metamodel, "Alert"));
    }
}

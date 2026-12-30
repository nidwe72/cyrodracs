package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.ConfigReferenceIndex;
import sciens.cyrodracs.appconfig.ConfigReferenceIndex.ConfigUse;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server parts of the form designer's phase D1a without Spring
 * (formDesigner.md DS6.2, DS6.3, DS8): the label from the field name, the
 * editor guess, the table code of a reverse link and the reference index.
 * The queries and the insert with children run against the demo database in
 * cyrodracs_demo (FormDesignerServerTest there).
 */
class FormDesignerServerTest {

    enum Two { A, B }
    enum Five { A, B, C, D, E }

    @Test
    void labelsComeFromTheFieldName() {
        assertEquals("Founded year", FieldLabels.fromFieldName("foundedYear"));
        assertEquals("Email", FieldLabels.fromFieldName("email"));
        assertEquals("Part of", FieldLabels.fromFieldName("partOf"));
        assertEquals("Name", FieldLabels.fromFieldName("partOf.name"));
        assertEquals("Organisation name", FieldLabels.fromFieldName("organisationName"));
        assertEquals("Address line 2", FieldLabels.fromFieldName("addressLine2"));
        assertEquals("Vat ID", FieldLabels.fromFieldName("vatID"));
        assertNull(FieldLabels.fromFieldName(""));
        assertNull(FieldLabels.fromFieldName(null));
    }

    @Test
    void aNewInputBoundToAFieldGetsItsLabel() {
        List<ChildValue> values = AppConfigMutationService.withLabel("DataFormElement",
                List.of(new ChildValue("DataBinding", "foundedYear", null)));
        assertTrue(values.contains(new ChildValue("DataFormElementLabel", "Founded year", null)), values.toString());
        // a label given stays; a Table or an Input without binding gets none
        List<ChildValue> given = List.of(new ChildValue("DataBinding", "foundedYear", null),
                new ChildValue("DataFormElementLabel", "Since", null));
        assertSame(given, AppConfigMutationService.withLabel("DataFormElement", given));
        List<ChildValue> table = List.of(new ChildValue("ParentReference", "contact", null));
        assertSame(table, AppConfigMutationService.withLabel("Table", table));
        assertEquals(List.of(), AppConfigMutationService.withLabel("DataFormElement", List.of()));
    }

    @Test
    void theEditorGuessFollowsTheNameAndTheType() {
        assertEquals("YEAR_PICKER", DataBindingService.suggestEditor("foundedYear", Integer.class));
        assertEquals("INPUT_STRING", DataBindingService.suggestEditor("taxYear", String.class));
        assertEquals("INPUT_NUMBER", DataBindingService.suggestEditor("yearly", Integer.class));
        assertEquals("RADIO_GROUP", DataBindingService.suggestEditor("kind", Two.class));
        assertEquals("SELECT", DataBindingService.suggestEditor("kind", Five.class));
        assertEquals("INPUT_EMAIL", DataBindingService.suggestEditor("email", String.class));
        assertEquals("INPUT_EMAIL", DataBindingService.suggestEditor("workEmail", String.class));
        assertEquals("CHECKBOX", DataBindingService.suggestEditor("active", Boolean.class));
        assertEquals("DATE_PICKER__YEAR_MONTH", DataBindingService.suggestEditor("from", YearMonth.class));
        assertEquals("INPUT_STRING", DataBindingService.suggestEditor("blob", Object.class));
    }

    @Test
    void reverseLinksAreNamedInThePlural() {
        assertEquals("addresses", DataBindingService.plural("address"));
        assertEquals("phoneNumbers", DataBindingService.plural("phoneNumber"));
        assertEquals("categories", DataBindingService.plural("category"));
        assertEquals("keys", DataBindingService.plural("key"));
    }

    // ── the reference index ──

    private final Map<String, AppConfigTypeEntity> types = new HashMap<>();
    private final List<AppConfigObjectEntity> rows = new ArrayList<>();
    private long nextId = 1;

    private AppConfigObjectEntity row(AppConfigObjectEntity parent, String type, String code) {
        AppConfigTypeEntity t = types.computeIfAbsent(type, c -> {
            AppConfigTypeEntity e = new AppConfigTypeEntity();
            ReflectionTestUtils.setField(e, "id", (long) (types.size() + 1));
            e.setCode(c);
            return e;
        });
        AppConfigObjectEntity r = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(r, "id", nextId++);
        r.setType(t);
        r.setCode(code);
        r.setParentObject(parent);
        rows.add(r);
        return r;
    }

    @Test
    void theIndexListsFormUsesRulesRenderersAndReloadEntries() {
        MetamodelRegistry metamodel = MetamodelConfiguration.withStep3Kinds();
        AppConfigObjectEntity root = row(null, "AppConfig", "default");
        AppConfigObjectEntity contactForm = row(root, "DataForm", "contactForm");
        AppConfigObjectEntity content = row(contactForm, "FormContent", "contactForm_content");
        AppConfigObjectEntity founded = row(content, "DataFormElement", "founded");
        row(founded, "ReloadOnChangeOf", "kind");
        AppConfigObjectEntity rule = row(founded, "VisibilityRule", "founded_visibility");
        row(rule, "VisibilityExpressionRef", "isOrganisation");
        AppConfigObjectEntity addresses = row(content, "Table", "addresses");
        row(addresses, "GridDataFormRef", "addressForm");
        row(addresses, "TableReloadOnChangeOf", "kind");
        AppConfigObjectEntity column = row(addresses, "GridTableColumn", "col_country");
        row(column, "GridTableColumnRendererRef", "countryCaption");
        AppConfigObjectEntity menu = row(root, "ViewNode", "addressList");
        row(menu, "ViewNodeDataFormRef", "addressForm");
        AppConfigObjectEntity otherForm = row(root, "DataForm", "otherForm");
        AppConfigObjectEntity otherContent = row(otherForm, "FormContent", "otherForm_content");
        AppConfigObjectEntity other = row(otherContent, "DataFormElement", "x");
        row(other, "ReloadOnChangeOf", "kind");

        Set<String> pieces = Set.of("DataFormElement", "Table");
        ConfigReferenceIndex index = ConfigReferenceIndex.build(rows,
                r -> r.getType() == null ? null : r.getType().getCode(), pieces::contains, metamodel);

        List<ConfigUse> formUses = index.uses("addressForm", null);
        assertEquals(2, formUses.size(), formUses.toString());
        ConfigUse table = formUses.get(0);
        assertEquals(ConfigReferenceIndex.FORM, table.kind());
        assertEquals("GridDataFormRef", table.typeCode());
        assertEquals("addresses", table.holderCode());
        assertEquals("contactForm", table.ownerCode());
        assertFalse(table.cleanedUp());
        assertEquals("ViewNode", formUses.get(1).ownerType());
        assertTrue(index.isFormUsed("addressForm"));
        assertFalse(index.isFormUsed("contactForm"));

        List<ConfigUse> rules = index.uses("isOrganisation", null);
        assertEquals(1, rules.size());
        assertEquals(ConfigReferenceIndex.EXPRESSION, rules.get(0).kind());
        assertEquals("founded", rules.get(0).holderCode());

        List<ConfigUse> renderers = index.uses("countryCaption", null);
        assertEquals(1, renderers.size());
        assertEquals(ConfigReferenceIndex.RENDERER, renderers.get(0).kind());
        assertEquals("col_country", renderers.get(0).holderCode());

        // a piece's uses: the reload entries of its own form, cleaned up with a delete
        List<ConfigUse> reloads = index.uses("kind", contactForm.getId());
        assertEquals(2, reloads.size(), reloads.toString());
        assertTrue(reloads.stream().allMatch(u -> u.cleanedUp() && u.kind().equals(ConfigReferenceIndex.RELOAD)));
        assertEquals(List.of("founded", "addresses"), reloads.stream().map(ConfigUse::holderCode).toList());
        assertEquals(1, index.uses("kind", otherForm.getId()).size());
        // without a form a code names no piece
        assertEquals(List.of(), index.uses("kind", null));
    }

    /**
     * Reload entries of every kind (formDesigner.md DS4.4, D2-23; phase D2a):
     * the reload types come from the descriptions; a Group's own reload entry
     * is a RELOAD use; the uses of a Group's code with a form include those
     * naming the Input inside it.
     */
    @Test
    void reloadEntriesOfEveryKindAndTheUsesOfAContainer() {
        MetamodelRegistry metamodel = MetamodelConfiguration.withStep3Kinds();
        assertEquals(Set.of("ReloadOnChangeOf", "TableReloadOnChangeOf", "GroupReloadOnChangeOf", "BoxReloadOnChangeOf",
                "TabsReloadOnChangeOf", "TabReloadOnChangeOf", "FormRefReloadOnChangeOf", "WizardReloadOnChangeOf",
                "StepReloadOnChangeOf"), metamodel.reloadTypes());
        AppConfigObjectEntity root = row(null, "AppConfig", "default");
        AppConfigObjectEntity form = row(root, "DataForm", "contactForm");
        AppConfigObjectEntity content = row(form, "FormContent", "contactForm_content");
        AppConfigObjectEntity group = row(content, "Group", "orgInfo");
        row(group, "GroupReloadOnChangeOf", "kind");
        AppConfigObjectEntity groupContent = row(group, "GroupContent", "orgInfo_content");
        row(groupContent, "DataFormElement", "lastName");
        AppConfigObjectEntity website = row(content, "DataFormElement", "website");
        row(website, "ReloadOnChangeOf", "lastName");

        ConfigReferenceIndex index = ConfigReferenceIndex.build(rows,
                r -> r.getType() == null ? null : r.getType().getCode(),
                Set.of("DataFormElement", "Group")::contains, metamodel);
        List<ConfigUse> kind = index.uses("kind", form.getId());
        assertEquals(1, kind.size(), kind.toString());
        assertEquals("GroupReloadOnChangeOf", kind.get(0).typeCode());
        assertEquals("orgInfo", kind.get(0).holderCode());
        List<ConfigUse> inGroup = index.uses("orgInfo", form.getId());
        assertEquals(1, inGroup.size(), inGroup.toString());
        assertEquals("lastName", inGroup.get(0).code(), "the use names the inner piece");
        assertEquals("website", inGroup.get(0).holderCode());
    }
}

package cyrodracs.testkit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The test-ID scheme of testing.md T4.2: the frontend's testId() builds the same strings. */
class TestIdsTest {

    @Test
    void listAndGridIds() {
        assertEquals("menu.contacts", TestIds.menu("contacts"));
        assertEquals("path.2", TestIds.path(2));
        assertEquals("grid.contacts", TestIds.grid("contacts"));
        assertEquals("grid.contacts.total", TestIds.total("contacts"));
        assertEquals("grid.contactForm.phones.row.7.number", TestIds.cell("contactForm.phones", 7, "number"));
        assertEquals("grid.contacts.row.7.delete", TestIds.rowAction("contacts", 7, "delete"));
        assertEquals("grid.contacts.page.next", TestIds.gridButton("contacts", "page.next"));
        assertEquals("sort.contacts.name", TestIds.sort("contacts", "name"));
        assertEquals("filter.contacts.name", TestIds.filter("contacts", "name"));
        assertEquals("resize.contacts.name", TestIds.resize("contacts", "name"));
    }

    @Test
    void formAndAdminIds() {
        assertEquals("form.contactForm", TestIds.form("contactForm"));
        assertEquals("form.contactForm.save", TestIds.formSave("contactForm"));
        assertEquals("form.contactForm.delete", TestIds.formDelete("contactForm"));
        assertEquals("form.tActions.action.tActionsSaveAgain", TestIds.formAction("tActions", "tActionsSaveAgain"));
        assertEquals("form.contactForm.tabs.contactForm_tabs", TestIds.formTabs("contactForm", "contactForm_tabs"));
        assertEquals("form.contactForm.tab.tabJobs", TestIds.formTab("contactForm", "tabJobs"));
        assertEquals("form.contactForm.tab.tabJobs.error", TestIds.formTabError("contactForm", "tabJobs"));
        assertEquals("form.contactForm.tab.tabJobs.content", TestIds.formTabContent("contactForm", "tabJobs"));
        assertEquals("form.contactForm.formRef.phones", TestIds.formRef("contactForm", "phones"));
        assertEquals("form.contactForm.formRef.phones.add", TestIds.formRefAdd("contactForm", "phones"));
        assertEquals("form.contactForm.formRef.phones.message", TestIds.formRefMessage("contactForm", "phones"));
        assertEquals("form.contactForm.formRef.phones.child.1", TestIds.formRefChild("contactForm", "phones", 1));
        assertEquals("form.contactForm.formRef.phones.child.1.remove", TestIds.formRefRemove("contactForm", "phones", 1));
        assertEquals("form.contactForm.formRef.phones.child.1.undo", TestIds.formRefUndo("contactForm", "phones", 1));
        assertEquals("field.contactForm.phones.0.number",
                TestIds.field(TestIds.formRefScope("contactForm", "phones", 0), "number"));
        assertEquals("grid.tTableSlots.tSlotsAddresses.action.tSlotsAddAnother",
                TestIds.tableAction("tTableSlots.tSlotsAddresses", "tSlotsAddAnother"));
        assertEquals("grid.tTableSlots.tSlotsAddresses.row.7.action.tSlotsOpen",
                TestIds.tableRowAction("tTableSlots.tSlotsAddresses", 7, "tSlotsOpen"));
        assertEquals("field.contactForm.name", TestIds.field("contactForm", "name"));
        assertEquals("field.contactForm.name.brokenBinding", TestIds.brokenBinding("contactForm", "name"));
        assertEquals("configIssues.item.0", TestIds.configIssue(0));
        assertEquals("configTree.node.dataForms", TestIds.configTreeNode("dataForms"));
    }
}

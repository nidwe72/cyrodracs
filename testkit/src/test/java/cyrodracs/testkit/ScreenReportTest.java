package cyrodracs.testkit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The parts of a timeout's report that need no browser (TK6, testing.md T8.2). */
class ScreenReportTest {

    @Test
    void operationNameFromTheRequestBody() {
        assertEquals("ViewData", ScreenReport.operation("{\"query\":\"query ViewData($code: String!) { viewData }\"}"));
        assertEquals("SaveFormData", ScreenReport.operation("{\"query\":\"mutation SaveFormData($input: X) { s }\"}"));
        assertEquals("unnamed {\"query\":\"query { appConfig { id } }\"}",
                ScreenReport.operation("{\"query\":\"query { appConfig { id } }\"}"));
        assertEquals("(no body)", ScreenReport.operation(null));
    }

    @Test
    void serverErrorOfAnAnswer() {
        assertNull(ScreenReport.serverError("ViewData", 200, "{\"data\":{\"viewData\":{}}}"));
        assertNull(ScreenReport.serverError("ViewData", 200, null));
        assertEquals("SaveFormData: could not save: UNIQUE constraint failed",
                ScreenReport.serverError("SaveFormData", 200,
                        "{\"errors\":[{\"message\":\"could not save: UNIQUE constraint failed\"}],\"data\":null}"));
        assertEquals("ViewData: HTTP 500 boom", ScreenReport.serverError("ViewData", 500, "boom"));
        assertNull(ScreenReport.serverError("ViewData", 200, "{\"errors\":[],\"data\":{}}"));
    }

    @Test
    void screenInOneLine() {
        String s = ScreenReport.summary(
                List.of("path.0", "path.1", "form.contactForm", "form.contactForm.save", "field.contactForm.name",
                        "grid.contactForm.addresses.row.3.street", "grid.contacts.total", "dialog.confirm"),
                List.of("Contacts", "Contact", "Name", "Unsaved changes"));
        assertEquals("form contactForm; lists/tables contactForm.addresses, contacts; a dialog is open;"
                + " 2 breadcrumb steps; texts [Contacts | Contact | Name | Unsaved changes]", s);
        assertEquals("no form open; texts []", ScreenReport.summary(List.of(), List.of()));
    }

    @Test
    void playwrightsMessageWithoutItsDriverStack() {
        String raw = "Error {\n  message='Timeout 2000ms exceeded.\n  name='TimeoutError\n"
                + "  stack='TimeoutError: Timeout 2000ms exceeded.\n    at _ProgressController.run (coreBundle.js:13324:32)\n"
                + "    at DispatcherConnection.dispatch (coreBundle.js:20521:44)\n}\nCall log:\n"
                + "-   - waiting for getByTestId(\"no.such.id\") to be visible\n";
        assertEquals("Timeout 2000ms exceeded.\n  Call log:\n  waiting for getByTestId(\"no.such.id\") to be visible",
                UiTestExtension.message(raw));
        assertEquals("Timeout 15000ms exceeded.", UiTestExtension.message("Timeout 15000ms exceeded."));
        assertEquals("timeout", UiTestExtension.message(null));
    }
}

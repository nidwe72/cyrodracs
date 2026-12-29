package cyrodracs.testkit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GraphQl and ScreenConfig.load against a small local HTTP server standing
 * in for an app's backend (no browser, no framework): the request the
 * testkit sends, error handling, and how the configuration is read.
 */
class GraphQlServerTest {
    private HttpServer server;
    private volatile String reply;
    private volatile int status;
    private volatile JsonObject lastRequest;
    private String savedBackendUrl;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/graphql", ex -> {
            lastRequest = JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            byte[] body = reply.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        savedBackendUrl = System.getProperty("backend.url");
        System.setProperty("backend.url", "http://127.0.0.1:" + server.getAddress().getPort());
        status = 200;
    }

    @AfterEach
    void stop() {
        server.stop(0);
        if (savedBackendUrl == null) System.clearProperty("backend.url");
        else System.setProperty("backend.url", savedBackendUrl);
    }

    @Test
    void queryReturnsDataAndSendsVariables() {
        reply = "{\"data\":{\"contact\":{\"name\":\"Anna\"}}}";
        JsonObject data = GraphQl.query("query($id: ID) { contact(id: $id) { name } }", Map.of("id", 4));
        assertEquals("Anna", data.getAsJsonObject("contact").get("name").getAsString());
        assertTrue(lastRequest.get("query").getAsString().startsWith("query($id: ID)"));
        assertEquals(4, lastRequest.getAsJsonObject("variables").get("id").getAsInt());
    }

    @Test
    void graphQlErrorsFail() {
        reply = "{\"errors\":[{\"message\":\"boom\"}],\"data\":null}";
        AssertionError e = assertThrows(AssertionError.class, () -> GraphQl.query("{ x }", Map.of()));
        assertTrue(e.getMessage().contains("boom"), e.getMessage());
    }

    @Test
    void httpErrorFails() {
        status = 500;
        reply = "{}";
        AssertionError e = assertThrows(AssertionError.class, () -> GraphQl.query("{ x }", Map.of()));
        assertTrue(e.getMessage().contains("500"), e.getMessage());
    }

    @Test
    void unreachableBackendFails() {
        server.stop(0);
        AssertionError e = assertThrows(AssertionError.class, () -> GraphQl.query("{ x }", Map.of()));
        assertTrue(e.getMessage().contains("not reachable"), e.getMessage());
    }

    @Test
    void screenConfigReadsViewsFormsAndGrids() {
        reply = """
            {"data":{"appConfig":{
              "viewTree":[
                {"id":1,"code":"people","type":"GROUP","label":"People","dataFormRef":null,"allowAdd":false,
                 "tableColumns":[],
                 "children":[
                   {"id":2,"code":"contacts","type":"ENTITY_LIST","label":"Contacts","dataFormRef":"contactForm",
                    "allowAdd":true,"tableColumns":[{"key":"name"}],"children":[]}]}],
              "dataForms":[
                {"code":"contactForm","entity":"Contact","tree":{"v":1,"kind":"DataForm","id":5,
                  "code":"contactForm","entity":"Contact","ids":{"entity":6},
                  "content":{"kind":"FormContent","id":7,"code":"contactForm_content","children":[
                    {"kind":"DataFormElement","id":10,"code":"name","editor":"INPUT_STRING","binding":"name",
                     "mandatory":true,"editable":true,"ids":{"editor":11,"binding":12}},
                    {"kind":"Table","id":20,"code":"phones","entityProviderRef":"allPhones","editable":false,
                     "dataFormRef":"phoneForm","allowAdd":false,"parentReference":"contact",
                     "visibilityRule":{"kind":"VisibilityRule","id":21,"code":"phones_visibility",
                       "expressionRef":"hasPhones","negate":false},
                     "ids":{"dataFormRef":22},
                     "tableColumns":[{"kind":"TableColumn","id":30,"code":"col_number","key":"number",
                       "restrictByVisibleRows":true}]},
                    {"kind":"Card","id":40,"code":"note","children":[
                      {"kind":"DataFormElement","id":41,"code":"nested","editor":"INPUT_STRING",
                       "binding":"nested","editable":false}]},
                    {"kind":"DataFormElement","id":50,"code":"country","editor":"ENTITY_SELECT",
                     "binding":"address.country","mandatory":false,"editable":true,"options":["A","B"],
                     "editabilityRule":{"kind":"EditabilityRule","id":51,"code":"country_editability"}}]}},
                 "elements":[{"code":"ignored","type":"INPUT_STRING"}]},
                {"code":"phoneForm","entity":"Phone","tree":"{\\"v\\":1,\\"kind\\":\\"DataForm\\",\\"code\\":\\"phoneForm\\",\\"content\\":{\\"kind\\":\\"FormContent\\",\\"code\\":\\"phoneForm_content\\"}}"}]}}}
            """;
        ScreenConfig c = ScreenConfig.load();
        String query = lastRequest.get("query").getAsString();
        assertTrue(query.contains("children {"));
        assertTrue(query.contains("dataForms { code entity tree }"), query);
        assertFalse(query.contains("elements"), "the tree only, not the derived list: " + query);

        assertEquals(List.of("people", "contacts"), c.views().stream().map(ScreenConfig.View::code).toList());
        assertEquals(List.of("contacts"), c.entityLists().stream().map(ScreenConfig.View::code).toList());
        assertEquals("contacts", c.listOpening("contactForm").orElseThrow().code());
        assertTrue(c.listOpening("phoneForm").isEmpty());

        ScreenConfig.Form form = c.form("contactForm").orElseThrow();
        assertEquals("Contact", form.entity());
        assertTrue(c.form(null).isEmpty());
        // Inputs and Tables in tree order, also one nested in another piece; the derived list is not read
        assertEquals(List.of("name", "phones", "nested", "country"),
                form.elements().stream().map(ScreenConfig.Element::code).toList());
        ScreenConfig.Element name = form.element("name").orElseThrow();
        assertTrue(name.mandatory() && name.hasOwnBinding() && !name.isGrid() && name.editable());
        assertEquals("INPUT_STRING", name.type());
        assertFalse(name.hasVisibilityRule());
        assertEquals(List.of(), name.options());
        ScreenConfig.Element country = form.element("country").orElseThrow();
        assertFalse(country.hasOwnBinding());
        assertEquals("ENTITY_SELECT", country.type());
        assertTrue(country.hasEditabilityRule() && !country.mandatory());
        assertEquals(List.of("A", "B"), country.options());
        assertNull(country.dataFormRef());
        // a tree sent as a JSON string is read too; a form without fields has no elements
        assertTrue(c.form("phoneForm").orElseThrow().elements().isEmpty());

        assertEquals(1, c.grids().size());
        ScreenConfig.Grid grid = c.grids().get(0);
        assertEquals("contactForm.phones", grid.scope());
        assertTrue(grid.element().readOnly() && grid.element().hasVisibilityRule());
        assertEquals("contact", grid.element().parentReference());
        assertEquals("number", grid.element().columns().get(0).key());
        assertEquals("GRID", grid.element().type());
        assertEquals("phoneForm", grid.element().dataFormRef());
        assertFalse(grid.element().allowAdd());
        assertNull(grid.element().dataBinding());
    }

    @Test
    void aTableWithoutAllowAddAllowsAddingAndABackendWithoutTreesFailsClearly() {
        reply = """
            {"data":{"appConfig":{"viewTree":[],"dataForms":[
              {"code":"f","entity":"E","tree":{"v":1,"kind":"DataForm","code":"f","content":{"kind":"FormContent",
                "code":"f_content","children":[{"kind":"Table","id":1,"code":"t","editable":true}]}}}]}}}
            """;
        ScreenConfig.Element t = ScreenConfig.load().form("f").orElseThrow().element("t").orElseThrow();
        assertTrue(t.isGrid() && t.allowAdd() && !t.readOnly());
        assertTrue(t.columns().isEmpty());

        reply = """
            {"data":{"appConfig":{"viewTree":[],"dataForms":[{"code":"f","entity":"E","tree":null}]}}}
            """;
        AssertionError e = assertThrows(AssertionError.class, ScreenConfig::load);
        assertTrue(e.getMessage().contains("dataForms.tree"), e.getMessage());

        reply = """
            {"data":{"appConfig":{"viewTree":[],"dataForms":[{"code":"f","entity":"E","tree":{"v":2}}]}}}
            """;
        e = assertThrows(AssertionError.class, ScreenConfig::load);
        assertTrue(e.getMessage().contains("version"), e.getMessage());
    }
}

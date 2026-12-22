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
                {"code":"contactForm","entity":"Contact","elements":[
                  {"code":"name","type":"INPUT_STRING","dataBinding":"name","mandatory":true,"editable":true,
                   "allowAdd":false,"dataFormRef":null,"parentReference":null,"visibilityRule":null,
                   "editabilityRule":null,"tableColumns":[],"options":[]},
                  {"code":"phones","type":"GRID","dataBinding":"phones","mandatory":false,"editable":false,
                   "allowAdd":false,"dataFormRef":"phoneForm","parentReference":"contact",
                   "visibilityRule":{"__typename":"Rule"},"editabilityRule":null,
                   "tableColumns":[{"key":"number"}],"options":[]},
                  {"code":"country","type":"ENTITY_SELECT","dataBinding":"address.country","mandatory":false,
                   "editable":true,"allowAdd":false,"dataFormRef":null,"parentReference":null,
                   "visibilityRule":null,"editabilityRule":null,"tableColumns":[],"options":["A","B"]}]}]}}}
            """;
        ScreenConfig c = ScreenConfig.load();
        assertTrue(lastRequest.get("query").getAsString().contains("children {"));

        assertEquals(List.of("people", "contacts"), c.views().stream().map(ScreenConfig.View::code).toList());
        assertEquals(List.of("contacts"), c.entityLists().stream().map(ScreenConfig.View::code).toList());
        assertEquals("contacts", c.listOpening("contactForm").orElseThrow().code());
        assertTrue(c.listOpening("phoneForm").isEmpty());

        ScreenConfig.Form form = c.form("contactForm").orElseThrow();
        assertEquals("Contact", form.entity());
        assertTrue(c.form(null).isEmpty());
        ScreenConfig.Element name = form.element("name").orElseThrow();
        assertTrue(name.mandatory() && name.hasOwnBinding() && !name.isGrid());
        assertFalse(name.hasVisibilityRule());
        ScreenConfig.Element country = form.element("country").orElseThrow();
        assertFalse(country.hasOwnBinding());
        assertEquals(List.of("A", "B"), country.options());
        assertNull(country.dataFormRef());

        assertEquals(1, c.grids().size());
        ScreenConfig.Grid grid = c.grids().get(0);
        assertEquals("contactForm.phones", grid.scope());
        assertTrue(grid.element().readOnly() && grid.element().hasVisibilityRule());
        assertEquals("contact", grid.element().parentReference());
        assertEquals("number", grid.element().columns().get(0).key());
    }
}

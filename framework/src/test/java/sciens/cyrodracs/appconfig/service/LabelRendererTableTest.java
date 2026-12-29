package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The template table of the Java engine (`widgetLibrary.md` WG4.6): every
 * case of {@code widgets/template_cases.json} rendered by the
 * {@link LabelRenderer} on the case's data (a JSON map). Until phase 1a-8 of
 * renderables.md the web library ran a copy of it; the browser has no template
 * engine any more (R17 A), so the table is the Java engine's own, until the
 * templates themselves are removed.
 */
class LabelRendererTableTest {

    private final LabelRenderer renderer = new LabelRenderer();

    @TestFactory
    @SuppressWarnings("unchecked")
    List<DynamicTest> everyCaseOfTheSharedTable() throws Exception {
        Map<String, Object> table;
        try (InputStream in = getClass().getResourceAsStream("/widgets/template_cases.json")) {
            assertNotNull(in, "widgets/template_cases.json on the test class path");
            table = JsonMapper.builder().build().readValue(in, Map.class);
        }
        List<DynamicTest> tests = new ArrayList<>();
        for (Object o : (List<Object>) table.get("cases")) {
            Map<String, Object> c = (Map<String, Object>) o;
            String template = (String) c.get("template");
            Object data = c.get("data");
            String expected = (String) c.get("expected");
            tests.add(DynamicTest.dynamicTest((String) c.get("name"),
                    () -> assertEquals(expected, renderer.render(template, data), template)));
        }
        assertTrue(tests.size() > 20, "the table has cases");
        return tests;
    }
}

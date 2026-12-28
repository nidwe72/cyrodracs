package sciens.cyrodracs.metamodel;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The committed descriptor JSON equals the registry (metamodel.md MM7, S0-5;
 * check, don't sync). The docs tools read the file without a Maven run, so a
 * kind change must come with the file written anew: {@code tools/write-descriptors.sh}
 * (this test with {@code -Dmetamodel.write=true}).
 */
class DescriptorsJsonTest {

    static final String REGENERATE = "regenerate it: cyrodracs/tools/write-descriptors.sh"
            + " (./mvnw -q test -pl framework -Dtest=DescriptorsJsonTest -Dmetamodel.write=true"
            + " -Dsurefire.failIfNoSpecifiedTests=false), then commit it";

    @Test
    void theCommittedFileEqualsTheRegistry() throws Exception {
        String json = DescriptorsJson.of(MetamodelConfiguration.frameworkRegistry());
        Path file = Path.of(DescriptorsJson.COMMITTED_FILE);
        if (Boolean.getBoolean("metamodel.write")) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, json, StandardCharsets.UTF_8);
            System.out.println("Wrote " + file.toAbsolutePath());
            return;
        }
        assertTrue(Files.exists(file), DescriptorsJson.COMMITTED_FILE + " is missing; " + REGENERATE);
        assertEquals(json, Files.readString(file, StandardCharsets.UTF_8),
                DescriptorsJson.COMMITTED_FILE + " differs from the registry; " + REGENERATE);
    }

    @Test
    void theOutputIsStable() {
        assertEquals(DescriptorsJson.of(MetamodelConfiguration.frameworkRegistry()),
                DescriptorsJson.of(MetamodelConfiguration.frameworkRegistry()));
    }

    /** The plain export of configKinds (MM8, S0-4): only JSON values, the pilot with its properties. */
    @Test
    @SuppressWarnings("unchecked")
    void thePlainKindsHoldOnlyJsonValues() {
        List<Map<String, Object>> kinds = DescriptorsJson.kinds(MetamodelConfiguration.frameworkRegistry());
        kinds.forEach(DescriptorsJsonTest::assertPlain);

        Map<String, Object> renderer = kinds.stream().filter(k -> "EntityRenderer".equals(k.get("code")))
                .findFirst().orElseThrow();
        assertEquals("sciens.cyrodracs.appconfig.EntityRenderer", renderer.get("class"));
        assertEquals(Map.of("parent", "AppConfig", "fieldName", "entityRenderers", "collection", true),
                renderer.get("legacyPlace"));
        List<Map<String, Object>> properties = (List<Map<String, Object>>) renderer.get("properties");
        assertEquals(List.of("entityType", "template", "searchFields"),
                properties.stream().map(p -> p.get("name")).toList());
        Map<String, Object> entityType = properties.get(0);
        assertEquals("EntityRendererEntityType", entityType.get("typeCode"));
        assertEquals("java.lang.String", entityType.get("javaType"));
        assertEquals("entityType", entityType.get("valueSet"));
        assertNull(entityType.get("enumValues"));
        assertEquals(true, properties.get(2).get("multiValued"));
        List<Map<String, Object>> relations = (List<Map<String, Object>>) renderer.get("relations");
        assertEquals("sortFields", relations.get(0).get("name"));
        assertEquals(List.of("SortField"), relations.get(0).get("allowedKinds"));

        Map<String, Object> sortField = kinds.stream().filter(k -> "SortField".equals(k.get("code")))
                .findFirst().orElseThrow();
        Map<String, Object> direction = ((List<Map<String, Object>>) sortField.get("properties")).stream()
                .filter(p -> "direction".equals(p.get("name"))).findFirst().orElseThrow();
        assertEquals(List.of("ASC", "DESC"), direction.get("enumValues"));
    }

    private static void assertPlain(Object v) {
        if (v == null || v instanceof String || v instanceof Boolean || v instanceof Number) return;
        if (v instanceof Map<?, ?> m) {
            m.forEach((key, value) -> {
                if (!(key instanceof String)) fail("not a string key: " + key);
                assertPlain(value);
            });
            return;
        }
        if (v instanceof List<?> l) {
            l.forEach(DescriptorsJsonTest::assertPlain);
            return;
        }
        fail("not plain JSON data: " + v.getClass().getName() + " " + v);
    }
}

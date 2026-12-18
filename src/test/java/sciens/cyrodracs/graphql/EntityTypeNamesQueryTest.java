package sciens.cyrodracs.graphql;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import sciens.cyrodracs.appconfig.DataFormEntityType;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The query entityTypeNames serves the registry's names for the config editor's entity
 * drop-downs (separation phase S2b, R5-QB): alphabetical, the same names as the enum until
 * S2c deletes it, SOURCE_KEY_HISTORY included (EK).
 */
@SpringBootTest
class EntityTypeNamesQueryTest {

    @Autowired ExecutionGraphQlService graphQl;

    @SuppressWarnings("unchecked")
    private List<String> fetch() {
        var request = new DefaultExecutionGraphQlRequest(
                "{ entityTypeNames }", null, null, null, "entityTypeNames1", Locale.ROOT);
        ExecutionGraphQlResponse response = graphQl.execute(request).block();
        assertNotNull(response);
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        return (List<String>) response.<java.util.Map<String, Object>>getData().get("entityTypeNames");
    }

    @Test
    void namesAreAlphabetical() {
        List<String> names = fetch();
        assertFalse(names.isEmpty());
        assertEquals(names.stream().sorted().toList(), names);
    }

    @Test
    void namesEqualTheEnum() {
        List<String> enumNames = Arrays.stream(DataFormEntityType.values())
                .map(Enum::name).sorted().toList();
        assertEquals(enumNames, fetch());
    }

    @Test
    void namesContainSourceKeyHistory() {
        assertTrue(fetch().contains("SOURCE_KEY_HISTORY"));
    }
}

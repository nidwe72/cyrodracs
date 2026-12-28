package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.metamodel.DescriptorsJson;
import sciens.cyrodracs.metamodel.MetamodelRegistry;

import java.util.List;
import java.util.Map;

/**
 * The descriptors of the configured kinds for the web app (metamodel.md MM8,
 * S0-4): the same plain data as the committed {@code descriptors.json}.
 */
@Controller
public class MetamodelQueryController {

    private final List<Map<String, Object>> kinds;

    public MetamodelQueryController(MetamodelRegistry registry) {
        this.kinds = DescriptorsJson.kinds(registry); // the registry is fixed at start
    }

    /**
     * All kinds: code, class, legacy place, properties (type code, Java type,
     * default, required, value set, enum values), relations with their allowed
     * kinds and the expected type rows.
     */
    @QueryMapping
    public List<Map<String, Object>> configKinds() {
        return kinds;
    }
}

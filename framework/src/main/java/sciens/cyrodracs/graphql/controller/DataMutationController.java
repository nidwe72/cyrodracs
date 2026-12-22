package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.DataFormData;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.Map;

@Controller
public class DataMutationController {

    private final DataFormSaveService saveService;
    private final ViewDataService viewDataService;
    private final GridDataService gridDataService;

    public DataMutationController(DataFormSaveService saveService,
                                   ViewDataService viewDataService,
                                   GridDataService gridDataService) {
        this.saveService = saveService;
        this.viewDataService = viewDataService;
        this.gridDataService = gridDataService;
    }

    @MutationMapping
    public Map<String, Object> saveDataFormData(@Argument Map<String, Object> input) {
        try {
            DataFormData saved = saveService.save(DataFormDataInputs.toData(input));
            return Map.of("success", true, "data", saved);
        } catch (Exception e) {
            return Map.of("success", false, "error", e.getMessage() != null ? e.getMessage() : "Unknown error",
                    "dataFormCode", input.getOrDefault("dataFormCode", ""));
        }
    }

    @MutationMapping
    public boolean deleteViewEntity(@Argument String viewNodeCode, @Argument Long id) {
        viewDataService.delete(viewNodeCode, id);
        return true;
    }

    @MutationMapping
    public boolean deleteGridEntity(@Argument String dataFormCode, @Argument String elementCode, @Argument Long entityId) {
        gridDataService.deleteGridEntity(dataFormCode, elementCode, entityId);
        return true;
    }
}

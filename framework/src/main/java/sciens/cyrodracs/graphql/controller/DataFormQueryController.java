package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.*;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.EntitySelectService;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Controller
public class DataFormQueryController {

    private final DataFormEvaluationService evaluationService;
    private final DataFormPersistenceService persistenceService;
    private final EntitySelectService entitySelectService;

    public DataFormQueryController(DataFormEvaluationService evaluationService,
                                    DataFormPersistenceService persistenceService,
                                    EntitySelectService entitySelectService) {
        this.evaluationService = evaluationService;
        this.persistenceService = persistenceService;
        this.entitySelectService = entitySelectService;
    }

    /** The matches of a searchable reference field (`filteredEntitySelect.md` F9). */
    @QueryMapping
    public EntitySelectCandidates entitySelectCandidates(@Argument Map<String, Object> input) {
        Long entityId = input.get("entityId") != null ? ((Number) input.get("entityId")).longValue() : null;
        Integer size = input.get("size") != null ? ((Number) input.get("size")).intValue() : null;
        return entitySelectService.candidatesFor((String) input.get("dataFormCode"),
                (String) input.get("elementCode"), entityId, formState(input),
                (String) input.get("term"), size);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> formState(Map<String, Object> input) {
        List<Map<String, String>> entries = (List<Map<String, String>>) input.get("formState");
        if (entries == null) return Map.of();
        Map<String, String> state = new java.util.HashMap<>();
        for (Map<String, String> e : entries) state.put(e.get("key"), e.get("value"));
        return state;
    }

    /**
     * The check of a form without saving (FC1, `validity.md` VR3): the same
     * input as the save, every message of the record as it would be saved.
     */
    @QueryMapping
    public List<ValidityResult> checkDataForm(@Argument Map<String, Object> input) {
        return persistenceService.check(DataFormDataInputs.toData(input));
    }

    @QueryMapping
    public DataFormData dataFormData(@Argument String dataFormCode, @Argument Long entityId) {
        return persistenceService.load(dataFormCode, entityId);
    }

    /** The values a new record starts with: the entity's defaults (FB2, `dataForms.md` DF1.1). */
    @QueryMapping
    public DataFormData dataFormDefaults(@Argument String dataFormCode) {
        return persistenceService.loadDefaults(dataFormCode);
    }

    @QueryMapping
    public Map<String, Object> evaluateDataForm(@Argument Map<String, Object> input) {
        String dataFormCode = (String) input.get("dataFormCode");
        Long entityId = input.get("entityId") != null ? ((Number) input.get("entityId")).longValue() : null;
        String changedElement = (String) input.get("changedElement");

        @SuppressWarnings("unchecked")
        List<Map<String, String>> formStateEntries = (List<Map<String, String>>) input.getOrDefault("formState", List.of());
        Map<String, String> formState = formStateEntries.stream()
                .collect(Collectors.toMap(e -> e.get("key"), e -> e.get("value")));

        @SuppressWarnings("unchecked")
        List<String> locked = (List<String>) input.getOrDefault("lockedElements", List.of());
        Map<String, ElementState> result = evaluationService.evaluate(
                dataFormCode, entityId, changedElement, formState,
                locked == null ? java.util.Set.of() : new java.util.HashSet<>(locked));

        // Convert Map<String, ElementState> → List<ElementStateEntry>
        List<Map<String, Object>> elements = result.entrySet().stream()
                .map(e -> Map.<String, Object>of("key", e.getKey(), "value", e.getValue()))
                .toList();

        return Map.of("elements", elements);
    }
}

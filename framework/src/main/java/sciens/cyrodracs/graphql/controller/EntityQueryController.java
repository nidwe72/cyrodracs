package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.BindingProposalResponse;
import sciens.cyrodracs.appconfig.ConfigReferenceIndex;
import sciens.cyrodracs.appconfig.ProviderListPage;
import sciens.cyrodracs.appconfig.service.DataBindingService;
import sciens.cyrodracs.appconfig.service.ProviderListService;
import sciens.cyrodracs.appconfig.service.RecordPickerService;

import java.util.List;
import java.util.Map;

@Controller
public class EntityQueryController {

    private final ProviderListService providerLists;
    private final DataBindingService dataBindingService;
    private final RecordPickerService recordPicker;
    private final AppConfigStore store;
    private final sciens.cyrodracs.appconfig.service.StepHurtService stepHurt;
    private final sciens.cyrodracs.appconfig.service.ConfigChoiceService choices;

    public EntityQueryController(ProviderListService providerLists,
                                  DataBindingService dataBindingService,
                                  RecordPickerService recordPicker,
                                  AppConfigStore store,
                                  sciens.cyrodracs.appconfig.service.StepHurtService stepHurt,
                                  sciens.cyrodracs.appconfig.service.ConfigChoiceService choices) {
        this.stepHurt = stepHurt;
        this.choices = choices;
        this.providerLists = providerLists;
        this.dataBindingService = dataBindingService;
        this.recordPicker = recordPicker;
        this.store = store;
    }

    /**
     * The generic list query (`widgetLibrary.md` WG5.2): a list asked by
     * provider and renderer code, with search and page. A refused list
     * (unknown name, renderer that does not fit, …) is a BAD_REQUEST error.
     */
    @QueryMapping
    public ProviderListPage providerList(@Argument Map<String, Object> input) {
        return providerLists.list((String) input.get("provider"), (String) input.get("renderer"),
                (String) input.get("search"), (Integer) input.get("page"), (Integer) input.get("size"));
    }

    /**
     * An unknown entity type name is answered with a BAD_REQUEST error naming it (S2c).
     * Since phase D1a (formDesigner.md DS3.6, DS6.2) also for a form: {@code formCode}
     * marks what its Inputs and Tables show already and gives the entity type when
     * none is named.
     */
    @QueryMapping
    public BindingProposalResponse bindingProposals(@Argument String entityType, @Argument String prefix,
                                                    @Argument String formCode) {
        return dataBindingService.getProposals(entityType, prefix != null ? prefix : "", formCode);
    }

    /**
     * The records of an entity type for the designer's record picker
     * (formDesigner.md DS3.5, DS6.2; phase D1a), each labelled by a renderer
     * of the entity type, else "#id"; see RecordPickerService.
     */
    @QueryMapping
    public ProviderListPage records(@Argument String entityType, @Argument String search, @Argument Integer page,
                                    @Argument Integer size, @Argument String renderer) {
        return recordPicker.records(entityType, search, page, size, renderer);
    }

    /**
     * Who uses a code (formDesigner.md DS6.3, DS4.4, DS4.8; phase D1a): with
     * {@code formId} the uses of a piece of that form (its reload entries),
     * without it the uses of a form's, provider's, renderer's or expression's
     * code; from the reference index of the live configuration.
     */
    @QueryMapping
    public List<ConfigReferenceIndex.ConfigUse> configUses(@Argument String code, @Argument Long formId) {
        return store.getReferences().uses(code, formId);
    }

    /**
     * The stored records a designer step would empty (formDesigner.md DS4.19,
     * FD48 A, FD49 A, FD66 A; phase D2a, item a6); see StepHurtService.
     */
    @QueryMapping
    @SuppressWarnings("unchecked")
    public sciens.cyrodracs.appconfig.StepHurt recordsAStepWouldHurt(@Argument Map<String, Object> input) {
        return stepHurt.recordsAStepWouldHurt(new sciens.cyrodracs.appconfig.service.StepHurtService.Input(
                (String) input.get("formCode"), ids(input.get("nodeIds")), (List<String>) input.get("bindings"),
                id(input.get("parentId")), (String) input.get("slot"), id(input.get("containerId")),
                (String) input.get("expressionRef"), (String) input.get("path"), (Boolean) input.get("not"),
                id(input.get("formRefId")), (Integer) input.get("min"), (Integer) input.get("max")));
    }

    /** The codes a property naming a form, provider, renderer or expression may take (D2-19; phase D2a). */
    @QueryMapping
    public List<String> configChoices(@Argument String refersTo, @Argument Long ownerId) {
        return sciens.cyrodracs.appconfig.ConfigChoices.of(store.getAppConfig(), refersTo, ownerId);
    }

    /**
     * The choices of one property with a grey line each (formDesigner.md DS4.9,
     * DS4.10, DS4.21; FD84 A, FD87 D; phase D4a, K1); see ConfigChoiceService.
     */
    @QueryMapping
    public List<sciens.cyrodracs.appconfig.ConfigChoice> configChoiceList(@Argument String kind, @Argument String property,
                                                                         @Argument Long formId, @Argument Long pieceId,
                                                                         @Argument String binding) {
        return choices.list(kind, property, formId, pieceId, binding);
    }

    private static Long id(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    private static List<Long> ids(Object o) {
        return o == null ? null : ((List<?>) o).stream().map(EntityQueryController::id).toList();
    }
}

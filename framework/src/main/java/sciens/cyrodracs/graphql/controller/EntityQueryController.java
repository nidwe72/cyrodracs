package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.BindingProposalResponse;
import sciens.cyrodracs.appconfig.ProviderListPage;
import sciens.cyrodracs.appconfig.service.DataBindingService;
import sciens.cyrodracs.appconfig.service.ProviderListService;

import java.util.Map;

@Controller
public class EntityQueryController {

    private final ProviderListService providerLists;
    private final DataBindingService dataBindingService;

    public EntityQueryController(ProviderListService providerLists,
                                  DataBindingService dataBindingService) {
        this.providerLists = providerLists;
        this.dataBindingService = dataBindingService;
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

    /** An unknown entity type name is answered with a BAD_REQUEST error naming it (S2c). */
    @QueryMapping
    public BindingProposalResponse bindingProposals(@Argument String entityType, @Argument String prefix) {
        return dataBindingService.getProposals(entityType, prefix != null ? prefix : "");
    }
}

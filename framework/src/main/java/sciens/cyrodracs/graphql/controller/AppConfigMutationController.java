package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.appconfig.web.UpdateNodeRequest;

import java.util.List;
import java.util.Map;

@Controller
public class AppConfigMutationController {

    private final AppConfigMutationService mutationService;
    private final AppConfigStore store;
    private final AppConfigObjectRepository objectRepo;
    private final AppConfigChangeService changes;

    public AppConfigMutationController(AppConfigMutationService mutationService,
                                        AppConfigStore store,
                                        AppConfigObjectRepository objectRepo,
                                        AppConfigChangeService changes) {
        this.mutationService = mutationService;
        this.store = store;
        this.objectRepo = objectRepo;
        this.changes = changes;
    }

    /**
     * Every mutation runs as one change: written, checked and swapped in
     * together, or rejected and rolled back (AppConfigChangeService).
     */
    private AppConfig change(Runnable work) {
        changes.apply(work);
        return store.getAppConfig();
    }

    // ── Fine-grained node operations ────────────────────────────

    @MutationMapping
    public AppConfig addAppConfigNode(@Argument Map<String, Object> input) {
        return change(() -> mutationService.addNode(new AddNodeRequest(
                input.get("parentObjectId") != null ? ((Number) input.get("parentObjectId")).longValue() : null,
                (String) input.get("typeCode"),
                (String) input.get("code"),
                (String) input.get("enumValue")
        )));
    }

    @MutationMapping
    public AppConfig updateAppConfigNode(@Argument Long id, @Argument Map<String, Object> input) {
        return change(() -> mutationService.updateNode(id, new UpdateNodeRequest(
                (String) input.get("code"),
                (String) input.get("enumValue")
        )));
    }

    @MutationMapping
    public AppConfig copyAppConfigNode(@Argument Long id, @Argument String newCode) {
        return change(() -> mutationService.copyNode(id, newCode));
    }

    @MutationMapping
    public AppConfig deleteAppConfigNode(@Argument Long id) {
        return change(() -> mutationService.deleteNode(id));
    }

    /**
     * Sets single-value children of a node in one change (bug-fix plan B3);
     * an empty value deletes the child. The config editor saves every node
     * kind through this.
     */
    @MutationMapping
    @SuppressWarnings("unchecked")
    public AppConfig setAppConfigChildValues(@Argument Map<String, Object> input) {
        Long id = ((Number) input.get("id")).longValue();
        String code = (String) input.get("code");
        List<ChildValue> values = ((List<Map<String, Object>>) input.get("values")).stream()
                .map(v -> new ChildValue((String) v.get("typeCode"), (String) v.get("code"),
                        (String) v.get("enumValue")))
                .toList();
        return change(() -> mutationService.setChildValues(id, code, values));
    }

    // ── Coarse-grained operations ───────────────────────────────

    @MutationMapping
    public AppConfig addDataFormElement(@Argument Map<String, Object> input) {
        Long parentFormId = ((Number) input.get("parentFormId")).longValue();
        String code = (String) input.get("code");
        String type = (String) input.get("type");
        boolean editable = Boolean.TRUE.equals(input.get("editable"));

        return change(() -> {
            mutationService.addNode(new AddNodeRequest(parentFormId, "DataFormElement", code, null));
            var parent = objectRepo.findById(parentFormId).orElseThrow();
            var element = objectRepo.findByParentObject(parent).stream()
                    .filter(e -> e.getType() != null && "DataFormElement".equals(e.getType().getCode())
                            && code.equals(e.getCode()))
                    .reduce((first, second) -> second).orElse(null);
            if (element == null) return;
            if (type != null) {
                mutationService.addNode(new AddNodeRequest(element.getId(), "DataFormElementType", code + "_type", type));
            }
            if (editable) {
                mutationService.setChildValues(element.getId(), null,
                        List.of(new ChildValue("Editable", "true", null)));
            }
        });
    }

    @MutationMapping
    public AppConfig updateDataFormElementFull(@Argument Map<String, Object> input) {
        Long elementId = ((Number) input.get("elementId")).longValue();
        String code = (String) input.get("code");
        String type = (String) input.get("type");
        String dataBinding = (String) input.get("dataBinding");
        String entityProviderRef = (String) input.get("entityProviderRef");
        String entityRendererRef = (String) input.get("entityRendererRef");

        String elementCode = code != null ? code : objectRepo.findById(elementId).orElseThrow().getCode();

        return change(() -> {
            if (code != null) mutationService.updateNode(elementId, new UpdateNodeRequest(code, null));
            if (type != null) upsertChild(elementId, "DataFormElementType", elementCode + "_type", type);
            if (dataBinding != null) upsertChild(elementId, "DataBinding", dataBinding, null);
            if (entityProviderRef != null) upsertChild(elementId, "EntityProviderRef", entityProviderRef, null);
            if (entityRendererRef != null) upsertChild(elementId, "EntityRendererRef", entityRendererRef, null);
        });
    }

    @MutationMapping
    public AppConfig updateDataForm(@Argument Map<String, Object> input) {
        Long formId = ((Number) input.get("formId")).longValue();
        String code = (String) input.get("code");
        String entity = (String) input.get("entity");

        String formCode = code != null ? code : objectRepo.findById(formId).orElseThrow().getCode();

        return change(() -> {
            if (code != null) mutationService.updateNode(formId, new UpdateNodeRequest(code, null));
            if (entity != null) upsertChild(formId, "DataFormEntityType", formCode + "_entity", entity);
        });
    }

    @MutationMapping
    public AppConfig updateEntityProvider(@Argument Map<String, Object> input) {
        Long providerId = ((Number) input.get("providerId")).longValue();
        String code = (String) input.get("code");
        String entityType = (String) input.get("entityType");

        String providerCode = code != null ? code : objectRepo.findById(providerId).orElseThrow().getCode();

        return change(() -> {
            if (code != null) mutationService.updateNode(providerId, new UpdateNodeRequest(code, null));
            if (entityType != null) upsertChild(providerId, "EntityProviderEntityType", providerCode + "_entityType", entityType);
        });
    }

    @MutationMapping
    public AppConfig updateEntityRenderer(@Argument Map<String, Object> input) {
        Long rendererId = ((Number) input.get("rendererId")).longValue();
        String code = (String) input.get("code");
        String entityType = (String) input.get("entityType");
        String template = (String) input.get("template");

        String rendererCode = code != null ? code : objectRepo.findById(rendererId).orElseThrow().getCode();

        return change(() -> {
            if (code != null) mutationService.updateNode(rendererId, new UpdateNodeRequest(code, null));
            if (entityType != null) upsertChild(rendererId, "EntityRendererEntityType", rendererCode + "_entityType", entityType);
            if (template != null) upsertChild(rendererId, "EntityRendererTemplate", template, null);
        });
    }

    // ── Helper ──────────────────────────────────────────────────

    /** Sets one single-value child (an empty value deletes it); see setChildValues. */
    private void upsertChild(Long parentId, String typeCode, String code, String enumValue) {
        mutationService.setChildValues(parentId, null, List.of(new ChildValue(typeCode, code, enumValue)));
    }
}

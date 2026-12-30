package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.ConfigEdit;
import sciens.cyrodracs.appconfig.service.ConfigEditLog;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.appconfig.web.InsertChild;
import sciens.cyrodracs.appconfig.web.UpdateNodeRequest;

import java.util.List;
import java.util.Map;

@Controller
public class AppConfigMutationController {

    private final AppConfigMutationService mutationService;
    private final AppConfigStore store;
    private final AppConfigObjectRepository objectRepo;
    private final AppConfigChangeService changes;
    private final ConfigEditLog editLog;

    public AppConfigMutationController(AppConfigMutationService mutationService,
                                        AppConfigStore store,
                                        AppConfigObjectRepository objectRepo,
                                        AppConfigChangeService changes,
                                        ConfigEditLog editLog) {
        this.editLog = editLog;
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

    /**
     * A change as one step of an editor session (renderables.md RN7.3,
     * formDesigner.md DS5.3–DS5.5; phase 1b-6): the optional argument
     * {@code edit} names the session, the version the step was made on and
     * the step's name; without it the change runs as before.
     */
    private AppConfig change(Map<String, Object> edit, String step, Runnable work) {
        ConfigEdit e = ConfigEdit.of(edit);
        changes.apply(work, e == null ? null : e.named(step));
        return store.getAppConfig();
    }

    private static ConfigEdit required(Map<String, Object> edit) {
        ConfigEdit e = ConfigEdit.of(edit);
        if (e == null) throw new IllegalArgumentException("An editor session is needed (edit.session)");
        return e;
    }

    // ── Fine-grained node operations ────────────────────────────

    @MutationMapping
    public AppConfig addAppConfigNode(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        return change(edit, "addAppConfigNode", () -> mutationService.addNode(new AddNodeRequest(
                input.get("parentObjectId") != null ? ((Number) input.get("parentObjectId")).longValue() : null,
                (String) input.get("typeCode"),
                (String) input.get("code"),
                (String) input.get("enumValue")
        )));
    }

    @MutationMapping
    public AppConfig updateAppConfigNode(@Argument Long id, @Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        return change(edit, "updateAppConfigNode", () -> mutationService.updateNode(id, new UpdateNodeRequest(
                (String) input.get("code"),
                (String) input.get("enumValue")
        )));
    }

    @MutationMapping
    public AppConfig copyAppConfigNode(@Argument Long id, @Argument String newCode, @Argument Map<String, Object> edit) {
        return change(edit, "copyAppConfigNode", () -> mutationService.copyNode(id, newCode));
    }

    @MutationMapping
    public AppConfig deleteAppConfigNode(@Argument Long id, @Argument Map<String, Object> edit) {
        return change(edit, "deleteAppConfigNode", () -> mutationService.deleteNode(id));
    }

    /**
     * Sets single-value children of a node in one change (bug-fix plan B3);
     * an empty value deletes the child. The config editor saves every node
     * kind through this.
     */
    @MutationMapping
    @SuppressWarnings("unchecked")
    public AppConfig setAppConfigChildValues(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        Long id = ((Number) input.get("id")).longValue();
        String code = (String) input.get("code");
        List<ChildValue> values = ((List<Map<String, Object>>) input.get("values")).stream()
                .map(v -> new ChildValue((String) v.get("typeCode"), (String) v.get("code"),
                        (String) v.get("enumValue")))
                .toList();
        return change(edit, "setAppConfigChildValues", () -> mutationService.setChildValues(id, code, values));
    }

    // ── Coarse-grained operations ───────────────────────────────

    @MutationMapping
    public AppConfig updateDataFormElementFull(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        Long elementId = ((Number) input.get("elementId")).longValue();
        String code = (String) input.get("code");
        String type = (String) input.get("type");
        String dataBinding = (String) input.get("dataBinding");
        String entityProviderRef = (String) input.get("entityProviderRef");
        String entityRendererRef = (String) input.get("entityRendererRef");

        String elementCode = code != null ? code : objectRepo.findById(elementId).orElseThrow().getCode();

        return change(edit, "updateDataFormElementFull", () -> {
            if (code != null) mutationService.updateNode(elementId, new UpdateNodeRequest(code, null));
            if (type != null) upsertChild(elementId, "DataFormElementType", elementCode + "_type", type);
            if (dataBinding != null) upsertChild(elementId, "DataBinding", dataBinding, null);
            if (entityProviderRef != null) upsertChild(elementId, "EntityProviderRef", entityProviderRef, null);
            if (entityRendererRef != null) upsertChild(elementId, "EntityRendererRef", entityRendererRef, null);
        });
    }

    @MutationMapping
    public AppConfig updateDataForm(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        Long formId = ((Number) input.get("formId")).longValue();
        String code = (String) input.get("code");
        String entity = (String) input.get("entity");

        String formCode = code != null ? code : objectRepo.findById(formId).orElseThrow().getCode();

        return change(edit, "updateDataForm", () -> {
            if (code != null) mutationService.updateNode(formId, new UpdateNodeRequest(code, null));
            if (entity != null) upsertChild(formId, "DataFormEntityType", formCode + "_entity", entity);
        });
    }

    @MutationMapping
    public AppConfig updateEntityProvider(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        Long providerId = ((Number) input.get("providerId")).longValue();
        String code = (String) input.get("code");
        String entityType = (String) input.get("entityType");

        String providerCode = code != null ? code : objectRepo.findById(providerId).orElseThrow().getCode();

        return change(edit, "updateEntityProvider", () -> {
            if (code != null) mutationService.updateNode(providerId, new UpdateNodeRequest(code, null));
            if (entityType != null) upsertChild(providerId, "EntityProviderEntityType", providerCode + "_entityType", entityType);
        });
    }

    @MutationMapping
    public AppConfig updateEntityRenderer(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        Long rendererId = ((Number) input.get("rendererId")).longValue();
        String code = (String) input.get("code");
        String entityType = (String) input.get("entityType");

        String rendererCode = code != null ? code : objectRepo.findById(rendererId).orElseThrow().getCode();

        return change(edit, "updateEntityRenderer", () -> {
            if (code != null) mutationService.updateNode(rendererId, new UpdateNodeRequest(code, null));
            if (entityType != null) upsertChild(rendererId, "EntityRendererEntityType", rendererCode + "_entityType", entityType);
        });
    }

    // ── The tree editor and its safety net (renderables.md RN7.3; phase 1b-6) ──

    /** Inserts a node at a position (formDesigner.md DS6.2); see AppConfigMutationService.insertNode. */
    @MutationMapping
    @SuppressWarnings("unchecked")
    public AppConfig insertConfigNode(@Argument Map<String, Object> input, @Argument Map<String, Object> edit) {
        Long parentId = ((Number) input.get("parentId")).longValue();
        Integer position = input.get("position") == null ? null : ((Number) input.get("position")).intValue();
        List<ChildValue> values = childValues(input.get("values"));
        List<InsertChild> children = insertChildren(input.get("children"));
        return change(edit, "insert " + input.get("typeCode") + " " + input.get("code"),
                () -> mutationService.insertNode(parentId, (String) input.get("slot"), (String) input.get("typeCode"),
                        (String) input.get("code"), position, values, children));
    }

    @SuppressWarnings("unchecked")
    private static List<ChildValue> childValues(Object raw) {
        return raw == null ? List.of() : ((List<Map<String, Object>>) raw).stream()
                .map(v -> new ChildValue((String) v.get("typeCode"), (String) v.get("code"),
                        (String) v.get("enumValue")))
                .toList();
    }

    /** The children of an insert (formDesigner.md DS6.2, phase D1a), nested. */
    @SuppressWarnings("unchecked")
    private static List<InsertChild> insertChildren(Object raw) {
        return raw == null ? List.of() : ((List<Map<String, Object>>) raw).stream()
                .map(c -> new InsertChild((String) c.get("typeCode"), (String) c.get("code"),
                        childValues(c.get("values")), insertChildren(c.get("children"))))
                .toList();
    }

    /** Moves a piece to a parent and position, renumbering the siblings (DS6.2); see AppConfigMutationService.moveNode. */
    @MutationMapping
    public AppConfig moveConfigNode(@Argument Long id, @Argument Long parentId, @Argument Integer position,
                                    @Argument Map<String, Object> edit) {
        return change(edit, "move", () -> mutationService.moveNode(id, parentId, position));
    }

    /**
     * Moves pieces into a parent's named slot (created when missing) at a
     * position, order kept, one step (formDesigner.md DS4.2; phase D2a, item
     * a3); see AppConfigMutationService.moveNodes.
     */
    @MutationMapping
    public AppConfig moveConfigNodes(@Argument List<Long> ids, @Argument Long parentId, @Argument String slot,
                                     @Argument Integer position, @Argument Map<String, Object> edit) {
        return change(edit, "move", () -> mutationService.moveNodes(ids, parentId, slot, position));
    }

    /** A Table to inline forms (kind FormRef) or back, one step (formDesigner.md DS4.17; phase D2a). */
    @MutationMapping
    public AppConfig changeConfigNodeKind(@Argument Long id, @Argument String kind, @Argument Map<String, Object> edit) {
        return change(edit, "change " + mutationService.codeOf(id) + " to " + ("FormRef".equals(kind) ? "inline forms" : "table"),
                () -> mutationService.changeKind(id, kind));
    }

    /** What changing a Table to inline forms or back would do (formDesigner.md DS4.17; phase D2a). */
    @org.springframework.graphql.data.method.annotation.QueryMapping
    public sciens.cyrodracs.appconfig.KindChange configKindChange(@Argument Long id, @Argument String kind) {
        return mutationService.kindChange(id, kind);
    }

    /** Undoes the session's newest step (formDesigner.md DS5.4, FD24 A). */
    @MutationMapping
    public AppConfig undoConfigEdit(@Argument Map<String, Object> edit) {
        changes.undoOrRedo(required(edit), true);
        return store.getAppConfig();
    }

    /** Redoes the session's next undone step (DS5.4). */
    @MutationMapping
    public AppConfig redoConfigEdit(@Argument Map<String, Object> edit) {
        changes.undoOrRedo(required(edit), false);
        return store.getAppConfig();
    }

    /** Puts the configuration back to the session's copy, all or nothing (DS5.3, FD23 A). */
    @MutationMapping
    public AppConfig restoreConfigEditSession(@Argument Map<String, Object> edit) {
        changes.restore(required(edit));
        return store.getAppConfig();
    }

    /** The editor was closed: the session's undo log ends (DS5.4, DS5.8). */
    @MutationMapping
    public Boolean endConfigEditSession(@Argument String session) {
        editLog.end(session);
        return true;
    }

    /** The session's copy time and its undo and redo steps (for the editor's tool row). */
    @QueryMapping
    public ConfigEditLog.ConfigEditSession configEditSession(@Argument String session) {
        return editLog.info(session);
    }

    // ── Helper ──────────────────────────────────────────────────

    /** Sets one single-value child (an empty value deletes it); see setChildValues. */
    private void upsertChild(Long parentId, String typeCode, String code, String enumValue) {
        mutationService.setChildValues(parentId, null, List.of(new ChildValue(typeCode, code, enumValue)));
    }
}

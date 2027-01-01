package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.appconfig.web.InsertChild;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * "Create list" for a select (formDesigner.md DS4.9; FD13 A, FD44 A, FD87 D;
 * phase D4a, K4): the mutation {@code createListFor(inputId)}. The designer
 * never picks a list by itself (FD87 D); this button creates what the Input
 * lacks, in one change:
 * <ul>
 *   <li>no list, or one that does not exist: a provider {@code all<Entity>s}
 *       ({@code allAddresses}; the smallest free number when taken) of the
 *       field's entity, sorted by its first text field ascending, set on the
 *       Input;</li>
 *   <li>no renderer, or one that does not exist: when the entity has no
 *       renderer, a renderer {@code <entity>Caption} showing that field (its
 *       search and sort field too); else the entity's first renderer by code;
 *       set on the Input.</li>
 * </ul>
 * Refused "the list exists" when the Input has both.
 */
@Service
public class ListForService {

    private final AppConfigMutationService mutations;
    private final AppConfigObjectRepository objectRepo;
    private final DataBindingService bindings;

    public ListForService(AppConfigMutationService mutations, AppConfigObjectRepository objectRepo,
                          DataBindingService bindings) {
        this.mutations = mutations;
        this.objectRepo = objectRepo;
        this.bindings = bindings;
    }

    /** What the Input lacks, for the step name: "create list allAddresses"; the refusal when nothing. */
    @Transactional(readOnly = true)
    public String stepName(Long inputId) {
        Plan plan = plan(inputId);
        List<String> parts = new ArrayList<>();
        if (plan.newProvider != null) parts.add("list " + plan.newProvider);
        if (plan.newRenderer != null) parts.add("renderer " + plan.newRenderer);
        return parts.isEmpty() ? "create list" : "create " + String.join(" and ", parts);
    }

    /** Creates what the Input lacks and sets it (part of the caller's change). */
    @Transactional
    public void createListFor(Long inputId) {
        Plan plan = plan(inputId);
        if (plan.provider == null && plan.renderer == null) {
            throw new AppConfigMutationService.ConfigChangeRejected("the list exists: " + plan.input.getCode()
                    + " has the list " + plan.currentProvider + " and the renderer " + plan.currentRenderer
                    + " (a structure rule)");
        }
        List<ChildValue> refs = new ArrayList<>();
        if (plan.newProvider != null) {
            List<InsertChild> children = new ArrayList<>();
            if (plan.field != null) {
                children.add(new InsertChild("SortField", "sortBy" + upperFirst(plan.field), List.of(
                        new ChildValue("SortFieldField", plan.field, null),
                        new ChildValue("SortDirection", "ASC", "ASC")), List.of()));
            }
            mutations.insertNode(plan.root.getId(), null, "EntityProvider", plan.newProvider, null,
                    List.of(new ChildValue("EntityProviderEntityType", plan.entity, plan.entity)), children);
        }
        if (plan.provider != null) refs.add(new ChildValue("EntityProviderRef", plan.provider, null));
        if (plan.newRenderer != null) {
            List<InsertChild> children = new ArrayList<>();
            if (plan.field != null) {
                children.add(new InsertChild("EntityRendererSearchField", plan.field, List.of(), List.of()));
                children.add(new InsertChild("EntityRendererSortField", "sortBy" + upperFirst(plan.field), List.of(
                        new ChildValue("EntityRendererSortFieldField", plan.field, null),
                        new ChildValue("EntityRendererSortFieldDirection", "ASC", "ASC")), List.of()));
                children.add(new InsertChild("Field", plan.field, List.of(new ChildValue("FieldPath", plan.field, null)),
                        List.of()));
            }
            mutations.insertNode(plan.root.getId(), null, "EntityRenderer", plan.newRenderer, null,
                    List.of(new ChildValue("EntityRendererEntityType", plan.entity, plan.entity)), children);
        }
        if (plan.renderer != null) refs.add(new ChildValue("EntityRendererRef", plan.renderer, null));
        mutations.setChildValues(inputId, null, refs);
    }

    /** provider / renderer: what to set (null: keep); newProvider / newRenderer: what to create first. */
    private static final class Plan {
        AppConfigObjectEntity input;
        AppConfigObjectEntity root;
        String entity;
        String field;
        String currentProvider;
        String currentRenderer;
        String provider;
        String renderer;
        String newProvider;
        String newRenderer;
    }

    private Plan plan(Long inputId) {
        Plan p = new Plan();
        p.input = objectRepo.findById(inputId).orElseThrow(() -> new IllegalArgumentException("Node not found: " + inputId));
        if (p.input.getType() == null || !"DataFormElement".equals(p.input.getType().getCode())) {
            throw new AppConfigMutationService.ConfigChangeRejected("a list is created for an Input, not for '"
                    + p.input.getCode() + "' (a structure rule)");
        }
        AppConfigObjectEntity form = mutations.ownerOf(p.input);
        String formEntity = form == null ? null : enumChild(form, "DataFormEntityType");
        String binding = codeChild(p.input, "DataBinding");
        p.entity = bindings.referencedEntity(formEntity, binding);
        if (p.entity == null) {
            throw new AppConfigMutationService.ConfigChangeRejected("'" + p.input.getCode() + "' is bound to "
                    + (binding == null ? "no field" : binding) + ", not to a related record: it needs no list (a structure rule)");
        }
        for (AppConfigObjectEntity r = p.input; r != null; r = r.getParentObject()) p.root = r;
        Set<String> providers = new HashSet<>();
        Set<String> renderers = new HashSet<>();
        List<String> entityRenderers = new ArrayList<>();
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(p.root)) {
            String type = c.getType() == null ? null : c.getType().getCode();
            if ("EntityProvider".equals(type)) providers.add(c.getCode());
            if ("EntityRenderer".equals(type)) {
                renderers.add(c.getCode());
                if (p.entity.equals(enumChild(c, "EntityRendererEntityType"))) entityRenderers.add(c.getCode());
            }
        }
        entityRenderers.sort(String.CASE_INSENSITIVE_ORDER);
        p.currentProvider = codeChild(p.input, "EntityProviderRef");
        p.currentRenderer = codeChild(p.input, "EntityRendererRef");
        p.field = bindings.firstTextField(p.entity);
        if (p.currentProvider == null || !providers.contains(p.currentProvider)) {
            p.newProvider = free(bindings.listCode(p.entity), providers);
            p.provider = p.newProvider;
        }
        if (p.currentRenderer == null || !renderers.contains(p.currentRenderer)) {
            if (entityRenderers.isEmpty()) {
                p.newRenderer = free(bindings.rendererCode(p.entity), renderers);
                p.renderer = p.newRenderer;
            } else {
                p.renderer = entityRenderers.get(0);
            }
        }
        return p;
    }

    private static String free(String code, Set<String> taken) {
        return taken.contains(code) ? AppConfigMutationService.freeCode(code, taken) : code;
    }

    private static String upperFirst(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private String codeChild(AppConfigObjectEntity row, String type) {
        AppConfigObjectEntity c = child(row, type);
        return c == null || c.getCode() == null || c.getCode().isBlank() ? null : c.getCode();
    }

    private String enumChild(AppConfigObjectEntity row, String type) {
        AppConfigObjectEntity c = child(row, type);
        return c == null ? null : c.getEnumValue() != null ? c.getEnumValue() : c.getCode();
    }

    private AppConfigObjectEntity child(AppConfigObjectEntity row, String type) {
        AppConfigObjectEntity found = null;
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(row)) {
            if (c.getType() != null && type.equals(c.getType().getCode()) && (found == null || c.getId() > found.getId())) {
                found = c;
            }
        }
        return found;
    }
}

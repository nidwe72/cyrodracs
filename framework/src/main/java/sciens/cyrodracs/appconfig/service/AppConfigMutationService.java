package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.appconfig.web.UpdateNodeRequest;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

@Service
public class AppConfigMutationService {

    private final AppConfigObjectRepository objectRepo;
    private final AppConfigTypeRepository typeRepo;
    private final EntityTypeRegistry entityTypes;

    /** Types whose value is an entity type name, checked against the registry before writing (S2c). */
    static final Set<String> ENTITY_TYPE_KINDS =
            Set.of("DataFormEntityType", "EntityProviderEntityType", "EntityRendererEntityType");

    public AppConfigMutationService(AppConfigObjectRepository objectRepo,
                                    AppConfigTypeRepository typeRepo,
                                    EntityTypeRegistry entityTypes) {
        this.objectRepo = objectRepo;
        this.typeRepo = typeRepo;
        this.entityTypes = entityTypes;
    }

    /**
     * An entity type name is text since S2c; a name the registry does not
     * know is refused here, before it is stored (an empty value is left to
     * the caller: it means "not set").
     */
    private void checkEntityTypeValue(AppConfigTypeEntity type, String enumValue) {
        if (enumValue != null && type != null && ENTITY_TYPE_KINDS.contains(type.getCode())) {
            entityTypes.requireKnown(enumValue);
        }
    }

    @Transactional
    public void addNode(AddNodeRequest request) {
        AppConfigTypeEntity type = typeRepo.findByCode(request.typeCode())
                .orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + request.typeCode()));

        checkEntityTypeValue(type, request.enumValue());
        AppConfigObjectEntity entity = new AppConfigObjectEntity();
        entity.setType(type);
        entity.setCode(request.code());
        entity.setEnumValue(request.enumValue());

        AppConfigObjectEntity parent = null;
        if (request.parentObjectId() != null) {
            parent = objectRepo.findById(request.parentObjectId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Parent object not found: " + request.parentObjectId()));
            entity.setParentObject(parent);
        }
        checkParentType(type, parent);

        objectRepo.save(entity);

        // Every form element has an explicit editability; new ones start
        // as not editable (F1)
        if ("DataFormElement".equals(type.getCode())) {
            typeRepo.findByCode("Editable").ifPresent(editableType -> {
                AppConfigObjectEntity editable = new AppConfigObjectEntity();
                editable.setType(editableType);
                editable.setCode("false");
                editable.setParentObject(entity);
                objectRepo.save(editable);
            });
        }
    }

    /**
     * A row's type must fit its parent's type (bug-fix plan B3): the type's
     * {@code parent_type}, or the same type when the parent type has a
     * {@code <Type>Children} collection (nested views and filter groups).
     * Only the type {@code AppConfig} has no parent.
     */
    public static boolean fitsParent(AppConfigTypeEntity type, AppConfigTypeEntity parentType,
                                     java.util.function.Function<String, Boolean> typeExists) {
        if (parentType == null) return "AppConfig".equals(type.getCode());
        if (type.getParentType() != null && type.getParentType().getId().equals(parentType.getId())) return true;
        return type.getCode().equals(parentType.getCode())
                && typeExists.apply(parentType.getCode() + "Children");
    }

    private void checkParentType(AppConfigTypeEntity type, AppConfigObjectEntity parent) {
        AppConfigTypeEntity parentType = parent == null ? null : parent.getType();
        if (!fitsParent(type, parentType, code -> typeRepo.findByCode(code).isPresent())) {
            throw new IllegalArgumentException("A " + type.getCode() + " cannot be added "
                    + (parent == null ? "without a parent"
                       : "under " + (parentType == null ? "a row without type" : parentType.getCode())
                         + " '" + parent.getCode() + "'"));
        }
    }

    /**
     * Sets single-value children of a node in one step (bug-fix plan B3):
     * for each value, the child row of that type is updated (when several
     * exist, the newest is kept and the others are removed), created, or,
     * for an empty value, deleted. {@code newCode} renames the node itself.
     * This is how the config editor saves a node; it needs no child ids.
     */
    @Transactional
    public void setChildValues(Long nodeId, String newCode, List<ChildValue> values) {
        AppConfigObjectEntity node = objectRepo.findById(nodeId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + nodeId));
        requireType(node);
        if (newCode != null && !newCode.equals(node.getCode())) {
            updateNode(nodeId, new UpdateNodeRequest(newCode, null));
        }
        for (ChildValue value : values) {
            String[] path = value.typeCode().split("/");
            AppConfigObjectEntity parent = node;
            for (int i = 0; i < path.length - 1; i++) {
                AppConfigObjectEntity step = singleChild(parent, path[i]);
                if (step == null) {
                    if (value.isDelete()) { parent = null; break; }
                    addNode(new AddNodeRequest(parent.getId(), path[i], node.getCode() + "_" + lowerFirst(path[i]), null));
                    step = singleChild(parent, path[i]);
                }
                parent = step;
            }
            if (parent == null) continue;
            setSingleChild(parent, path[path.length - 1], value);
            // An intermediate node without children left is removed with its last value
            if (path.length > 1 && value.isDelete() && objectRepo.findByParentObject(parent).isEmpty()) {
                objectRepo.delete(parent);
            }
        }
    }

    private void setSingleChild(AppConfigObjectEntity parent, String typeCode, ChildValue value) {
        AppConfigTypeEntity type = typeRepo.findByCode(typeCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + typeCode));
        if (type.isCollection()) {
            throw new IllegalArgumentException(typeCode + " holds a list; it cannot be set as one value");
        }
        if (!value.isDelete()) checkEntityTypeValue(type, value.enumValue());
        List<AppConfigObjectEntity> existing = childrenOfType(parent, typeCode);
        if (value.isDelete()) {
            existing.forEach(this::deleteRecursive);
            return;
        }
        if (existing.isEmpty()) {
            String code = value.code() != null ? value.code() : parent.getCode() + "_" + lowerFirst(typeCode);
            addNode(new AddNodeRequest(parent.getId(), typeCode, code, value.enumValue()));
            return;
        }
        // Keep the newest row (the one the tree builder uses), drop older duplicates
        AppConfigObjectEntity keep = existing.get(existing.size() - 1);
        existing.subList(0, existing.size() - 1).forEach(this::deleteRecursive);
        if (value.code() != null) keep.setCode(value.code());
        if (value.enumValue() != null) keep.setEnumValue(value.enumValue());
        objectRepo.save(keep);
    }

    private AppConfigObjectEntity singleChild(AppConfigObjectEntity parent, String typeCode) {
        List<AppConfigObjectEntity> rows = childrenOfType(parent, typeCode);
        return rows.isEmpty() ? null : rows.get(rows.size() - 1);
    }

    private List<AppConfigObjectEntity> childrenOfType(AppConfigObjectEntity parent, String typeCode) {
        return objectRepo.findByParentObject(parent).stream()
                .filter(c -> c.getType() != null && typeCode.equals(c.getType().getCode()))
                .sorted(Comparator.comparing(AppConfigObjectEntity::getId))
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    private static String lowerFirst(String s) {
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    @Transactional
    public void deleteNode(Long id) {
        AppConfigObjectEntity entity = objectRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
        if (entity.getType() != null
                && "DataFormElement".equals(entity.getType().getCode())
                && entity.getParentObject() != null) {
            cascadeReloadOnChangeOfDelete(entity.getParentObject(), entity.getCode());
        }
        deleteRecursive(entity);
    }

    /**
     * When a DataFormElement is deleted, removes the ReloadOnChangeOf
     * entries of its sibling elements that name it; otherwise they would
     * point to nothing (bug-fix plan B1).
     */
    private void cascadeReloadOnChangeOfDelete(AppConfigObjectEntity parentForm, String deletedCode) {
        for (AppConfigObjectEntity sibling : objectRepo.findByParentObject(parentForm)) {
            if (sibling.getType() == null || !"DataFormElement".equals(sibling.getType().getCode())) continue;
            for (AppConfigObjectEntity child : objectRepo.findByParentObject(sibling)) {
                if (child.getType() != null
                        && "ReloadOnChangeOf".equals(child.getType().getCode())
                        && deletedCode.equals(child.getCode())) {
                    objectRepo.delete(child);
                }
            }
        }
    }

    @Transactional
    public void updateNode(Long id, UpdateNodeRequest request) {
        AppConfigObjectEntity entity = objectRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
        requireType(entity);

        checkEntityTypeValue(entity.getType(), request.enumValue());
        String oldCode = entity.getCode();
        String newCode = request.code();
        if (newCode != null && newCode.isBlank() && entity.getEnumValue() == null
                && entity.getType() != null && entity.getType().isCollection()) {
            throw new IllegalArgumentException("The code of a " + entity.getType().getCode()
                    + " must not be empty");
        }

        if (newCode != null) entity.setCode(newCode);
        if (request.enumValue() != null) entity.setEnumValue(request.enumValue());
        objectRepo.save(entity);

        // Cascade rename: if a DataFormElement code changed, update ReloadOnChangeOf
        // references in sibling elements within the same DataForm
        if (newCode != null && !newCode.equals(oldCode)
                && entity.getType() != null
                && "DataFormElement".equals(entity.getType().getCode())
                && entity.getParentObject() != null) {
            cascadeReloadOnChangeOfRename(entity.getParentObject(), oldCode, newCode);
        }
    }

    /**
     * When a DataFormElement is renamed, updates all ReloadOnChangeOf entries
     * in sibling elements that reference the old code.
     */
    private void cascadeReloadOnChangeOfRename(AppConfigObjectEntity parentForm,
                                                String oldCode, String newCode) {
        List<AppConfigObjectEntity> siblings = objectRepo.findByParentObject(parentForm);
        for (AppConfigObjectEntity sibling : siblings) {
            if (sibling.getType() == null || !"DataFormElement".equals(sibling.getType().getCode())) continue;
            List<AppConfigObjectEntity> children = objectRepo.findByParentObject(sibling);
            for (AppConfigObjectEntity child : children) {
                if (child.getType() != null && "ReloadOnChangeOf".equals(child.getType().getCode())
                        && oldCode.equals(child.getCode())) {
                    child.setCode(newCode);
                    objectRepo.save(child);
                }
            }
        }
    }

    @Transactional
    public Long copyNode(Long sourceId, String newCode) {
        AppConfigObjectEntity source = objectRepo.findById(sourceId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + sourceId));
        AppConfigObjectEntity copy = copyRecursive(source, source.getParentObject(), newCode);
        return copy.getId();
    }

    private AppConfigObjectEntity copyRecursive(AppConfigObjectEntity source,
                                                 AppConfigObjectEntity newParent,
                                                 String overrideCode) {
        requireType(source);
        AppConfigObjectEntity copy = new AppConfigObjectEntity();
        copy.setType(source.getType());
        copy.setCode(overrideCode != null ? overrideCode : source.getCode());
        copy.setEnumValue(source.getEnumValue());
        copy.setParentObject(newParent);
        copy = objectRepo.save(copy);

        List<AppConfigObjectEntity> children = objectRepo.findByParentObject(source);
        for (AppConfigObjectEntity child : children) {
            copyRecursive(child, copy, null);
        }
        return copy;
    }

    /**
     * A row whose type row is missing (MISSING_TYPE, FB11) can only be deleted: editing or copying it
     * is refused, so its dangling type number stays for whoever repairs the database.
     */
    private static void requireType(AppConfigObjectEntity row) {
        if (row.getType() == null) {
            throw new IllegalArgumentException("Row " + row.getId() + " ('" + row.getCode()
                    + "') has no type (its type row is missing); it can only be deleted");
        }
    }

    private void deleteRecursive(AppConfigObjectEntity entity) {
        List<AppConfigObjectEntity> children = objectRepo.findByParentObject(entity);
        for (AppConfigObjectEntity child : children) {
            deleteRecursive(child);
        }
        objectRepo.delete(entity);
    }
}

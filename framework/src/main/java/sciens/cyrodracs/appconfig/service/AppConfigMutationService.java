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
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.PropertyDescriptor;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Writes the configuration rows: add, update, copy, delete a node, and set
 * the values of a node in one step (the config editor's save).
 *
 * <p>Since renderables.md phase 1a-0b (metamodel.md MM6, parley P70 A) it
 * writes by descriptor where the metamodel describes the rows: a row fits
 * its parent when the registry allows it ({@link MetamodelRegistry#allowsChild}),
 * else by the type rows as before; a property value equal to its default is
 * not stored (no row means the default); members of a list (rows of a
 * collection type) get a {@code position}, appended at the end of their
 * parent's list, kept by a copy, and written anew when the values of a
 * multi-valued property are replaced. Old types behave as before.
 */
@Service
public class AppConfigMutationService {

    private final AppConfigObjectRepository objectRepo;
    private final AppConfigTypeRepository typeRepo;
    private final EntityTypeRegistry entityTypes;
    private final MetamodelRegistry metamodel;

    /** Types whose value is an entity type name, checked against the registry before writing (S2c). */
    static final Set<String> ENTITY_TYPE_KINDS =
            Set.of("DataFormEntityType", "EntityProviderEntityType", "EntityRendererEntityType");

    public AppConfigMutationService(AppConfigObjectRepository objectRepo,
                                    AppConfigTypeRepository typeRepo,
                                    EntityTypeRegistry entityTypes,
                                    MetamodelRegistry metamodel) {
        this.objectRepo = objectRepo;
        this.typeRepo = typeRepo;
        this.entityTypes = entityTypes;
        this.metamodel = metamodel;
    }

    /** The type of a renderer's template row (renderables.md phase 1a-8, parley P121 B). */
    static final String TEMPLATE_TYPE = "EntityRendererTemplate";

    /** The hint of a refused template change, the same words as the config editor's lock (P60 A, P113 A). */
    public static final String CONVERTED_HINT = "converted; edit it in the tree";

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
        if (TEMPLATE_TYPE.equals(type.getCode())) refuseTemplateChange(parent, request.code());
        if (type.isCollection() && parent != null) entity.setPosition(nextPosition(parent));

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
     * The next position in the list of {@code parent} (metamodel.md MM4,
     * phase 1a-0b): one more than the highest. List members of the parent
     * without a position (written by a script, P67 A) get theirs first, in
     * the order they are read (behind the positioned ones, by id), so the new
     * row is really the last and the order seen so far stays as it was.
     */
    private int nextPosition(AppConfigObjectEntity parent) {
        List<AppConfigObjectEntity> listed = objectRepo.findByParentObject(parent).stream()
                .filter(c -> c.getType() != null && c.getType().isCollection())
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList();
        int max = listed.stream().map(AppConfigObjectEntity::getPosition).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0);
        for (AppConfigObjectEntity c : listed) {
            if (c.getPosition() == null) {
                c.setPosition(++max);
                objectRepo.save(c);
            }
        }
        return max + 1;
    }

    /**
     * A row's type must fit its parent's type (bug-fix plan B3). First the
     * metamodel (phase 1a-0b, metamodel.md MM4, P48 A): a row the registry
     * allows below the parent's kind fits (renderer pieces have no parent
     * type row). Else the type rows: the type's {@code parent_type}, or the
     * same type when the parent type has a {@code <Type>Children} collection
     * (nested views and filter groups). Only the type {@code AppConfig} has
     * no parent.
     */
    public static boolean fitsParent(AppConfigTypeEntity type, AppConfigTypeEntity parentType,
                                     java.util.function.Function<String, Boolean> typeExists,
                                     MetamodelRegistry metamodel) {
        if (parentType == null) return "AppConfig".equals(type.getCode());
        if (metamodel != null && metamodel.allowsChild(parentType.getCode(), type.getCode())) return true;
        if (type.getParentType() != null && type.getParentType().getId().equals(parentType.getId())) return true;
        return type.getCode().equals(parentType.getCode())
                && typeExists.apply(parentType.getCode() + "Children");
    }

    private void checkParentType(AppConfigTypeEntity type, AppConfigObjectEntity parent) {
        AppConfigTypeEntity parentType = parent == null ? null : parent.getType();
        if (!fitsParent(type, parentType, code -> typeRepo.findByCode(code).isPresent(), metamodel)) {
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
     *
     * <p>Written by descriptor where the metamodel describes the value
     * (phase 1a-0b): a value equal to the property's default is stored as no
     * row (an existing row is removed); the values of a multi-valued property
     * are replaced as a whole: all values given for its type replace its rows,
     * in the given order, with positions (one value that is empty removes
     * them all). Other list types are refused as before.
     */
    @Transactional
    public void setChildValues(Long nodeId, String newCode, List<ChildValue> values) {
        AppConfigObjectEntity node = objectRepo.findById(nodeId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + nodeId));
        requireType(node);
        if (newCode != null && !newCode.equals(node.getCode())) {
            updateNode(nodeId, new UpdateNodeRequest(newCode, null));
        }
        Set<String> replaced = new HashSet<>();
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
            setSingleChild(parent, path[path.length - 1], value, replaced);
            // An intermediate node without children left is removed with its last value
            if (path.length > 1 && value.isDelete() && objectRepo.findByParentObject(parent).isEmpty()) {
                objectRepo.delete(parent);
            }
        }
    }

    private void setSingleChild(AppConfigObjectEntity parent, String typeCode, ChildValue value,
                                Set<String> replaced) {
        AppConfigTypeEntity type = typeRepo.findByCode(typeCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + typeCode));
        Optional<PropertyDescriptor> property = parent.getType() == null ? Optional.empty()
                : metamodel.property(parent.getType().getCode(), typeCode);
        if (type.isCollection()) {
            if (property.isEmpty() || !property.get().multiValued()) {
                throw new IllegalArgumentException(typeCode + " holds a list; it cannot be set as one value");
            }
            replaceValue(parent, type, value, replaced);
            return;
        }
        if (!value.isDelete()) checkEntityTypeValue(type, value.enumValue());
        if (TEMPLATE_TYPE.equals(typeCode)) refuseTemplateChange(parent, value.isDelete() ? null : value.code());
        List<AppConfigObjectEntity> existing = childrenOfType(parent, typeCode);
        if (value.isDelete() || (property.isPresent() && holdsDefault(property.get(), value))) {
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

    /**
     * One value of a multi-valued property (phase 1a-0b): the first value for
     * this parent and type in one save removes the old rows; each non-empty
     * value is appended with the next position.
     */
    private void replaceValue(AppConfigObjectEntity parent, AppConfigTypeEntity type, ChildValue value,
                              Set<String> replaced) {
        if (replaced.add(parent.getId() + "/" + type.getCode())) {
            childrenOfType(parent, type.getCode()).forEach(this::deleteRecursive);
            objectRepo.flush();
        }
        if (value.isDelete()) return;
        checkEntityTypeValue(type, value.enumValue());
        String code = value.code() != null ? value.code() : value.enumValue();
        addNode(new AddNodeRequest(parent.getId(), type.getCode(), code, value.enumValue()));
    }

    /**
     * The value is the property's default (metamodel.md MM4: a missing row
     * means the default, so such a row is not written; phase 1a-0b): the
     * stored text, or the enum value, equal to the default; a Boolean in any
     * case, blanks around ignored.
     */
    static boolean holdsDefault(PropertyDescriptor p, ChildValue value) {
        String raw = p.enumValued() ? value.enumValue() : value.code();
        if (raw == null || p.defaultValue() == null) return false;
        if (p.valueType() == Boolean.class) return raw.strip().equalsIgnoreCase(p.defaultValue());
        return raw.equals(p.defaultValue());
    }

    /**
     * A renderer that has a tree (converted, renderables.md RN11) keeps its
     * template as it is (phase 1a-8, parley P121 B): a write that would give
     * it another template (set, change or remove) is refused with the
     * editor's hint. Writing the same text again is no change; a renderer
     * without a tree (a new one) is not affected. Migration scripts write
     * SQL and do not come here.
     */
    private void refuseTemplateChange(AppConfigObjectEntity renderer, String newTemplate) {
        if (renderer == null || renderer.getId() == null) return;
        List<AppConfigObjectEntity> rows = objectRepo.findByParentObject(renderer);
        if (!hasTree(metamodel, rows.stream().map(r -> r.getType() == null ? null : r.getType().getCode()).toList())) {
            return;
        }
        AppConfigObjectEntity current = singleChild(renderer, TEMPLATE_TYPE);
        String old = current == null ? null : current.getCode();
        if (Objects.equals(blankToNull(old), blankToNull(newTemplate))) return;
        throw new IllegalArgumentException("The template of renderer '" + renderer.getCode() + "' is "
                + CONVERTED_HINT);
    }

    /**
     * True when one of a renderer's child rows (given by their type codes) is
     * a piece of its tree: a kind its relation {@code children} allows
     * (renderables.md RN5). The GraphQL field {@code EntityRenderer.hasTree}
     * says the same of the loaded renderer.
     */
    static boolean hasTree(MetamodelRegistry metamodel, List<String> childTypeCodes) {
        if (metamodel == null) return false;
        List<String> pieces = metamodel.kind("EntityRenderer")
                .flatMap(k -> k.relation("children"))
                .map(r -> r.allowedKinds()).orElse(List.of());
        return childTypeCodes.stream().anyMatch(c -> c != null && pieces.contains(c));
    }

    private static String blankToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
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
        if (entity.getType() != null && TEMPLATE_TYPE.equals(entity.getType().getCode())) {
            refuseTemplateChange(entity.getParentObject(), null);
        }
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
        if (newCode != null && entity.getType() != null && TEMPLATE_TYPE.equals(entity.getType().getCode())) {
            refuseTemplateChange(entity.getParentObject(), newCode);
        }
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
        requireType(source);
        // the copy is a new member at the end of its list (phase 1a-0b); below it positions are kept
        Integer position = source.getType().isCollection() && source.getParentObject() != null
                ? nextPosition(source.getParentObject()) : null;
        AppConfigObjectEntity copy = copyRecursive(source, source.getParentObject(), newCode, position);
        return copy.getId();
    }

    private AppConfigObjectEntity copyRecursive(AppConfigObjectEntity source,
                                                 AppConfigObjectEntity newParent,
                                                 String overrideCode, Integer position) {
        requireType(source);
        AppConfigObjectEntity copy = new AppConfigObjectEntity();
        copy.setType(source.getType());
        copy.setCode(overrideCode != null ? overrideCode : source.getCode());
        copy.setEnumValue(source.getEnumValue());
        copy.setParentObject(newParent);
        copy.setPosition(position);
        copy = objectRepo.save(copy);

        // in sibling order, so children without a position keep their order by id too
        List<AppConfigObjectEntity> children = objectRepo.findByParentObject(source).stream()
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList();
        for (AppConfigObjectEntity child : children) {
            copyRecursive(child, copy, null, child.getPosition());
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

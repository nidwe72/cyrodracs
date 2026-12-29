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
import java.util.Map;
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
 *
 * <p>Forms are trees since phase 3-2 (renderables.md RN15.8, P106 A; V0073):
 * an Input or Table added under a form goes into the form's content slot
 * (created for a new form; {@link #addFormElement} is the editor's "Add
 * element"); a Table answers to the flat
 * element codes the configuration editor still sends ({@code Editable},
 * {@code EntityProviderRef}, {@code ReloadOnChangeOf} mean its Table codes);
 * copying a form renames its slots with the copy; deleting or renaming an
 * Input or Table cleans up the reload entries over the whole form (RN15.7).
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

    /**
     * The flat element codes a Table holds under its own codes since V0073
     * (renderables.md RN15.2): the configuration editor's flat form view still
     * sends the old ones (RN15.8).
     */
    static final Map<String, String> TABLE_CODES = Map.of(
            "Editable", "TableEditable",
            "EntityProviderRef", "TableEntityProviderRef",
            "ReloadOnChangeOf", "TableReloadOnChangeOf");

    /**
     * Values stored even when they equal the default: every form element has
     * an explicit editability, "false" is a value (F1, phase A1; RN15.2).
     */
    static final Set<String> ALWAYS_STORED = Set.of("Editable", "TableEditable");

    /** The reload entries of Inputs and Tables (RN15.7). */
    static final Set<String> RELOAD_TYPES = Set.of("ReloadOnChangeOf", "TableReloadOnChangeOf");

    /** The fields of a form: Inputs (code DataFormElement) and Tables. */
    static final Set<String> FIELD_TYPES = Set.of("DataFormElement", "Table");

    /** The slot kinds of a form, coded {@code <form>_<suffix>} (RN15.4). */
    static final Map<String, String> FORM_SLOTS = Map.of(
            "FormTitle", "title", "FormContent", "content", "FormMessage", "message", "FormActions", "actions");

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
        add(request);
    }

    /** {@link #addNode}, giving the new row. */
    private AppConfigObjectEntity add(AddNodeRequest asked) {
        AddNodeRequest request = asked;
        String typeCode = request.typeCode();
        if (request.parentObjectId() != null) {
            AppConfigObjectEntity p = objectRepo.findById(request.parentObjectId()).orElse(null);
            typeCode = onTable(p, typeCode);
            AppConfigObjectEntity slot = FIELD_TYPES.contains(typeCode) ? contentSlotFor(p) : null;
            if (slot != null) {
                request = new AddNodeRequest(slot.getId(), typeCode, request.code(), request.enumValue());
            }
        }
        String code = typeCode;
        AddNodeRequest req = request;
        AppConfigTypeEntity type = typeRepo.findByCode(typeCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + code));

        checkEntityTypeValue(type, request.enumValue());
        AppConfigObjectEntity entity = new AppConfigObjectEntity();
        entity.setType(type);
        entity.setCode(request.code());
        entity.setEnumValue(request.enumValue());

        AppConfigObjectEntity parent = null;
        if (request.parentObjectId() != null) {
            parent = objectRepo.findById(request.parentObjectId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Parent object not found: " + req.parentObjectId()));
            entity.setParentObject(parent);
        }
        checkParentType(type, parent);
        if (TEMPLATE_TYPE.equals(type.getCode())) refuseTemplateChange(parent, request.code());
        if (type.isCollection() && parent != null) entity.setPosition(nextPosition(parent));

        objectRepo.save(entity);

        // Every form element has an explicit editability; new ones start
        // as not editable (F1); a Table too (its TableEditable, RN15.2)
        if (FIELD_TYPES.contains(type.getCode())) {
            String editableCode = "Table".equals(type.getCode()) ? "TableEditable" : "Editable";
            typeRepo.findByCode(editableCode).ifPresent(editableType -> {
                AppConfigObjectEntity editable = new AppConfigObjectEntity();
                editable.setType(editableType);
                editable.setCode("false");
                editable.setParentObject(entity);
                objectRepo.save(editable);
            });
        }
        return entity;
    }

    /**
     * The type code a value written under {@code parent} is stored with: on a
     * Table the flat element codes become the Table's ({@link #TABLE_CODES});
     * an editor ({@code DataFormElementType}) is refused, a Table is not an
     * Input (renderables.md RN15.2, RN15.8).
     */
    private static String onTable(AppConfigObjectEntity parent, String typeCode) {
        if (parent == null || parent.getType() == null || !"Table".equals(parent.getType().getCode())) return typeCode;
        if ("DataFormElementType".equals(typeCode)) {
            throw new IllegalArgumentException("Table '" + parent.getCode() + "' has no editor: a table is a Table"
                    + " since V0073, its type cannot change (renderables.md RN15.8); delete it and add an Input");
        }
        return TABLE_CODES.getOrDefault(typeCode, typeCode);
    }

    private static boolean isForm(AppConfigObjectEntity row) {
        return row != null && row.getType() != null && "DataForm".equals(row.getType().getCode());
    }

    /**
     * The content slot an Input or Table added under {@code parent} goes into
     * (renderables.md RN15.8, P106 A): when {@code parent} is a form, its
     * {@code FormContent} row, created ({@code <form>_content}) when the form
     * has none and no element either (a new form). Null when {@code parent}
     * is no form, or a flat form (elements directly under it: a database
     * before V0073), where the element goes as before.
     */
    private AppConfigObjectEntity contentSlotFor(AppConfigObjectEntity parent) {
        if (!isForm(parent)) return null;
        AppConfigObjectEntity content = singleChild(parent, "FormContent");
        if (content != null) return content;
        if (!childrenOfType(parent, "DataFormElement").isEmpty()) return null;
        return add(new AddNodeRequest(parent.getId(), "FormContent",
                parent.getCode() + "_" + FORM_SLOTS.get("FormContent"), null));
    }

    /**
     * Adds an element to a form (the config editor's "Add element",
     * renderables.md RN15.8, P106 A): into the form's content slot
     * ({@link #contentSlotFor}); an element of type {@code GRID} becomes a
     * Table. A flat form (elements directly under it, a database before
     * V0073) gets the element there, as before. Every new field starts not editable
     * ({@code editable} true stores "true"). Returns the new row's id.
     */
    @Transactional
    public Long addFormElement(Long formId, String code, String elementType, boolean editable) {
        AppConfigObjectEntity form = objectRepo.findById(formId)
                .orElseThrow(() -> new IllegalArgumentException("Form not found: " + formId));
        // a Table only where the form is a tree (a flat form keeps its GRID elements)
        boolean table = "GRID".equals(elementType) && isForm(form)
                && (singleChild(form, "FormContent") != null || childrenOfType(form, "DataFormElement").isEmpty());
        AppConfigObjectEntity element = add(new AddNodeRequest(formId, table ? "Table" : "DataFormElement",
                code, null));
        if (!table && elementType != null) {
            add(new AddNodeRequest(element.getId(), "DataFormElementType", code + "_type", elementType));
        }
        if (editable) {
            setChildValues(element.getId(), null,
                    List.of(new ChildValue(table ? "TableEditable" : "Editable", "true", null)));
        }
        return element.getId();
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

    private void setSingleChild(AppConfigObjectEntity parent, String flatTypeCode, ChildValue value,
                                Set<String> replaced) {
        boolean table = parent.getType() != null && "Table".equals(parent.getType().getCode());
        if (table && "DataFormElementType".equals(flatTypeCode)) {
            // the flat editor sends the type with other changes: GRID is what a Table is
            if (value.isDelete() || "GRID".equals(value.enumValue())) return;
        }
        String typeCode = onTable(parent, flatTypeCode);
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
        if (value.isDelete() || (property.isPresent() && !ALWAYS_STORED.contains(typeCode)
                && holdsDefault(property.get(), value))) {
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
        if (entity.getType() != null && FIELD_TYPES.contains(entity.getType().getCode())
                && entity.getParentObject() != null) {
            for (AppConfigObjectEntity entry : reloadEntriesNaming(entity, entity.getCode())) {
                if (!entity.getId().equals(entry.getParentObjectId())) objectRepo.delete(entry);
            }
        }
        deleteRecursive(entity);
    }

    /**
     * The reload entries ({@code ReloadOnChangeOf}, {@code TableReloadOnChangeOf})
     * of the Inputs and Tables of the form {@code field} belongs to that name
     * {@code code} (bug-fix plan B1; since phase 3-2 over the whole form
     * tree, RN15.7: the form row of a flat form, else its content slot and
     * everything below; row forms are forms of their own and not looked at).
     */
    private List<AppConfigObjectEntity> reloadEntriesNaming(AppConfigObjectEntity field, String code) {
        AppConfigObjectEntity form = field.getParentObject();
        while (form != null && (form.getType() == null || !"DataForm".equals(form.getType().getCode()))) {
            form = form.getParentObject();
        }
        if (form == null) form = field.getParentObject();
        List<AppConfigObjectEntity> out = new java.util.ArrayList<>();
        collectReloadEntries(form, code, out);
        return out;
    }

    private void collectReloadEntries(AppConfigObjectEntity node, String code, List<AppConfigObjectEntity> out) {
        boolean field = node.getType() != null && FIELD_TYPES.contains(node.getType().getCode());
        for (AppConfigObjectEntity child : objectRepo.findByParentObject(node)) {
            String type = child.getType() == null ? null : child.getType().getCode();
            if (field && RELOAD_TYPES.contains(type)) {
                if (code.equals(child.getCode())) out.add(child);
            } else if (!"DataForm".equals(type)) {
                collectReloadEntries(child, code, out);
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

        // Cascade rename: an Input's or Table's code changed, so the reload
        // entries naming it in the same form follow (over the whole form, RN15.7)
        if (newCode != null && !newCode.equals(oldCode)
                && entity.getType() != null
                && FIELD_TYPES.contains(entity.getType().getCode())
                && entity.getParentObject() != null) {
            for (AppConfigObjectEntity entry : reloadEntriesNaming(entity, oldCode)) {
                entry.setCode(newCode);
                objectRepo.save(entry);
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
        if ("DataForm".equals(source.getType().getCode()) && newCode != null) renameSlots(source, copy);
        return copy.getId();
    }

    /**
     * A copied form's slots take the copy's code (renderables.md RN15.4,
     * P106 A): {@code contactForm_content} becomes
     * {@code contactFormCopy_content}; a slot with another code keeps it.
     */
    private void renameSlots(AppConfigObjectEntity source, AppConfigObjectEntity copy) {
        for (AppConfigObjectEntity child : objectRepo.findByParentObject(copy)) {
            String suffix = child.getType() == null ? null : FORM_SLOTS.get(child.getType().getCode());
            if (suffix != null && (source.getCode() + "_" + suffix).equals(child.getCode())) {
                child.setCode(copy.getCode() + "_" + suffix);
                objectRepo.save(child);
            }
        }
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

package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.ConfigReferenceIndex;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.appconfig.web.InsertChild;
import sciens.cyrodracs.appconfig.web.UpdateNodeRequest;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.PropertyDescriptor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import sciens.cyrodracs.form.Places;
import sciens.cyrodracs.metamodel.Holds;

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
 * (created for a new form); a Table answers to the flat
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

    /**
     * The reload entries of every kind (RN15.7; since phase D2a read from the
     * descriptions, formDesigner.md DS4.4, D2-23: the nine {@code …ReloadOnChangeOf}).
     */
    private Set<String> reloadTypes() {
        return sciens.cyrodracs.appconfig.ConfigReferenceIndex.reloadTypes(metamodel);
    }

    /** The fields of a form: Inputs (code DataFormElement) and Tables. */
    static final Set<String> FIELD_TYPES = Set.of("DataFormElement", "Table");
    /**
     * The form pieces (phase 3-7): the fields and the Action, since phase 3-9
     * Tabs and Tab, since phase 3-10 the FormRef (it draws fields, so it stands
     * where an Input or a Table stands), since phase 3-11 Wizard and Step (a
     * Step only directly in a Wizard; a Wizard alone in its form's content is
     * the build issue WIZARD_NOT_ALONE). They follow the same place rules (inside the content
     * slot, in a place that holds fields; a Tab only where the place holds
     * tabs: {@link Places}, phase D2a); only the fields have reload entries
     * and editable defaults.
     */
    static final Set<String> FORM_PIECE_TYPES = Set.of("DataFormElement", "Table", "Action", "Tabs", "Tab", "FormRef",
            "Wizard", "Step");

    /** The slot kinds of a form, coded {@code <form>_<suffix>} (RN15.4). */
    static final Map<String, String> FORM_SLOTS = Map.of(
            "FormTitle", "title", "FormContent", "content", "FormMessage", "message", "FormActions", "actions");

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
            AppConfigObjectEntity slot = FORM_PIECE_TYPES.contains(typeCode) ? contentSlotFor(p) : null;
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
        if (RENDERER_ENTITY_TYPE.equals(typeCode)) refuseEntityTypeChange(parent, value.isDelete() ? null : value.enumValue());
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
        if (entity.getType() != null && RENDERER_ENTITY_TYPE.equals(entity.getType().getCode())) {
            refuseEntityTypeChange(entity.getParentObject(), null);
        }
        // the reload entries naming the deleted piece or any piece inside it
        // (a container, formDesigner.md DS4.4; phase D2a), outside the deleted
        // rows; in the same change, so an undo brings them back
        if (namedByReloads(entity) && entity.getParentObject() != null) {
            List<AppConfigObjectEntity> below = new java.util.ArrayList<>();
            descendants(entity, below);
            Set<Long> deleted = new HashSet<>();
            deleted.add(entity.getId());
            for (AppConfigObjectEntity r : below) deleted.add(r.getId());
            Set<String> codes = new java.util.LinkedHashSet<>();
            codes.add(entity.getCode());
            for (AppConfigObjectEntity r : below) if (isPiece(r) && r.getCode() != null) codes.add(r.getCode());
            for (String code : codes) {
                for (AppConfigObjectEntity entry : reloadEntriesNaming(entity, code)) {
                    if (!deleted.contains(entry.getId())) {
                        deleted.add(entry.getId());
                        objectRepo.delete(entry);
                    }
                }
            }
        }
        deleteRecursive(entity);
    }

    // ── Change a Table to inline forms and back (formDesigner.md DS4.17; phase D2a, a8) ──

    /** The properties carried over (DS4.17, D2-13): Table's name → FormRef's name; editable apart (effective value). */
    static final Map<String, String> TABLE_TO_FORM_REF = Map.of(
            "dataFormRef", "form", "parentReference", "link", "reloadOnChangeOf", "reloadOnChangeOf");

    /** The code of row {@code id} (for a step's name), or "#id". */
    public String codeOf(Long id) {
        return objectRepo.findById(id).map(AppConfigObjectEntity::getCode).orElse("#" + id);
    }

    /** What {@link #changeKind} would do, without a write (the query {@code configKindChange}). */
    @Transactional(readOnly = true)
    public sciens.cyrodracs.appconfig.KindChange kindChange(Long id, String kind) {
        return planKindChange(id, kind).answer();
    }

    /**
     * Changes a Table to a FormRef or back in one step (DS4.17): a new row of
     * the new kind takes the place (code, parent, position; a new id, the
     * designer's selection follows the code); the row form, the link and the
     * reload entries get the new kind's row types, the effective
     * {@code editable} is written, the visibility rule and layout hints move
     * over, everything else goes with the old row. Refused with the admin's
     * reason (DS4.17's list).
     *
     * @return the new row's id
     */
    public Long changeKind(Long id, String kind) {
        KindPlan plan = planKindChange(id, kind);
        if (!plan.answer().allowed()) throw structureRule(plan.answer().reason());
        AppConfigObjectEntity row = plan.row();
        AppConfigObjectEntity fresh = newRow(kind, row.getCode(), row.getParentObject(), row.getPosition());
        fresh.setEnumValue(row.getEnumValue());
        objectRepo.save(fresh);
        for (AppConfigObjectEntity kept : plan.kept()) {
            kept.setParentObject(fresh);
            objectRepo.save(kept);
        }
        for (Map.Entry<AppConfigObjectEntity, String> e : plan.retyped().entrySet()) {
            AppConfigObjectEntity copy = newRow(e.getValue(), e.getKey().getCode(), fresh, e.getKey().getPosition());
            copy.setEnumValue(e.getKey().getEnumValue());
            objectRepo.save(copy);
        }
        objectRepo.save(newRow(propertyType(kind, "editable"), String.valueOf(plan.editable()), fresh, null));
        deleteRecursive(row);
        return fresh.getId();
    }

    private AppConfigObjectEntity newRow(String typeCode, String code, AppConfigObjectEntity parent, Integer position) {
        AppConfigObjectEntity r = new AppConfigObjectEntity();
        r.setType(typeRepo.findByCode(typeCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + typeCode)));
        r.setCode(code);
        r.setParentObject(parent);
        r.setPosition(position);
        return r;
    }

    /** A planned kind change: the answer, and what the write does. */
    private record KindPlan(sciens.cyrodracs.appconfig.KindChange answer, AppConfigObjectEntity row,
                            Map<AppConfigObjectEntity, String> retyped, List<AppConfigObjectEntity> kept,
                            boolean editable) {}

    /** The row type of {@code kind}'s property {@code name} (for example Table's editable: TableEditable). */
    private String propertyType(String kind, String name) {
        return metamodel.kind(kind).flatMap(k -> k.property(name)).map(p -> p.typeCode())
                .orElseThrow(() -> new IllegalStateException(kind + " has no property " + name));
    }

    private KindPlan planKindChange(Long id, String kind) {
        AppConfigObjectEntity row = objectRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
        requireType(row);
        String from = row.getType().getCode();
        boolean toFormRef;
        if ("Table".equals(from) && "FormRef".equals(kind)) toFormRef = true;
        else if ("FormRef".equals(from) && "Table".equals(kind)) toFormRef = false;
        else throw new IllegalArgumentException("Only a Table changes to a FormRef (inline forms) and back, not "
                + from + " '" + row.getCode() + "' to " + kind);

        // the old kind's properties by name
        Map<String, AppConfigObjectEntity> props = new LinkedHashMap<>();
        List<AppConfigObjectEntity> reloads = new ArrayList<>();
        List<AppConfigObjectEntity> others = new ArrayList<>();
        for (AppConfigObjectEntity child : objectRepo.findByParentObject(row)) {
            var p = child.getType() == null ? java.util.Optional.<sciens.cyrodracs.metamodel.PropertyDescriptor>empty()
                    : metamodel.property(from, child.getType().getCode());
            if (p.isPresent() && "reloadOnChangeOf".equals(p.get().name())) reloads.add(child);
            else if (p.isPresent()) props.put(p.get().name(), child);
            else others.add(child);
        }
        String code = row.getCode();
        String rowForm = value(props.get(toFormRef ? "dataFormRef" : "form"));
        String link = value(props.get(toFormRef ? "parentReference" : "link"));
        List<String> removes = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        // refusals (DS4.17, D2-confirm 2): only going to inline forms
        String reason = null;
        if (toFormRef) {
            String provider = value(props.get("entityProviderRef"));
            // the link first: DS4.17 names registrations (no row form either) for its path
            if (link == null) {
                reason = "'" + code + "' has no parent reference: a new inline form could not be attached";
            } else if (link.contains(".")) {
                reason = "the link of '" + code + "' is a path (" + link + "): a new inline form could not be attached";
            } else if (rowForm == null) {
                reason = "'" + code + "' has no row form: its rows come from " + (provider == null ? "a list only"
                        : "the list " + provider + " only") + ", and inline forms draw a row form";
            } else {
                AppConfigObjectEntity outer = ownerOf(row);
                String through = embedsForm(rowForm, outer == null ? null : outer.getCode(), row, new HashSet<>());
                if (through != null) {
                    reason = rowForm.equals(outer.getCode())
                            ? "the row form " + rowForm + " is this form: inline forms would show themselves"
                            : "the row form " + rowForm + " contains this form " + outer.getCode() + through
                            + ": inline forms would show themselves";
                }
            }
        }
        if (reason != null) {
            return new KindPlan(new sciens.cyrodracs.appconfig.KindChange(false, reason, List.of(), List.of()),
                    row, Map.of(), List.of(), false);
        }

        // what is carried over, what goes
        Map<AppConfigObjectEntity, String> retyped = new LinkedHashMap<>();
        List<AppConfigObjectEntity> kept = new ArrayList<>();
        for (Map.Entry<String, String> m : TABLE_TO_FORM_REF.entrySet()) {
            String oldName = toFormRef ? m.getKey() : m.getValue();
            String newName = toFormRef ? m.getValue() : m.getKey();
            if (props.containsKey(oldName) && !"reloadOnChangeOf".equals(oldName)) {
                retyped.put(props.remove(oldName), propertyType(kind, newName));
            }
        }
        for (AppConfigObjectEntity r : reloads) retyped.put(r, propertyType(kind, "reloadOnChangeOf"));
        AppConfigObjectEntity editableRow = props.remove("editable");
        boolean editable = editableRow != null && editableRow.getCode() != null
                ? Boolean.parseBoolean(editableRow.getCode()) : !toFormRef; // Table default off, FormRef on
        // the other properties of the old kind go
        List<String> flags = new ArrayList<>();
        for (Map.Entry<String, AppConfigObjectEntity> p : props.entrySet()) {
            String v = p.getValue().getCode();
            switch (p.getKey()) {
                case "entityProviderRef" -> removes.add("list " + v);
                case "allowAdd", "allowEdit", "allowDelete" -> flags.add(p.getKey() + " " + ("false".equals(v) ? "off" : "on"));
                case "label" -> removes.add("label '" + v + "'");
                case "repeat" -> removes.add("repeat " + (v != null ? v : p.getValue().getEnumValue()));
                case "min" -> removes.add("at least " + v);
                case "max" -> removes.add("at most " + v);
                default -> removes.add(p.getKey() + " " + v);
            }
        }
        if (!flags.isEmpty()) removes.add((flags.size() == 1 ? "flag " : "flags ") + String.join(", ", flags));
        // children: kept when the new kind allows them (visibility rule, hints), else gone
        List<String> columns = new ArrayList<>();
        int bindings = 0;
        for (AppConfigObjectEntity c : others) {
            String type = c.getType() == null ? null : c.getType().getCode();
            if (type != null && metamodel.allowsChild(kind, type)) {
                kept.add(c);
                continue;
            }
            if ("GridTableColumn".equals(type)) {
                AppConfigObjectEntity key = singleChild(c, "GridTableColumnKey");
                columns.add(key != null && key.getCode() != null ? key.getCode() : c.getCode());
            } else if ("ContextBinding".equals(type)) {
                bindings++;
            } else if (type != null && type.startsWith("Table")) {
                removes.add(slotWords(c, type));
            } else {
                removes.add((type == null ? "row" : type) + " " + c.getCode());
            }
        }
        if (!columns.isEmpty()) {
            removes.add(0, columns.size() + (columns.size() == 1 ? " column (" : " columns (") + String.join(", ", columns) + ")");
        }
        if (bindings > 0) removes.add(bindings + (bindings == 1 ? " context binding" : " context bindings"));
        // inline forms never draw the row form's own Tables and FormRefs (3-10, FORM_REF_LEFT_OUT)
        if (toFormRef) {
            AppConfigObjectEntity form = formRow(row, rowForm);
            if (form != null) {
                List<AppConfigObjectEntity> below = new ArrayList<>();
                descendants(form, below);
                for (AppConfigObjectEntity r : below) {
                    String type = r.getType() == null ? null : r.getType().getCode();
                    if ("Table".equals(type) || "FormRef".equals(type)) {
                        warnings.add(rowForm + "'s " + type + " " + r.getCode() + " is not drawn in inline forms");
                    }
                }
            }
        }
        return new KindPlan(new sciens.cyrodracs.appconfig.KindChange(true, null, List.copyOf(removes),
                List.copyOf(warnings)), row, retyped, kept, editable);
    }

    /** A Table slot in the admin's words: "footer slot with 1 Text". */
    private String slotWords(AppConfigObjectEntity slot, String type) {
        String name = type.substring("Table".length());
        name = name.isEmpty() ? type : Character.toLowerCase(name.charAt(0)) + name.substring(1);
        Map<String, Integer> kinds = new LinkedHashMap<>();
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(slot)) {
            if (isPiece(c)) kinds.merge(c.getType().getCode(), 1, Integer::sum);
        }
        if (kinds.isEmpty()) return name + " slot";
        List<String> parts = new ArrayList<>();
        kinds.forEach((k, n) -> parts.add(n + " " + k));
        return name + " slot with " + String.join(", ", parts);
    }

    private static String value(AppConfigObjectEntity row) {
        return row == null || row.getCode() == null || row.getCode().isBlank() ? null : row.getCode();
    }

    /** The form row {@code code} (a sibling of {@code near}'s form row), or null. */
    private AppConfigObjectEntity formRow(AppConfigObjectEntity near, String code) {
        AppConfigObjectEntity owner = ownerOf(near);
        if (owner == null || owner.getParentObject() == null || code == null) return null;
        for (AppConfigObjectEntity f : objectRepo.findByParentObject(owner.getParentObject())) {
            if (isFormRow(f) && code.equals(f.getCode())) return f;
        }
        return null;
    }

    /**
     * Whether form {@code form} is {@code outer} or contains it through
     * inline forms (FormRefs): null when not, else "" (itself) or
     * " through the inline forms of X".
     */
    private String embedsForm(String form, String outer, AppConfigObjectEntity near, Set<String> seen) {
        if (form == null || outer == null || !seen.add(form)) return null;
        if (form.equals(outer)) return "";
        AppConfigObjectEntity row = formRow(near, form);
        if (row == null) return null;
        List<AppConfigObjectEntity> below = new ArrayList<>();
        descendants(row, below);
        for (AppConfigObjectEntity r : below) {
            if (r.getType() == null || !"FormRef".equals(r.getType().getCode())) continue;
            for (AppConfigObjectEntity p : objectRepo.findByParentObject(r)) {
                if (p.getType() == null || !"FormRefForm".equals(p.getType().getCode())) continue;
                String inner = embedsForm(p.getCode(), outer, near, seen);
                if (inner != null) return " through the inline forms of " + form;
            }
        }
        return null;
    }

    /** An Input or Table (also of a flat form), or since phase D2a any piece of a form: reload entries may name it. */
    private boolean namedByReloads(AppConfigObjectEntity row) {
        if (row.getType() != null && FIELD_TYPES.contains(row.getType().getCode())) return true;
        return isPiece(row) && isFormRow(ownerOf(row));
    }

    private static boolean isFormRow(AppConfigObjectEntity row) {
        return row != null && row.getType() != null && "DataForm".equals(row.getType().getCode());
    }

    /**
     * The reload entries (every {@code …ReloadOnChangeOf}, phase D2a) of the
     * pieces of the form {@code field} belongs to that name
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
        collectReloadEntries(node, code, out, reloadTypes());
    }

    private void collectReloadEntries(AppConfigObjectEntity node, String code, List<AppConfigObjectEntity> out,
                                      Set<String> reloadTypes) {
        for (AppConfigObjectEntity child : objectRepo.findByParentObject(node)) {
            String type = child.getType() == null ? null : child.getType().getCode();
            if (reloadTypes.contains(type)) {
                if (code.equals(child.getCode())) out.add(child);
            } else if (!"DataForm".equals(type)) {
                collectReloadEntries(child, code, out, reloadTypes);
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
        if (entity.getType() != null && RENDERER_ENTITY_TYPE.equals(entity.getType().getCode())) {
            String value = request.enumValue() != null ? request.enumValue() : entity.getEnumValue();
            refuseEntityTypeChange(entity.getParentObject(), value);
        }
        if (newCode != null && !newCode.equals(oldCode) && isPiece(entity)) {
            requireUniqueCode(ownerOf(entity), newCode, entity);
        }
        if (newCode != null && newCode.isBlank() && entity.getEnumValue() == null
                && entity.getType() != null && entity.getType().isCollection()) {
            throw new IllegalArgumentException("The code of a " + entity.getType().getCode()
                    + " must not be empty");
        }

        if (newCode != null) entity.setCode(newCode);
        if (request.enumValue() != null) entity.setEnumValue(request.enumValue());
        objectRepo.save(entity);

        // A piece's derived codes follow it (renderables.md RN5, RN14.2; phase 1b-6):
        // organiser_title, organiser_content, organiser_rule, organiser_layout …;
        // since phase D1a (formDesigner.md DS4.4, DS6.2) also below them
        // (organiser_title_layout) and for a form or renderer itself
        // (contactForm_content, contactForm_content_layout)
        if (newCode != null && !newCode.equals(oldCode) && hasDerivedCodes(entity)) {
            renameDerived(entity, oldCode, newCode);
        }

        // Cascade rename: a piece's code changed, so the reload entries naming
        // it in the same form follow (over the whole form, RN15.7; since phase
        // D2a for every piece and every reload kind). A container's rename
        // changes only its own code: the pieces inside keep theirs.
        if (newCode != null && !newCode.equals(oldCode)
                && namedByReloads(entity)
                && entity.getParentObject() != null) {
            for (AppConfigObjectEntity entry : reloadEntriesNaming(entity, oldCode)) {
                entry.setCode(newCode);
                objectRepo.save(entry);
            }
        }
    }

    /** A piece, a form or a renderer: its slots, layout, hints and rules are coded after it. */
    private boolean hasDerivedCodes(AppConfigObjectEntity row) {
        if (isPiece(row)) return true;
        String type = row.getType() == null ? null : row.getType().getCode();
        return "DataForm".equals(type) || "EntityRenderer".equals(type);
    }

    /**
     * Renames the kind rows below {@code node} coded {@code <old>_…} to
     * {@code <new>_…}, depth first, not into pieces (a piece has a code of
     * its own; its derived rows follow it when it is renamed itself).
     */
    private void renameDerived(AppConfigObjectEntity node, String oldCode, String newCode) {
        for (AppConfigObjectEntity child : objectRepo.findByParentObject(node)) {
            if (!isKindRow(child) || isPiece(child)) continue;
            if (child.getCode() != null && child.getCode().startsWith(oldCode + "_")) {
                child.setCode(newCode + child.getCode().substring(oldCode.length()));
                objectRepo.save(child);
            }
            renameDerived(child, oldCode, newCode);
        }
    }

    @Transactional
    public Long copyNode(Long sourceId, String newCode) {
        AppConfigObjectEntity source = objectRepo.findById(sourceId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + sourceId));
        requireType(source);
        if (isPiece(source) && source.getParentObject() != null) return copyPiece(source, newCode);
        // the copy is a new member at the end of its list (phase 1a-0b); below it positions are kept
        Integer position = source.getType().isCollection() && source.getParentObject() != null
                ? nextPosition(source.getParentObject()) : null;
        String code = newCode;
        if (code == null && source.getParentObject() != null && source.getCode() != null) {
            // Duplicate without a code (FD75 A; phase D2a): the smallest free number among its siblings of its type
            Set<String> taken = new HashSet<>();
            for (AppConfigObjectEntity s : objectRepo.findByParentObject(source.getParentObject())) {
                if (s.getType() != null && s.getType().getId().equals(source.getType().getId()) && s.getCode() != null) {
                    taken.add(s.getCode());
                }
            }
            code = freeCode(source.getCode(), taken);
        }
        AppConfigObjectEntity copy = copyRecursive(source, source.getParentObject(), code, position);
        if ("DataForm".equals(source.getType().getCode()) && code != null) renameSlots(source, copy);
        return copy.getId();
    }

    /**
     * The smallest free numbered code (formDesigner.md DS4.12, D2-22, FD75 A;
     * phase D2a), as the library's {@code suggestCopy}: the code without its
     * trailing digits, then 2, 3 …: {@code capacity} → {@code capacity2},
     * {@code capacity2} → {@code capacity3}.
     */
    static String freeCode(String code, Set<String> taken) {
        String base = code.replaceFirst("\\d+$", "");
        if (base.isEmpty()) base = code;
        int n = 2;
        while (taken.contains(base + n)) n++;
        return base + n;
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

    // ── The tree editor (renderables.md RN7.3, formDesigner.md DS6.2; phase 1b-6) ──

    /** The type of a renderer's entity type row (parley P138 A). */
    static final String RENDERER_ENTITY_TYPE = "EntityRendererEntityType";

    /** The relation of the pieces in a container or slot (renderables.md RN5). */
    static final String CHILDREN = "children";

    /** A kind row: its type is a kind of the registry (a piece, slot, layout, rule …), not a property value. */
    private boolean isKindRow(AppConfigObjectEntity row) {
        return row != null && row.getType() != null && metamodel != null
                && metamodel.kind(row.getType().getCode()).isPresent();
    }

    /** The kinds a {@code children} relation allows anywhere: the pieces (Inputs and Tables included). */
    private Set<String> pieceKinds() {
        Set<String> out = new HashSet<>();
        if (metamodel == null) return out;
        for (var k : metamodel.kinds()) {
            k.relation(CHILDREN).filter(r -> r.typeCode() == null).ifPresent(r -> out.addAll(r.allowedKinds()));
        }
        return out;
    }

    /** True for a piece: a row of a kind that stands in a {@code children} list (RN5). */
    boolean isPiece(AppConfigObjectEntity row) {
        return row != null && row.getType() != null && pieceKinds().contains(row.getType().getCode());
    }

    /** The renderer or form a row belongs to (the nearest EntityRenderer or DataForm above, or itself); null: none. */
    AppConfigObjectEntity ownerOf(AppConfigObjectEntity row) {
        for (AppConfigObjectEntity r = row; r != null; r = r.getParentObject()) {
            String type = r.getType() == null ? null : r.getType().getCode();
            if ("EntityRenderer".equals(type) || "DataForm".equals(type)) return r;
        }
        return null;
    }

    private static String ownerWord(AppConfigObjectEntity owner) {
        return owner != null && owner.getType() != null && "DataForm".equals(owner.getType().getCode()) ? "form" : "renderer";
    }

    /** The rows below {@code node} (not itself), depth first. */
    private void descendants(AppConfigObjectEntity node, List<AppConfigObjectEntity> out) {
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(node)) {
            out.add(c);
            descendants(c, out);
        }
    }

    /**
     * Codes of pieces are unique in the whole renderer or form (parley P92,
     * renderables.md RN5, RN15.4; a structure rule of FD22 A): refused when
     * another piece of {@code owner} has {@code code}.
     */
    private void requireUniqueCode(AppConfigObjectEntity owner, String code, AppConfigObjectEntity self) {
        if (owner == null || code == null) return;
        List<AppConfigObjectEntity> rows = new java.util.ArrayList<>();
        descendants(owner, rows);
        for (AppConfigObjectEntity r : rows) {
            if (r != self && isPiece(r) && code.equals(r.getCode())) {
                throw structureRule("The code '" + code + "' exists in " + ownerWord(owner) + " '" + owner.getCode()
                        + "' already: codes are unique in the whole " + ownerWord(owner) + " (P92)");
            }
        }
    }

    private static ConfigChangeRejected structureRule(String message) {
        return new ConfigChangeRejected(message + " (a structure rule)");
    }

    /** A refused tree step: a structure rule of FD22 A (formDesigner.md DS5.2); answered with its issue. */
    public static class ConfigChangeRejected extends AppConfigChangeService.ConfigChangeRejectedException {
        public ConfigChangeRejected(String message) {
            super(List.of(sciens.cyrodracs.appconfig.ConfigIssue.warning("STRUCTURE_RULE", null, message)));
        }
    }

    /**
     * A renderer with a tree keeps its entity type (parley P138 A; phase
     * 1b-6): its pieces read fields of that type. Writing the same value
     * again is no change; a renderer without a tree is not affected.
     */
    private void refuseEntityTypeChange(AppConfigObjectEntity renderer, String newValue) {
        if (renderer == null || renderer.getId() == null) return;
        if (!hasTree(metamodel, objectRepo.findByParentObject(renderer).stream()
                .map(r -> r.getType() == null ? null : r.getType().getCode()).toList())) return;
        AppConfigObjectEntity current = singleChild(renderer, RENDERER_ENTITY_TYPE);
        String old = current == null ? null : current.getEnumValue();
        if (Objects.equals(blankToNull(old), blankToNull(newValue))) return;
        throw new IllegalArgumentException("The entity type of renderer '" + renderer.getCode() + "' is locked while"
                + " it has a tree (its pieces read fields of " + old + "); make a new renderer for another entity type");
    }

    /** The relation of {@code parent}'s kind that holds rows of {@code typeCode}; null: none. */
    private sciens.cyrodracs.metamodel.RelationDescriptor relationFor(AppConfigObjectEntity parent, String typeCode) {
        if (parent == null || parent.getType() == null || metamodel == null) return null;
        return metamodel.kind(parent.getType().getCode()).flatMap(k -> k.relations().stream()
                .filter(r -> r.typeCode() == null && r.allowedKinds().contains(typeCode)).findFirst()).orElse(null);
    }

    /**
     * The slot row of relation {@code slot} of {@code owner} (a Group's
     * {@code title} …), created with the code {@code <owner>_<slot>}
     * (renderables.md RN14.2, RN15.4) when it is missing.
     */
    private AppConfigObjectEntity slotRow(AppConfigObjectEntity owner, String slot) {
        var kind = metamodel == null ? null : metamodel.kind(owner.getType().getCode()).orElse(null);
        var relation = kind == null ? null : kind.relation(slot).orElse(null);
        if (relation == null || relation.multiple() || relation.allowedKinds().size() != 1) {
            throw structureRule("'" + owner.getCode() + "' has no slot '" + slot + "'");
        }
        String slotKind = relation.allowedKinds().get(0);
        AppConfigObjectEntity existing = singleChild(owner, slotKind);
        if (existing != null) return existing;
        return add(new AddNodeRequest(owner.getId(), slotKind, owner.getCode() + "_" + slot, null));
    }

    /**
     * May a row of {@code typeCode} stand directly under {@code parent}
     * (FD22 A, formDesigner.md DS5.2)? The parent's kind must allow it in a
     * relation; a single relation (a slot's layout, a rule) holds one row;
     * an Input or Table stays in its form's content slot (RN15.7).
     * {@code moving} is the row being moved (it does not count as taken).
     */
    private void checkPlacement(AppConfigObjectEntity parent, String typeCode, String code, AppConfigObjectEntity moving) {
        // what the parent holds (formDesigner.md DS3.8; phase D2a): read from the kind descriptions
        Holds holds = parent.getType() == null ? Holds.NONE : Places.holds(parent.getType().getCode());
        // a Tabs holds only Tabs, a Wizard only Steps, among the pieces; its
        // settings rows (a visibility rule, layout hints) go through the
        // normal slot checks below (formDesigner.md, FD86 A)
        boolean piece = FORM_PIECE_TYPES.contains(typeCode) || pieceKinds().contains(typeCode);
        if (piece && holds == Holds.TABS && !"Tab".equals(typeCode)) {
            throw structureRule("The Tabs '" + parent.getCode() + "' holds only Tabs, not "
                    + ("DataFormElement".equals(typeCode) ? "an Input" : "a " + typeCode) + " '" + code
                    + "': put it into a Tab's content");
        }
        if (piece && holds == Holds.STEPS && !"Step".equals(typeCode)) {
            throw structureRule("The Wizard '" + parent.getCode() + "' holds only Steps, not "
                    + ("DataFormElement".equals(typeCode) ? "an Input" : "a " + typeCode) + " '" + code
                    + "': put it into a Step's content");
        }
        var relation = relationFor(parent, typeCode);
        if (relation == null) {
            AppConfigObjectEntity owner = ownerOf(parent);
            String what = "DataFormElement".equals(typeCode) ? "Input" : typeCode;
            if (FORM_PIECE_TYPES.contains(typeCode)) {
                if (owner != null && "DataForm".equals(owner.getType().getCode())) {
                    AppConfigObjectEntity content = singleChild(owner, "FormContent");
                    throw structureRule(what + " '" + code + "' must stay inside the content slot '"
                            + (content == null ? owner.getCode() + "_content" : content.getCode()) + "' (anywhere in its subtree)");
                }
                throw structureRule("A" + ("Input".equals(what) || "Action".equals(what) ? "n " : " ") + what + " belongs in a form's content slot,"
                        + " not in " + (owner == null ? "'" + parent.getCode() + "'" : ownerWord(owner) + " '" + owner.getCode() + "'"));
            }
            throw structureRule("A " + typeCode + " cannot stand under " + (parent.getType() == null ? "a row without type"
                    : parent.getType().getCode()) + " '" + parent.getCode() + "'");
        }
        // an Input or a Table stands anywhere inside its form's content slot's
        // subtree (a Group, a tab, a step there from 3-6, 3-9, 3-11), never
        // in another slot of the form (its title, message, actions); an
        // Action follows the same rule (phase 3-7)
        if (FORM_PIECE_TYPES.contains(typeCode)) {
            AppConfigObjectEntity owner = ownerOf(parent);
            boolean inContent = false;
            for (AppConfigObjectEntity r = parent; r != null && r != owner; r = r.getParentObject()) {
                if (r.getType() != null && "FormContent".equals(r.getType().getCode())) inContent = true;
            }
            // the form view draws fields in the content slot itself and in the
            // Groups and Boxes inside it (phase 3-6), nowhere else (an Alert,
            // a Group's title, an Each)
            String parentType = parent.getType() == null ? null : parent.getType().getCode();
            // a Tab stands only directly in a Tabs, a Tabs holds only Tabs (phase 3-9)
            if ("Tab".equals(typeCode) != (holds == Holds.TABS)) {
                throw structureRule("Tab".equals(typeCode)
                        ? "Tab '" + code + "' stands only directly in a Tabs, not under the " + parentType + " '" + parent.getCode() + "'"
                        : "The Tabs '" + parent.getCode() + "' holds only Tabs, not " + ("DataFormElement".equals(typeCode) ? "an Input" : "a " + typeCode)
                        + " '" + code + "': put it into a Tab's content");
            }
            // a Step stands only directly in a Wizard, a Wizard holds only Steps (phase 3-11)
            if ("Step".equals(typeCode) != (holds == Holds.STEPS)) {
                throw structureRule("Step".equals(typeCode)
                        ? "Step '" + code + "' stands only directly in a Wizard, not under the " + parentType + " '" + parent.getCode() + "'"
                        : "The Wizard '" + parent.getCode() + "' holds only Steps, not " + ("DataFormElement".equals(typeCode) ? "an Input" : "a " + typeCode)
                        + " '" + code + "': put it into a Step's content");
            }
            // an Action also stands in a Table's actions or rowActions slot (phase 3-8)
            boolean actionPlace = "Action".equals(typeCode) && holds == Holds.ACTIONS;
            if (inContent && holds != Holds.FIELDS && !actionPlace && !"Tab".equals(typeCode) && !"Step".equals(typeCode)) {
                String what = "DataFormElement".equals(typeCode) ? "Input" : typeCode;
                throw structureRule(what + " '" + code + "' cannot stand under the " + parentType + " '"
                        + parent.getCode() + "': a form draws input fields, tables, form refs, actions, tabs and wizards in its content slot,"
                        + " in a Group's content, in a Box, in a Tab's content and in a Step's content (and actions in a table's actions and rowActions)");
            }
            if (!inContent && (owner == null || !"DataForm".equals(owner.getType().getCode()))) {
                String what = "DataFormElement".equals(typeCode) ? "Input" : typeCode;
                throw structureRule("A" + ("Input".equals(what) || "Action".equals(what) ? "n " : " ") + what + " belongs in a form's content slot,"
                        + " not in " + (owner == null ? "'" + parent.getCode() + "'" : ownerWord(owner) + " '" + owner.getCode() + "'"));
            }
            if (!inContent) {
                String what = "DataFormElement".equals(typeCode) ? "Input" : typeCode;
                AppConfigObjectEntity content = owner == null ? null : singleChild(owner, "FormContent");
                throw structureRule(what + " '" + code + "' must stay inside the content slot '"
                        + (content == null ? (owner == null ? "?" : owner.getCode()) + "_content" : content.getCode())
                        + "' (anywhere in its subtree)");
            }
        }
        // a place that holds actions takes Actions only (formDesigner.md DS3.8; phase D2a):
        // a Text there would be stored but never drawn
        if (holds == Holds.ACTIONS && !"Action".equals(typeCode) && pieceKinds().contains(typeCode)) {
            throw structureRule(typeCode + " '" + code + "' cannot stand under the " + parent.getType().getCode() + " '"
                    + parent.getCode() + "': it holds Actions only (" + String.join(", ",
                    Places.actionTypes(parent.getType().getCode())) + ")");
        }
        checkDrawnChain(parent, typeCode, code, moving);
        if (!relation.multiple()) {
            for (AppConfigObjectEntity c : objectRepo.findByParentObject(parent)) {
                if (c != moving && c.getType() != null && relation.allowedKinds().contains(c.getType().getCode())) {
                    throw structureRule("'" + parent.getCode() + "' has its " + relation.name() + " already ('"
                            + c.getCode() + "'): one per " + ("layout".equals(relation.name()) ? "slot" : parent.getType().getCode()));
                }
            }
        }
    }

    /**
     * BUG-place (decided A, phase 3-9): a form piece (Input, Table, Action,
     * Tabs, Tab; since phase 3-10 a FormRef) is drawn only when <b>every</b> place up its chain of parents
     * is one the form view draws fields in, up to the content slot: a Group's
     * content, a Box, a Tab's content (a Tab only in a Tabs, an Action also in
     * a table's actions slots), each container itself standing in such a
     * place. Checked for the inserted or moved row and, when a container is
     * moved, for every form piece inside it against its new chain; the first
     * piece that would no longer be drawn refuses the step
     * ({@code STRUCTURE_RULE}). Only inside a form.
     */
    private void checkDrawnChain(AppConfigObjectEntity parent, String typeCode, String code, AppConfigObjectEntity moving) {
        AppConfigObjectEntity owner = ownerOf(parent);
        if (owner == null || owner.getType() == null || !"DataForm".equals(owner.getType().getCode())) return;
        List<AppConfigObjectEntity> above = new java.util.ArrayList<>();
        for (AppConfigObjectEntity r = parent; r != null && r != owner; r = r.getParentObject()) above.add(r);
        if (FORM_PIECE_TYPES.contains(typeCode)) refuseUndrawn(typeCode, code, above);
        if (moving == null) return;
        List<AppConfigObjectEntity> inside = new java.util.ArrayList<>();
        descendants(moving, inside);
        for (AppConfigObjectEntity d : inside) {
            String type = d.getType() == null ? null : d.getType().getCode();
            if (!FORM_PIECE_TYPES.contains(type)) continue;
            List<AppConfigObjectEntity> chain = new java.util.ArrayList<>();
            for (AppConfigObjectEntity r = d.getParentObject(); r != null && !Objects.equals(r.getId(), moving.getId());
                 r = r.getParentObject()) chain.add(r);
            chain.add(moving);
            chain.addAll(above);
            refuseUndrawn(type, d.getCode(), chain);
        }
    }

    /** Refuses when a piece of {@code typeCode} with the parents {@code chain} (nearest first) is not drawn. */
    private void refuseUndrawn(String typeCode, String code, List<AppConfigObjectEntity> chain) {
        String child = typeCode;
        for (int i = 0; i < chain.size(); i++) {
            AppConfigObjectEntity place = chain.get(i);
            String p = place.getType() == null ? "" : place.getType().getCode();
            if ("FormContent".equals(p)) return;
            // what the place holds (Places, formDesigner.md DS3.8; phase D2a); a slot
            // passes on to its owner, which stands in the next place up
            boolean slot = Places.isSlot(p);
            boolean ok = switch (Places.holds(p)) {
                case FIELDS -> !"Tab".equals(child) && !"Step".equals(child);
                case TABS -> "Tab".equals(child);
                case STEPS -> "Step".equals(child);
                case ACTIONS -> "Action".equals(child);
                default -> false;
            };
            if (ok && slot) {
                if (++i >= chain.size()) break;
                child = chain.get(i).getType() == null ? "" : chain.get(i).getType().getCode();
            } else if (ok) {
                child = p;
            } else {
                String what = "DataFormElement".equals(typeCode) ? "Input" : typeCode;
                throw structureRule(what + " '" + code + "' would no longer be drawn here: the " + p + " '"
                        + place.getCode() + "' is no place where a form draws fields (a form draws input fields,"
                        + " tables, form refs, actions, tabs and wizards in its content slot, in a Group's content, in a Box, in a"
                        + " Tab's content and in a Step's content there)");
            }
        }
        String what = "DataFormElement".equals(typeCode) ? "Input" : typeCode;
        throw structureRule(what + " '" + code + "' would no longer be drawn here: it must stay inside the form's content slot");
    }

    /** The pieces under {@code parent} in sibling order, without {@code except}. */
    private List<AppConfigObjectEntity> pieceSiblings(AppConfigObjectEntity parent, AppConfigObjectEntity except) {
        return objectRepo.findByParentObject(parent).stream()
                .filter(c -> c != except && !Objects.equals(c.getId(), except == null ? null : except.getId()) && isPiece(c))
                .sorted(AppConfigObjectEntity.SIBLING_ORDER)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    /** Writes positions 1, 2, 3 … in the given order (only where they change). */
    private void renumber(List<AppConfigObjectEntity> ordered) {
        int p = 0;
        for (AppConfigObjectEntity c : ordered) {
            if (!Objects.equals(c.getPosition(), ++p)) {
                c.setPosition(p);
                objectRepo.save(c);
            }
        }
    }

    /** Puts piece {@code row} at index {@code index} (null or too large: the end) of its parent's pieces and renumbers them. */
    private void placeAt(AppConfigObjectEntity row, Integer index) {
        List<AppConfigObjectEntity> siblings = pieceSiblings(row.getParentObject(), row);
        int at = index == null || index > siblings.size() ? siblings.size() : Math.max(0, index);
        siblings.add(at, row);
        renumber(siblings);
    }

    /**
     * Inserts a new node (renderables.md RN7.3, formDesigner.md DS6.2; phase
     * 1b-6): a row of {@code typeCode} with {@code code} under
     * {@code parentId} (into its slot {@code slot}, created when missing, when
     * given: {@code title}, {@code content} …), a piece at {@code position}
     * among the pieces there (from 0; null: at the end, the siblings
     * renumbered), with its {@code values} set (as {@link #setChildValues}).
     * Refused by the structure rules (FD22 A): the kind must fit the parent
     * ({@link #checkPlacement}), a piece's code be new in its renderer or
     * form (P92), and a converted renderer stays read-only (P123 A). Returns
     * the new row's id.
     */
    @Transactional
    public Long insertNode(Long parentId, String slot, String typeCode, String code, Integer position,
                           List<ChildValue> values) {
        return insertNode(parentId, slot, typeCode, code, position, values, List.of());
    }

    /**
     * {@link #insertNode(Long, String, String, String, Integer, List)} with
     * {@code children} inserted below the new row in the same change
     * (formDesigner.md DS4.1, DS6.2; phase D1a): e.g. a Table from a reverse
     * link with its columns. A child of a kind the parent holds in a relation
     * (a piece, a slot, a rule) goes in as the tree editor inserts it, with the
     * same structure rules; a row of a legacy collection type (a Table's
     * {@code GridTableColumn}) is added at the end of its list after the type
     * rows' check. A refused child refuses the whole insert.
     */
    @Transactional
    public Long insertNode(Long parentId, String slot, String typeCode, String code, Integer position,
                           List<ChildValue> values, List<InsertChild> children) {
        if (slot == null || slot.isBlank()) {
            AppConfigObjectEntity parent = objectRepo.findById(parentId)
                    .orElseThrow(() -> new IllegalArgumentException("Parent object not found: " + parentId));
            if (relationFor(parent, typeCode) == null && !pieceKinds().contains(typeCode)) {
                // a row of a legacy collection type on its own, e.g. a column
                // added to a stored Table (formDesigner.md DS4.16; phase D1b):
                // at the end of its list, one change like a child of an insert
                return insertChild(parentId, new InsertChild(typeCode, code, values == null ? List.of() : values,
                        children == null ? List.of() : children));
            }
        }
        Long id = insertOne(parentId, slot, typeCode, code, position, values);
        for (InsertChild child : children == null ? List.<InsertChild>of() : children) insertChild(id, child);
        return id;
    }

    private Long insertChild(Long parentId, InsertChild child) {
        AppConfigObjectEntity parent = objectRepo.findById(parentId)
                .orElseThrow(() -> new IllegalArgumentException("Parent object not found: " + parentId));
        Long id;
        if (relationFor(parent, child.typeCode()) != null || pieceKinds().contains(child.typeCode())) {
            id = insertOne(parentId, null, child.typeCode(), child.code(), null, child.values());
        } else {
            if (child.code() == null || child.code().isBlank()) throw new IllegalArgumentException("A new node needs a code");
            typeRepo.findByCode(child.typeCode())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + child.typeCode()));
            AppConfigObjectEntity row = add(new AddNodeRequest(parentId, child.typeCode(), child.code(), null));
            if (!child.values().isEmpty()) setChildValues(row.getId(), null, child.values());
            id = row.getId();
        }
        for (InsertChild grandChild : child.children()) insertChild(id, grandChild);
        return id;
    }

    private Long insertOne(Long parentId, String slot, String typeCode, String code, Integer position,
                           List<ChildValue> values) {
        AppConfigObjectEntity parent = objectRepo.findById(parentId)
                .orElseThrow(() -> new IllegalArgumentException("Parent object not found: " + parentId));
        requireType(parent);
        if (code == null || code.isBlank()) throw new IllegalArgumentException("A new node needs a code");
        if (slot != null && !slot.isBlank()) parent = slotRow(parent, slot);
        typeRepo.findByCode(typeCode).orElseThrow(() -> new IllegalArgumentException("Unknown type code: " + typeCode));
        checkPlacement(parent, typeCode, code, null);
        if (pieceKinds().contains(typeCode)) requireUniqueCode(ownerOf(parent), code, null);
        AppConfigObjectEntity row = add(new AddNodeRequest(parent.getId(), typeCode, code, null));
        if (isPiece(row)) placeAt(row, position);
        // an Input or a Table the editor inserts starts editable (RN15.16;
        // add() keeps F1's "not editable" for the older paths); its values may say otherwise
        if (FIELD_TYPES.contains(typeCode)) {
            setChildValues(row.getId(), null,
                    List.of(new ChildValue("Table".equals(typeCode) ? "TableEditable" : "Editable", "true", null)));
        }
        if (values != null && !values.isEmpty()) setChildValues(row.getId(), null, withLabel(typeCode, values));
        return row.getId();
    }

    /**
     * A new Input bound to a field gets the label from the field name when
     * the values name none (formDesigner.md DS4.1, DS4.5; FD31 B, phase D1a):
     * {@code foundedYear} becomes "Founded year".
     */
    static List<ChildValue> withLabel(String typeCode, List<ChildValue> values) {
        if (!"DataFormElement".equals(typeCode)) return values;
        String binding = null;
        for (ChildValue v : values) {
            if (INPUT_LABEL.equals(v.typeCode())) return values;
            if ("DataBinding".equals(v.typeCode())) binding = v.code();
        }
        String label = FieldLabels.fromFieldName(binding);
        if (label == null) return values;
        List<ChildValue> out = new java.util.ArrayList<>(values);
        out.add(new ChildValue(INPUT_LABEL, label, null));
        return out;
    }

    /** The type of an Input's label (V0075; FD31 B). */
    static final String INPUT_LABEL = "DataFormElementLabel";

    /**
     * Moves piece {@code id} under {@code newParentId} at {@code position}
     * among the pieces there (from 0; null: the end), renumbering the old and
     * the new siblings in the same change (formDesigner.md DS6.2; phase
     * 1b-6). A Group or Alert as the new parent means its content slot
     * (created when missing). Refused by the structure rules (FD22 A): only
     * pieces move, inside their own renderer or form, never into
     * themselves; the kind must fit the new parent (an Input stays in its
     * form's content slot); a converted renderer stays read-only (P123 A).
     */
    @Transactional
    public void moveNode(Long id, Long newParentId, Integer position) {
        moveNodes(List.of(id), newParentId, null, position);
    }

    /**
     * Moves pieces {@code ids} under {@code newParentId}, into its slot
     * {@code slot} when given (created when missing, as an insert does:
     * {@code addresses_footer}), as one block in the order of {@code ids}
     * (formDesigner.md DS4.2; phase D2a, item a3; D3's selection sends
     * several). One change: one step of the undo log. Without a slot, a Group
     * or Alert as the new parent means its content slot ({@link #moveNode}).
     *
     * <p><b>Position rule</b> (phase D3a, a3; rubber duck 16): {@code position}
     * is the index among the target's pieces <b>without the moved ones</b>
     * (from 0; null or too large: the end). All moving rows are checked and
     * detached first, then inserted as one block; the old parents and the
     * target are renumbered once. (Before D3a each id was placed on its own
     * among siblings that still held the next ones: {@code a b c d}, move
     * {@code [a, b]} one down gave {@code a c b d} instead of {@code c a b d}.)
     * An id inside another moved id is left out: it moves with it.
     */
    @Transactional
    public void moveNodes(List<Long> ids, Long newParentId, String slot, Integer position) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Nothing to move");
        Long parentId = newParentId;
        if (slot != null && !slot.isBlank()) {
            AppConfigObjectEntity owner = objectRepo.findById(newParentId)
                    .orElseThrow(() -> new IllegalArgumentException("Parent object not found: " + newParentId));
            requireType(owner);
            parentId = slotRow(owner, slot).getId();
        }
        List<AppConfigObjectEntity> rows = outermost(ids);
        AppConfigObjectEntity first = rows.get(0);
        if (!isPiece(first) && first.getParentObject() != null && first.getType().isCollection()
                && Objects.equals(first.getParentObject().getId(), parentId)) {
            moveInList(rows, position);
            return;
        }
        AppConfigObjectEntity target = null;
        for (AppConfigObjectEntity row : rows) {
            AppConfigObjectEntity t = checkedTarget(row, parentId);
            if (target != null && !Objects.equals(target.getId(), t.getId())) {
                throw structureRule("'" + row.getCode() + "' would go to '" + t.getCode() + "', the other pieces to '"
                        + target.getCode() + "': pieces moved together go to one place");
            }
            target = t;
        }
        Set<Long> moving = new HashSet<>();
        for (AppConfigObjectEntity row : rows) moving.add(row.getId());
        Map<Long, AppConfigObjectEntity> oldParents = new LinkedHashMap<>();
        for (AppConfigObjectEntity row : rows) {
            oldParents.putIfAbsent(row.getParentObject().getId(), row.getParentObject());
            row.setParentObject(target);
            objectRepo.save(row);
        }
        for (AppConfigObjectEntity old : oldParents.values()) {
            if (!Objects.equals(old.getId(), target.getId())) renumber(piecesWithout(old, moving));
        }
        List<AppConfigObjectEntity> rest = piecesWithout(target, moving);
        int at = position == null || position > rest.size() ? rest.size() : Math.max(0, position);
        rest.addAll(at, rows);
        renumber(rest);
    }

    /** The rows {@code ids} (each once, in the given order), without those inside another of them. */
    private List<AppConfigObjectEntity> outermost(List<Long> ids) {
        List<AppConfigObjectEntity> rows = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Long id : ids) {
            if (!seen.add(id)) continue;
            AppConfigObjectEntity row = objectRepo.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
            requireType(row);
            rows.add(row);
        }
        List<AppConfigObjectEntity> out = new ArrayList<>();
        for (AppConfigObjectEntity row : rows) {
            boolean inside = false;
            for (AppConfigObjectEntity r = row.getParentObject(); r != null && !inside; r = r.getParentObject()) {
                inside = seen.contains(r.getId());
            }
            if (!inside) out.add(row);
        }
        return out;
    }

    /** The pieces under {@code parent} in sibling order, without the rows {@code ids}. */
    private List<AppConfigObjectEntity> piecesWithout(AppConfigObjectEntity parent, Set<Long> ids) {
        return objectRepo.findByParentObject(parent).stream()
                .filter(c -> !ids.contains(c.getId()) && isPiece(c))
                .sorted(AppConfigObjectEntity.SIBLING_ORDER)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    /**
     * Rows of a legacy list (a Table's columns) move inside their own list
     * (formDesigner.md DS4.16; phase D1b): the rows of that type renumbered,
     * one change; the moved rows as one block at {@code position} among the
     * others (phase D3a).
     */
    private void moveInList(List<AppConfigObjectEntity> rows, Integer position) {
        AppConfigObjectEntity first = rows.get(0);
        Set<Long> moving = new HashSet<>();
        for (AppConfigObjectEntity row : rows) {
            if (row.getParentObject() == null || !Objects.equals(row.getParentObject().getId(), first.getParentObject().getId())
                    || !Objects.equals(row.getType().getId(), first.getType().getId())) {
                throw structureRule("'" + row.getCode() + "' is not in the list of '" + first.getCode() + "'");
            }
            moving.add(row.getId());
        }
        List<AppConfigObjectEntity> list = objectRepo.findByParentObject(first.getParentObject()).stream()
                .filter(c -> !moving.contains(c.getId()) && Objects.equals(c.getType().getId(), first.getType().getId()))
                .sorted(AppConfigObjectEntity.SIBLING_ORDER)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        int at = position == null || position > list.size() ? list.size() : Math.max(0, position);
        list.addAll(at, rows);
        renumber(list);
    }

    /**
     * The place piece {@code row} would move to under {@code newParentId}
     * (a Group or Alert means its content slot), after the structure rules
     * (FD22 A): only pieces move, inside their own renderer or form, never
     * into themselves, and the kind must fit the place.
     */
    private AppConfigObjectEntity checkedTarget(AppConfigObjectEntity row, Long newParentId) {
        if (!isPiece(row) || row.getParentObject() == null) {
            throw structureRule("Only pieces move; '" + row.getCode() + "' is a " + row.getType().getCode());
        }
        AppConfigObjectEntity target = objectRepo.findById(newParentId)
                .orElseThrow(() -> new IllegalArgumentException("Parent object not found: " + newParentId));
        requireType(target);
        if (relationFor(target, row.getType().getCode()) == null && isPiece(target)
                && metamodel.kind(target.getType().getCode()).flatMap(k -> k.relation("content")).isPresent()) {
            target = slotRow(target, "content");
        }
        for (AppConfigObjectEntity r = target; r != null; r = r.getParentObject()) {
            if (Objects.equals(r.getId(), row.getId())) {
                throw structureRule("'" + row.getCode() + "' cannot move into itself");
            }
        }
        AppConfigObjectEntity owner = ownerOf(row);
        if (!Objects.equals(owner == null ? null : owner.getId(), ownerOf(target) == null ? null : ownerOf(target).getId())) {
            throw structureRule("'" + row.getCode() + "' moves only inside its " + ownerWord(owner) + " '"
                    + (owner == null ? "?" : owner.getCode()) + "'");
        }
        checkPlacement(target, row.getType().getCode(), row.getCode(), row);
        return target;
    }

    /**
     * Copies a piece (phase 1b-6, mock-up mock-1b6 screen 2b; Duplicate,
     * Ctrl+D, FD75 A): the copy goes right after the original, with the new
     * code or, without one, the smallest free number ({@link #freeCode}:
     * {@code capacity2}; phase D2a); its derived codes follow it
     * ({@code organiser_title} becomes {@code organiser2_title}); a piece
     * inside it whose code the renderer or form has already gets the
     * smallest free number too ({@code jobs} → {@code jobs2}; P92) and takes
     * its own slots along ({@code jobs2_actions}); reload entries inside the
     * copy that name a renamed piece follow it (phase D2a).
     */
    private Long copyPiece(AppConfigObjectEntity source, String newCode) {
        AppConfigObjectEntity owner = ownerOf(source);
        Set<String> ownerCodes = pieceCodes(owner);
        String code = newCode != null ? newCode : freeCode(source.getCode(), ownerCodes);
        requireUniqueCode(owner, code, null);
        int index = pieceSiblings(source.getParentObject(), null).indexOf(source);
        Map<String, String> renamed = new java.util.HashMap<>();
        List<AppConfigObjectEntity> inside = new ArrayList<>();
        AppConfigObjectEntity copy = copyInto(source, source.getParentObject(), code, new HashSet<>(ownerCodes), renamed, inside);
        followRenamed(inside, renamed);
        placeAt(copy, index < 0 ? null : index + 1);
        return copy.getId();
    }

    /** The codes of the pieces of form or renderer {@code owner} (empty without one). */
    private Set<String> pieceCodes(AppConfigObjectEntity owner) {
        List<AppConfigObjectEntity> all = new ArrayList<>();
        if (owner != null) descendants(owner, all);
        Set<String> codes = new HashSet<>();
        for (AppConfigObjectEntity r : all) if (isPiece(r) && r.getCode() != null) codes.add(r.getCode());
        return codes;
    }

    /**
     * Copies piece {@code source} (with everything below it) under
     * {@code parent} as {@code code} (Duplicate, paste, a new wizard; phase
     * D4a, K2): its derived codes follow it ({@code organiser_title} →
     * {@code organiser2_title}); a piece inside whose code is in {@code taken}
     * gets the smallest free number ({@code jobs} → {@code jobs2}; P92) with
     * its own slots. {@code taken} grows by the codes the copy uses,
     * {@code renamed} by every renamed piece (old → new), {@code inside} by
     * the rows below the copy. The reload entries are left as they are:
     * {@link #followRenamed} after all copies of one step.
     */
    private AppConfigObjectEntity copyInto(AppConfigObjectEntity source, AppConfigObjectEntity parent, String code,
                                           Set<String> taken, Map<String, String> renamed,
                                           List<AppConfigObjectEntity> inside) {
        AppConfigObjectEntity copy = copyRecursive(source, parent, code, null);
        List<AppConfigObjectEntity> below = new ArrayList<>();
        descendants(copy, below);
        taken.add(code);
        String old = source.getCode();
        if (!code.equals(old)) renamed.put(old, code);
        for (AppConfigObjectEntity r : below) {
            if (!isKindRow(r) || r.getCode() == null) continue;
            String c = r.getCode();
            if (old != null && c.startsWith(old + "_") && !code.equals(old)) {
                c = code + c.substring(old.length());
            } else if (isPiece(r) && taken.contains(c)) {
                c = freeCode(c, taken);
            }
            if (!c.equals(r.getCode())) {
                String was = r.getCode();
                r.setCode(c);
                objectRepo.save(r);
                if (isPiece(r)) {
                    renamed.put(was, c);
                    // its own slots, layout, rules follow (tabJobs2_content, X7)
                    renameDerived(r, was, c);
                }
            }
            if (isPiece(r)) taken.add(c);
        }
        inside.addAll(below);
        return copy;
    }

    /** Reload entries among {@code rows} naming a renamed piece follow it (D2's a9, duck 12 X7). */
    private void followRenamed(List<AppConfigObjectEntity> rows, Map<String, String> renamed) {
        Set<String> reloadTypes = reloadTypes();
        for (AppConfigObjectEntity r : rows) {
            if (r.getType() != null && reloadTypes.contains(r.getType().getCode()) && renamed.containsKey(r.getCode())) {
                r.setCode(renamed.get(r.getCode()));
                objectRepo.save(r);
            }
        }
    }

    // ── The designer's D3 steps (formDesigner.md DS4.3, DS4.6, DS4.13; phase D3a) ──

    /** A kind in the admin's words: an Input for {@code DataFormElement}, else its code. */
    private static String kindWord(AppConfigObjectEntity row) {
        String type = row.getType() == null ? "row" : row.getType().getCode();
        return switch (type) {
            case "DataFormElement" -> "Input";
            case "DataForm" -> "form";
            default -> type;
        };
    }

    private static String kindOf(AppConfigObjectEntity row) {
        return row.getType() == null ? null : row.getType().getCode();
    }

    /**
     * Deletes several pieces in one change (formDesigner.md DS4.13; phase
     * D3a, a3): {@link #deleteNode} for each, so the reload entries naming
     * every deleted subtree are cleaned; an id inside another given id goes
     * with it.
     */
    @Transactional
    public void deleteNodes(List<Long> ids) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Nothing to delete");
        for (AppConfigObjectEntity row : outermost(ids)) deleteNode(row.getId());
    }

    /**
     * Sets the same values on several pieces in one change (formDesigner.md
     * DS4.13; phase D3a, a3): each value names a property by its
     * <b>name</b> ({@code editable}, {@code mandatory}), written as the row
     * type of each piece's kind ({@code Editable}, {@code TableEditable},
     * {@code FormRefEditable}). A piece whose kind lacks the property refuses
     * the whole step ("staff is a Table: it has no mandatory").
     */
    @Transactional
    public void setNodesValues(List<Long> ids, List<ChildValue> values) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Nothing selected");
        List<AppConfigObjectEntity> rows = new ArrayList<>();
        for (Long id : ids) {
            rows.add(objectRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Node not found: " + id)));
        }
        Map<Long, List<ChildValue>> mapped = new LinkedHashMap<>();
        for (AppConfigObjectEntity row : rows) {
            requireType(row);
            mapped.put(row.getId(), byName(row, kindOf(row), values));
        }
        for (Map.Entry<Long, List<ChildValue>> e : mapped.entrySet()) setChildValues(e.getKey(), null, e.getValue());
    }

    /**
     * Values named by property name for a row of {@code kind}: each becomes
     * a value of that property's row type. A multi-valued property takes one
     * value per member, or one value "1 : 2" split at ":" or ","; an enum
     * property given only as code gets it as its enum value too.
     */
    private List<ChildValue> byName(AppConfigObjectEntity row, String kind, List<ChildValue> values) {
        List<ChildValue> out = new ArrayList<>();
        for (ChildValue v : values == null ? List.<ChildValue>of() : values) {
            PropertyDescriptor p = metamodel.kind(kind).flatMap(k -> k.property(v.typeCode())).orElseThrow(() ->
                    structureRule("'" + row.getCode() + "' is " + article(kind) + " " + kindWord(row)
                            + ": it has no " + v.typeCode()));
            if (p.multiValued() && v.code() != null && v.code().matches(".*[:,].*")) {
                for (String part : v.code().split("[:,]")) {
                    if (!part.isBlank()) out.add(new ChildValue(p.typeCode(), part.strip(), null));
                }
            } else if (p.enumValued() && v.enumValue() == null && v.code() != null && !v.code().isEmpty()) {
                out.add(new ChildValue(p.typeCode(), v.code(), v.code()));
            } else {
                out.add(new ChildValue(p.typeCode(), v.code(), v.enumValue()));
            }
        }
        return out;
    }

    private static String article(String kind) {
        return kind != null && "AEIOU".indexOf(Character.toUpperCase(kindWordOf(kind).charAt(0))) >= 0 ? "an" : "a";
    }

    private static String kindWordOf(String kind) {
        return "DataFormElement".equals(kind) ? "Input" : kind;
    }

    /** The value named {@code name} in {@code values} (code, else enum value), or null. */
    private static String valueNamed(List<ChildValue> values, String name) {
        if (values == null) return null;
        for (ChildValue v : values) {
            if (name.equals(v.typeCode())) {
                String s = v.code() != null && !v.code().isBlank() ? v.code() : v.enumValue();
                return s == null || s.isBlank() ? null : s.strip();
            }
        }
        return null;
    }

    // ── Wrap (formDesigner.md DS4.3; FD26 A, FD44 A; phase D3a, a1) ──

    /** The admin's words for wrapping: Grid is a Box with a GridLayout. */
    static final Set<String> WRAP_KINDS = Set.of("Group", "Box", "Grid", "Tabs");

    /**
     * Wraps sibling pieces {@code ids} in a new container in one change
     * (formDesigner.md DS4.3; phase D3a, a1): {@code kind} Group, Box, Grid
     * (a Box with a GridLayout, {@code columns} required, 2 by default) or
     * Tabs (one Tab {@code tab<n>}, the smallest free number from 1, its label
     * optional); the container, coded {@code code} (chosen by the screen,
     * unique in the form), takes the place of the first piece (sibling
     * order) and the pieces move into it in their sibling order through
     * {@link #moveNodes}, so the whole-chain check and the renumbering are
     * the move's. A Group with a {@code title} value gets its title slot with
     * one Literal {@code <code>_label}. Refused with the admin's words
     * (pieces not side by side, a Tab or Step, the Wizard, a column, the form).
     *
     * @return the new container's id
     */
    @Transactional
    public Long wrapNodes(List<Long> ids, String kind, String code, List<ChildValue> values) {
        if (ids == null || ids.isEmpty()) throw structureRule("Nothing to wrap: select the pieces first");
        if (!WRAP_KINDS.contains(kind)) {
            throw new IllegalArgumentException("Wrap in Group, Box, Grid or Tabs, not " + kind);
        }
        List<AppConfigObjectEntity> rows = new ArrayList<>();
        for (Long id : new java.util.LinkedHashSet<>(ids)) {
            AppConfigObjectEntity row = objectRepo.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
            requireType(row);
            rows.add(row);
        }
        for (AppConfigObjectEntity row : rows) {
            String type = kindOf(row);
            if ("DataForm".equals(type)) throw structureRule("the form itself cannot be wrapped");
            if ("Tab".equals(type)) throw structureRule("a tab stands only in a tab bar: " + row.getCode() + " cannot be wrapped");
            if ("Step".equals(type)) throw structureRule("a step stands only in a wizard: " + row.getCode() + " cannot be wrapped");
            if ("Wizard".equals(type)) throw structureRule("a wizard must stay alone in its form: " + row.getCode() + " cannot be wrapped");
            if ("GridTableColumn".equals(type) || "TableColumn".equals(type)) {
                throw structureRule("a column belongs to its table: " + row.getCode() + " cannot be wrapped");
            }
            if (!isPiece(row) || row.getParentObject() == null) {
                throw structureRule("only pieces can be wrapped: " + row.getCode() + " is " + article(type) + " " + kindWord(row));
            }
        }
        AppConfigObjectEntity parent = rows.get(0).getParentObject();
        for (AppConfigObjectEntity row : rows) {
            if (!Objects.equals(row.getParentObject().getId(), parent.getId())) {
                throw structureRule("not side by side in one place: " + row.getCode() + " stands in "
                        + placeWords(row.getParentObject()) + ", " + rows.get(0).getCode() + " in " + placeWords(parent));
            }
        }
        List<AppConfigObjectEntity> siblings = pieceSiblings(parent, null);
        rows.sort(Comparator.comparingInt(siblings::indexOf));
        int index = siblings.indexOf(rows.get(0));
        String type = "Grid".equals(kind) ? "Box" : kind;
        Long containerId = insertOne(parent.getId(), null, type, code, index, null);
        AppConfigObjectEntity container = objectRepo.findById(containerId).orElseThrow();
        AppConfigObjectEntity into = container;
        switch (kind) {
            case "Group" -> {
                into = slotRow(container, "content");
                String title = valueNamed(values, "title");
                if (title != null) {
                    insertOne(container.getId(), "title", "Literal", code + "_label", null,
                            List.of(new ChildValue(propertyType("Literal", "value"), title, null)));
                }
            }
            case "Grid" -> {
                String columns = valueNamed(values, "columns");
                writeLayout(container, "GridLayout", List.of(new ChildValue("columns", columns == null ? "2" : columns, null)));
            }
            case "Tabs" -> {
                Set<String> taken = new HashSet<>();
                List<AppConfigObjectEntity> all = new ArrayList<>();
                descendants(ownerOf(container), all);
                for (AppConfigObjectEntity r : all) if (isPiece(r) && r.getCode() != null) taken.add(r.getCode());
                int n = 1;
                while (taken.contains("tab" + n)) n++;
                String label = valueNamed(values, "label");
                Long tabId = insertOne(container.getId(), null, "Tab", "tab" + n, null, label == null ? null
                        : List.of(new ChildValue(propertyType("Tab", "label"), label, null)));
                into = slotRow(objectRepo.findById(tabId).orElseThrow(), "content");
            }
            default -> { }
        }
        moveNodes(rows.stream().map(AppConfigObjectEntity::getId).toList(), into.getId(), null, 0);
        return containerId;
    }

    /** A place in the admin's words: "the Box name_row", "the Tab tabDetails", "the form contactForm". */
    private String placeWords(AppConfigObjectEntity place) {
        AppConfigObjectEntity shown = place;
        if (!isPiece(place) && place.getParentObject() != null && !isFormRow(place)) shown = place.getParentObject();
        return "the " + kindWord(shown) + " " + shown.getCode();
    }

    // ── Unwrap (formDesigner.md DS4.3; FD51 A, FD56 A; phase D3a, a2) ──

    /**
     * Unwraps a Group, Box, Tabs or Wizard in one change (formDesigner.md
     * DS4.3; phase D3a, a2): its pieces (a Group's content, a Box's children,
     * every Tab's or Step's content in page order) take the container's
     * place in their order; the container goes with its title slot, layout
     * rows, pages and their labels, a Wizard's summary and after-Finish.
     * With {@code keepRule} (FD56 A; null means kept, the confirmation's tick
     * is on by default) the container's visibility rule, or a page's, is
     * written on every piece without a rule of its own, with the rule's
     * reload entries as reload rows of the piece's kind where it lacks them
     * (rubber duck 16: the reverse of the tidy-up); a piece with a rule of
     * its own keeps it. A Tabs and a Tab (a Wizard and a Step) both with a
     * rule are refused with the tick: "two rules cannot stand on one piece".
     * A single Tab or Step is refused (use Move to tab or Delete).
     */
    @Transactional
    public void unwrapNode(Long id, Boolean keepRule) {
        AppConfigObjectEntity container = objectRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
        requireType(container);
        String type = kindOf(container);
        if ("Tab".equals(type)) {
            throw structureRule("a tab's pieces cannot stand in a tab bar: use Move to tab or Delete");
        }
        if ("Step".equals(type)) {
            throw structureRule("a step's pieces cannot stand in a wizard: use Move to step or Delete");
        }
        if (!Set.of("Group", "Box", "Tabs", "Wizard").contains(type) || container.getParentObject() == null) {
            throw structureRule("only a Group, a Box, a Tabs or a Wizard can be unwrapped, not "
                    + article(type) + " " + kindWord(container) + " (" + container.getCode() + ")");
        }
        boolean keep = keepRule == null || keepRule;
        RuleRows.RuleKey own = RuleRows.of(objectRepo, container);
        // the pieces in order, each with the container (or page) whose rule it would take
        List<AppConfigObjectEntity> pieces = new ArrayList<>();
        Map<Long, AppConfigObjectEntity> ruleSource = new java.util.HashMap<>();
        switch (type) {
            case "Group" -> {
                AppConfigObjectEntity content = singleChild(container, "GroupContent");
                if (content != null) pieces.addAll(pieceSiblings(content, null));
                pieces.forEach(p -> ruleSource.put(p.getId(), container));
            }
            case "Box" -> {
                pieces.addAll(pieceSiblings(container, null));
                pieces.forEach(p -> ruleSource.put(p.getId(), container));
            }
            default -> {
                String pageContent = "Tabs".equals(type) ? "TabContent" : "StepContent";
                for (AppConfigObjectEntity page : pieceSiblings(container, null)) {
                    RuleRows.RuleKey pageRule = RuleRows.of(objectRepo, page);
                    if (keep && own != null && pageRule != null) {
                        throw structureRule("two rules cannot stand on one piece: the " + kindWord(container) + " "
                                + container.getCode() + " (" + RuleRows.name(own) + ") and its " + kindWord(page)
                                + " " + page.getCode() + " (" + RuleRows.name(pageRule) + ") both have a rule;"
                                + " remove one first");
                    }
                    AppConfigObjectEntity content = singleChild(page, pageContent);
                    List<AppConfigObjectEntity> inPage = content == null ? List.of() : pieceSiblings(content, null);
                    for (AppConfigObjectEntity p : inPage) ruleSource.put(p.getId(), pageRule != null ? page : container);
                    pieces.addAll(inPage);
                }
            }
        }
        if (keep) {
            for (AppConfigObjectEntity piece : pieces) {
                AppConfigObjectEntity source = ruleSource.get(piece.getId());
                RuleRows.RuleKey rule = RuleRows.of(objectRepo, source);
                if (rule == null || RuleRows.ruleRow(objectRepo, piece) != null) continue;
                if (!metamodel.allowsChild(kindOf(piece), RuleRows.RULE)) continue;
                RuleRows.write(objectRepo, typeRepo, piece, rule);
                String reloadType = ConfigReferenceIndex.reloadTypeOf(metamodel, kindOf(piece));
                if (reloadType == null) continue;
                Set<String> has = new HashSet<>();
                for (AppConfigObjectEntity r : reloadRows(piece)) has.add(r.getCode());
                for (AppConfigObjectEntity entry : reloadRows(source)) {
                    if (entry.getCode() != null && has.add(entry.getCode())) {
                        add(new AddNodeRequest(piece.getId(), reloadType, entry.getCode(), null));
                    }
                }
            }
        }
        AppConfigObjectEntity parent = container.getParentObject();
        int index = pieceSiblings(parent, null).indexOf(container);
        if (!pieces.isEmpty()) moveNodes(pieces.stream().map(AppConfigObjectEntity::getId).toList(), parent.getId(), null, index);
        deleteRecursive(container);
        renumber(pieceSiblings(parent, container));
    }

    /** The reload rows of {@code row} (its {@code …ReloadOnChangeOf} children), in list order. */
    private List<AppConfigObjectEntity> reloadRows(AppConfigObjectEntity row) {
        Set<String> types = reloadTypes();
        return objectRepo.findByParentObject(row).stream()
                .filter(c -> c.getType() != null && types.contains(c.getType().getCode()))
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList();
    }

    // ── Layout and hints (formDesigner.md DS4.6; phase D3a, a4 and a5) ──

    /** The layouts a Box or a slot may have (the relation {@code layout}). */
    static final Set<String> LAYOUT_KINDS = Set.of("HBoxLayout", "VBoxLayout", "GridLayout", "FormLayout");

    /**
     * Sets the layout of a Box ({@code slot} null) or of the slot
     * {@code slot} ("content") of a Group, Tab, Step or the form (created
     * when missing) in one change (formDesigner.md DS4.6; phase D3a, a4): the
     * same kind updates the values of its row; another kind replaces the row
     * by a new {@code <owner or slot>_layout} with {@code values}. Values by
     * property name: {@code columns} (a GridLayout gets 2 when none is
     * given), {@code columnsWhenCompact}, {@code columnWeights} ("1 : 1"),
     * {@code keepInOneLine}, {@code spacing} …
     */
    @Transactional
    public void setLayout(Long ownerId, String slot, String kind, List<ChildValue> values) {
        AppConfigObjectEntity owner = objectRepo.findById(ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + ownerId));
        requireType(owner);
        if (!LAYOUT_KINDS.contains(kind)) {
            throw new IllegalArgumentException("A layout is an HBoxLayout, VBoxLayout, GridLayout or FormLayout, not " + kind);
        }
        AppConfigObjectEntity place = slot == null || slot.isBlank() ? owner : slotRow(owner, slot);
        writeLayout(place, kind, values);
    }

    private void writeLayout(AppConfigObjectEntity place, String kind, List<ChildValue> values) {
        var relation = metamodel.kind(kindOf(place)).flatMap(k -> k.relation("layout")).orElse(null);
        if (relation == null || !relation.allowedKinds().contains(kind)) {
            throw structureRule("'" + place.getCode() + "' (" + kindWord(place) + ") has no layout of its own"
                    + (relation == null ? "" : " of kind " + kind));
        }
        AppConfigObjectEntity existing = null;
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(place)) {
            if (c.getType() != null && relation.allowedKinds().contains(c.getType().getCode())) existing = c;
        }
        List<ChildValue> given = values == null ? new ArrayList<>() : new ArrayList<>(values);
        if (existing != null && kind.equals(kindOf(existing))) {
            setChildValues(existing.getId(), null, byName(existing, kind, given));
            return;
        }
        if (existing != null) deleteRecursive(existing);
        if ("GridLayout".equals(kind) && valueNamed(given, "columns") == null) given.add(new ChildValue("columns", "2", null));
        String code = place.getCode() + "_layout";
        checkPlacement(place, kind, code, null);
        AppConfigObjectEntity layout = add(new AddNodeRequest(place.getId(), kind, code, null));
        if (!given.isEmpty()) setChildValues(layout.getId(), null, byName(layout, kind, given));
    }

    /**
     * Sets the layout hints of piece {@code id} in one change
     * (formDesigner.md DS4.6; phase D3a, a5): values by property name
     * ({@code stretch}, {@code columnSpan}, {@code alignment}, {@code label},
     * {@code spanBothColumns}; an empty value removes it) on its
     * {@code <code>_hints} row, created when missing and removed when no
     * value is left.
     */
    @Transactional
    public void setHints(Long id, List<ChildValue> values) {
        AppConfigObjectEntity piece = objectRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
        requireType(piece);
        if (!isPiece(piece)) throw structureRule("only pieces have layout hints, not '" + piece.getCode() + "'");
        AppConfigObjectEntity hints = singleChild(piece, "LayoutHints");
        boolean anyValue = values != null && values.stream().anyMatch(v -> !v.isDelete());
        if (hints == null && !anyValue) return;
        if (hints == null) hints = slotRow(piece, "hints");
        setChildValues(hints.getId(), null, byName(hints, "LayoutHints", values));
        if (objectRepo.findByParentObject(hints).isEmpty()) objectRepo.delete(hints);
    }

    // ── The rule tidy-up (formDesigner.md DS4.3; FD52 A, FD82 A, FD85 A; phase D3a, a6) ──

    /** What the tidy-up writes: the answer, the rows that go, the reload entries the container gets. */
    private record TidyPlan(sciens.cyrodracs.appconfig.RuleTidyUp answer, List<AppConfigObjectEntity> out,
                            AppConfigObjectEntity container, String reloadType, List<String> in) {}

    /** The tidy-up proposal under container {@code containerId}, without a write (the query {@code configRuleTidyUp}). */
    @Transactional(readOnly = true)
    public sciens.cyrodracs.appconfig.RuleTidyUp tidyUp(Long containerId) {
        return planTidyUp(containerId).answer();
    }

    /**
     * Applies the tidy-up under container {@code containerId} in one change
     * (formDesigner.md DS4.3; phase D3a, a6): recomputed here, never from a
     * list of the client; the same code as {@link #tidyUp}.
     */
    @Transactional
    public void applyTidyUp(Long containerId) {
        TidyPlan plan = planTidyUp(containerId);
        for (AppConfigObjectEntity row : plan.out()) deleteRecursive(row);
        for (String trigger : plan.in()) add(new AddNodeRequest(plan.container().getId(), plan.reloadType(), trigger, null));
    }

    /** The kind of a container that has a tidy-up (FD82 A). */
    static final Set<String> TIDY_KINDS = Set.of("Group", "Box", "Tab", "Step");

    /**
     * The tidy-up after a container got a rule (FD52 A, FD82 A, FD85 A):
     * <ul>
     *   <li>the pieces inside whose nearest container with a rule is this
     *       one and whose own rule is the same ({@link RuleRows#same}): their
     *       rule rows go;</li>
     *   <li>the trigger: a path-form rule's first field; for a rule by
     *       expression the reload entries every such piece has (none in
     *       common: no reload goes in or out, the note says so);</li>
     *   <li>a piece's reload entries on the trigger go only when it has no
     *       other rule (check, editability rule) and reloads nothing else for
     *       itself (a Table its rows, inline forms, an Input with a list):
     *       else they are kept, with the reason;</li>
     *   <li>the container gets its own reload entries on the trigger it lacks
     *       (its kind's reload row type).</li>
     * </ul>
     */
    private TidyPlan planTidyUp(Long containerId) {
        AppConfigObjectEntity container = objectRepo.findById(containerId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + containerId));
        requireType(container);
        RuleRows.RuleKey rule = TIDY_KINDS.contains(kindOf(container)) ? RuleRows.of(objectRepo, container) : null;
        sciens.cyrodracs.appconfig.RuleTidyUp none = sciens.cyrodracs.appconfig.RuleTidyUp.none(RuleRows.name(rule));
        if (rule == null) return new TidyPlan(none, List.of(), container, null, List.of());
        List<AppConfigObjectEntity> same = new ArrayList<>();
        collectSameRule(container, rule, same);
        if (same.isEmpty()) return new TidyPlan(none, List.of(), container, null, List.of());
        String ruleName = RuleRows.name(rule);
        List<sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow> outRows = new ArrayList<>();
        List<sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow> inRows = new ArrayList<>();
        List<sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow> kept = new ArrayList<>();
        List<AppConfigObjectEntity> out = new ArrayList<>();
        for (AppConfigObjectEntity piece : same) {
            out.add(RuleRows.ruleRow(objectRepo, piece));
            outRows.add(new sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow(piece.getCode(), "rule " + ruleName, null));
        }
        // the trigger
        List<String> triggers = new ArrayList<>();
        if (rule.pathField() != null) {
            triggers.add(rule.pathField());
        } else {
            java.util.LinkedHashSet<String> common = null;
            for (AppConfigObjectEntity piece : same) {
                java.util.LinkedHashSet<String> codes = new java.util.LinkedHashSet<>();
                for (AppConfigObjectEntity r : reloadRows(piece)) if (r.getCode() != null) codes.add(r.getCode());
                if (common == null) common = codes; else common.retainAll(codes);
            }
            if (common != null) triggers.addAll(common);
        }
        String note = triggers.isEmpty() ? "no common trigger: reloads kept" : null;
        for (AppConfigObjectEntity piece : same) {
            String reason = keepsReloads(piece);
            for (AppConfigObjectEntity r : reloadRows(piece)) {
                if (!triggers.contains(r.getCode())) continue;
                var row = new sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow(piece.getCode(), "reload " + r.getCode(), reason);
                if (reason == null) {
                    out.add(r);
                    outRows.add(row);
                } else {
                    kept.add(row);
                }
            }
        }
        String reloadType = ConfigReferenceIndex.reloadTypeOf(metamodel, kindOf(container));
        List<String> in = new ArrayList<>();
        if (reloadType != null) {
            Set<String> has = new HashSet<>();
            for (AppConfigObjectEntity r : reloadRows(container)) has.add(r.getCode());
            for (String t : triggers) {
                if (has.add(t)) {
                    in.add(t);
                    inRows.add(new sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow(container.getCode(), "reload " + t, null));
                }
            }
        }
        return new TidyPlan(new sciens.cyrodracs.appconfig.RuleTidyUp(ruleName, List.copyOf(outRows), List.copyOf(inRows),
                List.copyOf(kept), note), out, container, reloadType, in);
    }

    /**
     * The pieces below {@code node} with the rule {@code rule} whose nearest
     * container with a rule is the one asked for: a piece with another rule
     * is not looked into; one with the same rule is (its rule goes too).
     */
    private void collectSameRule(AppConfigObjectEntity node, RuleRows.RuleKey rule, List<AppConfigObjectEntity> out) {
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(node).stream()
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList()) {
            if (isPiece(c)) {
                RuleRows.RuleKey own = RuleRows.of(objectRepo, c);
                if (own != null && !RuleRows.same(own, rule)) continue;
                if (own != null) out.add(c);
                collectSameRule(c, rule, out);
            } else if (isKindRow(c) && !RuleRows.RULE.equals(kindOf(c))) {
                collectSameRule(c, rule, out); // a slot (content, title …)
            }
        }
    }

    /**
     * Why piece {@code piece} keeps its reload entries on the trigger (FD85
     * A), or null when they may go: another rule (a check, an editability
     * rule), or it reloads something for itself (a Table its rows, inline
     * forms, an Input its list).
     */
    private String keepsReloads(AppConfigObjectEntity piece) {
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(piece)) {
            String t = kindOf(c);
            if ("ValidityRule".equals(t)) return "has the check " + ruleExpression(c, "ValidityExpressionRef");
            if ("EditabilityRule".equals(t)) return "has the editability rule " + ruleExpression(c, "EditabilityExpressionRef");
        }
        String type = kindOf(piece);
        if ("Table".equals(type)) return "reloads its rows";
        if ("FormRef".equals(type)) return "reloads its inline forms";
        if ("DataFormElement".equals(type) && singleChild(piece, "EntityProviderRef") != null) return "reloads its list";
        return null;
    }

    private String ruleExpression(AppConfigObjectEntity rule, String refType) {
        AppConfigObjectEntity ref = singleChild(rule, refType);
        return ref == null || ref.getCode() == null ? rule.getCode() : ref.getCode();
    }
    // ── Paste (formDesigner.md DS4.12; FD20 A, FD44 A; phase D4a, K2) ──

    /**
     * What a paste wrote: each pasted piece (the outermost ones and every
     * piece inside them) with its source row, the reload entries removed
     * ("price: reload on priceKind removed (not in eventSeriesForm)") and the
     * target form.
     */
    public record PasteResult(List<PastedPiece> pieces, List<String> removedReloads, AppConfigObjectEntity targetForm) {}

    /** A pasted piece: the row it was copied from and the copy (which has its code and the copied values). */
    public record PastedPiece(AppConfigObjectEntity source, AppConfigObjectEntity copy) {}

    /**
     * Pastes copies of rows {@code ids} (pieces of any form) under
     * {@code parentId} (its slot {@code slot} when given, created when
     * missing; a form or a piece with a content slot means that slot) as one
     * block at {@code position} among the pieces there (null: the end), in
     * tree order; an id inside another given id goes with it (formDesigner.md
     * DS4.12; phase D4a, K2). One change: all or nothing.
     * <ul>
     *   <li>codes: a code the target form has already gets the smallest free
     *       number (P92), its derived rows follow, reload entries inside the
     *       copies naming a renamed piece follow it;</li>
     *   <li>a reload entry naming a piece outside the copies is kept when the
     *       target form has a piece with that code, else removed and named;</li>
     *   <li>every copy passes the placement rules as a moved row (its inside
     *       too); the build check of the change refuses the rest
     *       ({@code WIZARD_NOT_ALONE}, {@code FORM_EMBEDS_ITSELF} …).</li>
     * </ul>
     * A row that no longer exists is refused ("row 1234 no longer exists").
     */
    @Transactional
    public PasteResult pasteNodes(List<Long> ids, Long parentId, String slot, Integer position) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Nothing to paste");
        for (Long id : ids) {
            if (objectRepo.findById(id).isEmpty()) throw new IllegalArgumentException("row " + id + " no longer exists");
        }
        AppConfigObjectEntity target = pasteTarget(parentId, slot);
        AppConfigObjectEntity form = ownerOf(target);
        if (form == null || !isFormRow(form)) {
            throw structureRule("pieces are pasted into a form, not into '" + target.getCode() + "'");
        }
        List<AppConfigObjectEntity> sources = new ArrayList<>(outermost(ids));
        for (AppConfigObjectEntity row : sources) {
            if (!isPiece(row) || row.getParentObject() == null) {
                throw structureRule("only pieces are copied; '" + row.getCode() + "' is " + article(kindOf(row)) + " "
                        + kindWord(row));
            }
        }
        sources.sort(this::treeOrder);
        Set<String> before = pieceCodes(form);
        Set<String> taken = new HashSet<>(before);
        Map<String, String> renamed = new java.util.HashMap<>();
        List<AppConfigObjectEntity> inside = new ArrayList<>();
        List<AppConfigObjectEntity> copies = new ArrayList<>();
        List<PastedPiece> pieces = new ArrayList<>();
        for (AppConfigObjectEntity source : sources) {
            String code = taken.contains(source.getCode()) ? freeCode(source.getCode(), taken) : source.getCode();
            List<AppConfigObjectEntity> below = new ArrayList<>();
            AppConfigObjectEntity copy = copyInto(source, target, code, taken, renamed, below);
            copies.add(copy);
            inside.add(copy);
            inside.addAll(below);
            pieces.add(new PastedPiece(source, copy));
            pieces.addAll(pairPieces(source, copy));
        }
        followRenamed(inside, renamed);
        // reload entries naming a piece outside the copies
        Set<String> copied = new HashSet<>();
        for (AppConfigObjectEntity r : inside) if (isPiece(r) && r.getCode() != null) copied.add(r.getCode());
        Set<String> reloadTypes = reloadTypes();
        List<String> removed = new ArrayList<>();
        for (AppConfigObjectEntity r : inside) {
            if (r.getType() == null || !reloadTypes.contains(r.getType().getCode()) || r.getCode() == null) continue;
            if (copied.contains(r.getCode()) || before.contains(r.getCode())) continue;
            AppConfigObjectEntity piece = r.getParentObject();
            removed.add((piece == null ? "?" : piece.getCode()) + ": reload on " + r.getCode() + " removed (not in "
                    + form.getCode() + ")");
            objectRepo.delete(r);
        }
        for (AppConfigObjectEntity copy : copies) checkPlacement(target, kindOf(copy), copy.getCode(), copy);
        Set<Long> copyIds = new HashSet<>();
        for (AppConfigObjectEntity c : copies) copyIds.add(c.getId());
        List<AppConfigObjectEntity> rest = piecesWithout(target, copyIds);
        int at = position == null || position > rest.size() ? rest.size() : Math.max(0, position);
        rest.addAll(at, copies);
        renumber(rest);
        return new PasteResult(pieces, removed, form);
    }

    /** The step name of a paste: "paste 2 pieces into contactForm" (rows that no longer exist not counted). */
    @Transactional(readOnly = true)
    public String pasteStepName(List<Long> ids, Long parentId) {
        List<Long> existing = (ids == null ? List.<Long>of() : ids).stream()
                .filter(id -> objectRepo.findById(id).isPresent()).toList();
        int n = existing.isEmpty() ? 0 : outermost(existing).size();
        AppConfigObjectEntity form = objectRepo.findById(parentId).map(this::ownerOf).orElse(null);
        return "paste " + n + (n == 1 ? " piece" : " pieces") + " into " + (form == null ? "#" + parentId : form.getCode());
    }

    /** The place a paste goes: the slot when given; a form's content slot; a piece's content slot. */
    private AppConfigObjectEntity pasteTarget(Long parentId, String slot) {
        AppConfigObjectEntity target = objectRepo.findById(parentId)
                .orElseThrow(() -> new IllegalArgumentException("Parent object not found: " + parentId));
        requireType(target);
        if (slot != null && !slot.isBlank()) return slotRow(target, slot);
        if (isFormRow(target)) {
            AppConfigObjectEntity content = contentSlotFor(target);
            return content == null ? target : content;
        }
        if (isPiece(target) && relationFor(target, "DataFormElement") == null
                && metamodel.kind(target.getType().getCode()).flatMap(k -> k.relation("content")).isPresent()) {
            return slotRow(target, "content");
        }
        return target;
    }

    /** The pieces inside {@code copy} paired with those inside {@code source} (same shape, sibling order). */
    private List<PastedPiece> pairPieces(AppConfigObjectEntity source, AppConfigObjectEntity copy) {
        List<PastedPiece> out = new ArrayList<>();
        List<AppConfigObjectEntity> a = objectRepo.findByParentObject(source).stream()
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList();
        List<AppConfigObjectEntity> b = objectRepo.findByParentObject(copy).stream()
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList();
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            if (isPiece(b.get(i))) out.add(new PastedPiece(a.get(i), b.get(i)));
            out.addAll(pairPieces(a.get(i), b.get(i)));
        }
        return out;
    }

    /** Tree order: the rows' chains of sibling places from the root compared one by one. */
    private int treeOrder(AppConfigObjectEntity x, AppConfigObjectEntity y) {
        List<AppConfigObjectEntity> a = chain(x);
        List<AppConfigObjectEntity> b = chain(y);
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            if (Objects.equals(a.get(i).getId(), b.get(i).getId())) continue;
            int c = AppConfigObjectEntity.SIBLING_ORDER.compare(a.get(i), b.get(i));
            if (c != 0) return c;
            return Long.compare(a.get(i).getId(), b.get(i).getId());
        }
        return Integer.compare(a.size(), b.size());
    }

    private static List<AppConfigObjectEntity> chain(AppConfigObjectEntity row) {
        List<AppConfigObjectEntity> out = new ArrayList<>();
        for (AppConfigObjectEntity r = row; r != null; r = r.getParentObject()) out.add(0, r);
        return out;
    }
    // ── Duplicate for this place (formDesigner.md DS4.11; FD15 A, FD44 A; phase D4a, K3) ──

    /** The rows that name the form a place opens: a table's row form, inline forms, a menu entry, a list's ＋ Add, after Finish. */
    static final Set<String> FORM_USE_TYPES = Set.of("GridDataFormRef", "FormRefForm", "ViewNodeDataFormRef",
            "ViewNodeAddFormRef", "WizardAfterFinish");

    /**
     * Copies the form that row {@code useRowId} names ({@code ConfigUse.nodeId}
     * of a use of kind FORM: one of {@link #FORM_USE_TYPES}) as
     * {@code newCode} (null: the smallest free number among the forms,
     * {@code employmentForm2}; a taken code is refused), its slots renamed with
     * it, and points only that row at the copy, in one change
     * (formDesigner.md DS4.11; phase D4a, K3). The step targets the new form
     * (D2's rule: a step that makes a form targets it); the form it started
     * from is kept by the screen.
     *
     * @return the new form's id
     */
    @Transactional
    public Long duplicateFormForPlace(Long useRowId, String newCode) {
        AppConfigObjectEntity use = objectRepo.findById(useRowId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + useRowId));
        requireType(use);
        if (!FORM_USE_TYPES.contains(kindOf(use))) throw structureRule("this row does not open a form");
        String formCode = value(use) != null ? value(use) : use.getEnumValue();
        AppConfigObjectEntity form = null;
        AppConfigObjectEntity root = null;
        for (AppConfigObjectEntity r = use; r != null; r = r.getParentObject()) root = r;
        for (AppConfigObjectEntity f : objectRepo.findByParentObject(root)) {
            if (isFormRow(f) && Objects.equals(f.getCode(), formCode)) form = f;
        }
        if (form == null) throw structureRule("the form " + formCode + " does not exist");
        if (newCode != null) {
            for (AppConfigObjectEntity f : objectRepo.findByParentObject(form.getParentObject())) {
                if (isFormRow(f) && newCode.equals(f.getCode())) {
                    throw structureRule("the form " + newCode + " exists already");
                }
            }
        }
        Long copyId = copyNode(form.getId(), newCode);
        String copyCode = objectRepo.findById(copyId).orElseThrow().getCode();
        if (use.getCode() != null) use.setCode(copyCode);
        if (use.getEnumValue() != null) use.setEnumValue(copyCode);
        objectRepo.save(use);
        return copyId;
    }

    /** The step name of {@link #duplicateFormForPlace}: "duplicate employmentForm for staff". */
    @Transactional(readOnly = true)
    public String duplicateStepName(Long useRowId) {
        AppConfigObjectEntity use = objectRepo.findById(useRowId).orElse(null);
        if (use == null) return "duplicate a form for #" + useRowId;
        String form = value(use) != null ? value(use) : use.getEnumValue();
        AppConfigObjectEntity place = use.getParentObject();
        return "duplicate " + form + " for " + (place == null ? "?" : place.getCode());
    }
    // ── New wizard from this form (formDesigner.md DS4.22; FD54 A; phase D4a, K6) ──

    /** A step of {@link #newWizardFromForm}: its label (null: from its code) and the pieces it gets. */
    public record StepPlan(String label, List<Long> ids) {}

    /** A part of a form that becomes a step: a Tab, an outermost Group, or the loose pieces (part null). */
    private record WizardPart(AppConfigObjectEntity part, AppConfigObjectEntity content, String label,
                              List<AppConfigObjectEntity> pieces) {}

    /**
     * The proposal of "New wizard from this form" (DS4.22; phase D4a, K6), read
     * only: one step per part (each Tab of an outermost Tabs, each outermost
     * Group; loose pieces before the first part make a first step named by the
     * form's label, loose pieces after a part join the step before them). A
     * Table is never ticked ("left out: a table needs a saved record"), nor is
     * a read-only Input ("set by the server"); a step that keeps nothing is
     * unticked ("only tables"). {@code leftOut}: the reload entries of the
     * ticked pieces naming a piece that is not copied.
     */
    @Transactional(readOnly = true)
    public sciens.cyrodracs.appconfig.WizardProposal proposeWizard(Long formId) {
        AppConfigObjectEntity form = formById(formId);
        List<sciens.cyrodracs.appconfig.WizardProposal.WizardStepProposal> steps = new ArrayList<>();
        Set<String> stepCodes = new HashSet<>();
        List<AppConfigObjectEntity> ticked = new ArrayList<>();
        for (WizardPart part : wizardParts(form)) {
            List<sciens.cyrodracs.appconfig.WizardProposal.WizardPieceProposal> pieces = new ArrayList<>();
            List<AppConfigObjectEntity> mine = new ArrayList<>();
            boolean allTables = !part.pieces().isEmpty();
            for (AppConfigObjectEntity piece : part.pieces()) {
                String why = wizardLeaves(piece);
                if (!"Table".equals(kindOf(piece))) allTables = false;
                pieces.add(new sciens.cyrodracs.appconfig.WizardProposal.WizardPieceProposal(piece.getId(), piece.getCode(),
                        why == null, why));
                if (why == null) mine.add(piece);
            }
            String code = stepCode(part.label(), stepCodes);
            stepCodes.add(code);
            boolean on = !mine.isEmpty();
            if (on) ticked.addAll(mine);
            steps.add(new sciens.cyrodracs.appconfig.WizardProposal.WizardStepProposal(part.label(), code, on,
                    on ? null : allTables ? "only tables" : "nothing to enter", pieces));
        }
        Set<String> copied = new HashSet<>();
        List<AppConfigObjectEntity> rows = new ArrayList<>();
        for (AppConfigObjectEntity piece : ticked) {
            rows.add(piece);
            descendants(piece, rows);
        }
        for (AppConfigObjectEntity r : rows) if (isPiece(r) && r.getCode() != null) copied.add(r.getCode());
        List<sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow> leftOut = new ArrayList<>();
        Set<String> reloadTypes = reloadTypes();
        for (AppConfigObjectEntity r : rows) {
            if (r.getType() == null || !reloadTypes.contains(r.getType().getCode()) || r.getCode() == null) continue;
            if (copied.contains(r.getCode())) continue;
            leftOut.add(new sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow(r.getParentObject().getCode(),
                    "reload on " + r.getCode() + " removed", r.getCode() + " not copied"));
        }
        Set<String> forms = new HashSet<>();
        for (AppConfigObjectEntity f : objectRepo.findByParentObject(form.getParentObject())) {
            if (isFormRow(f)) forms.add(f.getCode());
        }
        String code = form.getCode() + "Wizard";
        if (forms.contains(code)) code = freeCode(code, forms);
        return new sciens.cyrodracs.appconfig.WizardProposal(code, "New " + formLabel(form), steps, leftOut);
    }

    /**
     * Makes a new wizard form from form {@code formId} in one change (DS4.22;
     * FD54 A; phase D4a, K6): a form {@code code} (refused when taken) of the
     * same entity with {@code label}, its content holding a Wizard
     * {@code <code>Steps} whose after Finish is the source form (the summary
     * stays on by default), one Step per plan ({@code priceAndCapacity} from
     * "Price and capacity", page {@code <step>_content}) with copies of its
     * pieces (codes unique in the new form, D2's renaming; reload entries
     * naming a piece not copied removed). When all of a step's pieces come from
     * one Tab or Group, its visibility rule with its reload entries and its
     * content's layout go onto the Step. The source form is unchanged; its
     * title is not copied. A Table, a Tab, a Step or a Wizard among the ids is
     * refused.
     *
     * @return the new form's id
     */
    @Transactional
    public Long newWizardFromForm(Long formId, String code, String label, List<StepPlan> steps) {
        AppConfigObjectEntity source = formById(formId);
        if (code == null || code.isBlank()) throw structureRule("the new wizard form needs a code");
        for (AppConfigObjectEntity f : objectRepo.findByParentObject(source.getParentObject())) {
            if (isFormRow(f) && code.equals(f.getCode())) throw structureRule("the form " + code + " exists already");
        }
        if (steps == null || steps.isEmpty()) throw structureRule("a wizard needs a step");
        // the pieces per step, checked against the rule
        List<List<AppConfigObjectEntity>> piecesPerStep = new ArrayList<>();
        for (StepPlan plan : steps) {
            List<AppConfigObjectEntity> rows = plan.ids() == null || plan.ids().isEmpty() ? List.of()
                    : new ArrayList<>(outermost(plan.ids()));
            for (AppConfigObjectEntity row : rows) {
                AppConfigObjectEntity owner = ownerOf(row);
                if (owner == null || !Objects.equals(owner.getId(), source.getId()) || !isPiece(row)) {
                    throw structureRule("'" + row.getCode() + "' is no piece of " + source.getCode());
                }
                String kind = kindOf(row);
                if (Set.of("Tab", "Tabs", "Step", "Wizard").contains(kind)) {
                    throw structureRule("a " + kindWordOf(kind) + " does not go into a wizard's step as a piece: '"
                            + row.getCode() + "' (its pieces do)");
                }
                List<AppConfigObjectEntity> below = new ArrayList<>();
                below.add(row);
                descendants(row, below);
                for (AppConfigObjectEntity r : below) {
                    if ("Table".equals(kindOf(r))) {
                        throw structureRule("left out: a table needs a saved record ('" + r.getCode() + "')");
                    }
                }
            }
            rows.sort(this::treeOrder);
            piecesPerStep.add(rows);
        }
        AppConfigObjectEntity form = add(new AddNodeRequest(source.getParentObject().getId(), "DataForm", code, null));
        AppConfigObjectEntity entity = singleChild(source, "DataFormEntityType");
        if (entity != null) add(new AddNodeRequest(form.getId(), "DataFormEntityType", entity.getCode(), entity.getEnumValue()));
        if (label != null && !label.isBlank()) {
            add(new AddNodeRequest(form.getId(), propertyType("DataForm", "label"), label, null));
        }
        AppConfigObjectEntity content = contentSlotFor(form);
        Set<String> taken = new HashSet<>();
        String wizardCode = code + "Steps";
        Long wizardId = insertOne(content.getId(), null, "Wizard", wizardCode, null, null);
        taken.add(wizardCode);
        AppConfigObjectEntity wizard = objectRepo.findById(wizardId).orElseThrow();
        add(new AddNodeRequest(wizard.getId(), propertyType("Wizard", "afterFinish"), source.getCode(), null));
        for (List<AppConfigObjectEntity> rows : piecesPerStep) {
            for (AppConfigObjectEntity r : rows) {
                List<AppConfigObjectEntity> all = new ArrayList<>();
                all.add(r);
                descendants(r, all);
                for (AppConfigObjectEntity a : all) if (isPiece(a) && a.getCode() != null) taken.add(a.getCode());
            }
        }
        Map<String, String> renamed = new java.util.HashMap<>();
        List<AppConfigObjectEntity> inside = new ArrayList<>();
        Set<String> used = new HashSet<>(List.of(wizardCode)); // the codes of the new form so far
        Set<String> stepCodes = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            StepPlan plan = steps.get(i);
            String stepLabel = plan.label() == null || plan.label().isBlank() ? null : plan.label().strip();
            String stepCode = stepCode(stepLabel != null ? stepLabel : "step " + (i + 1), stepCodes);
            if (taken.contains(stepCode)) stepCode = freeCode(stepCode, taken);
            stepCodes.add(stepCode);
            taken.add(stepCode);
            used.add(stepCode);
            Long stepId = insertOne(wizard.getId(), null, "Step", stepCode, null, stepLabel == null ? null
                    : List.of(new ChildValue(propertyType("Step", "label"), stepLabel, null)));
            AppConfigObjectEntity step = objectRepo.findById(stepId).orElseThrow();
            AppConfigObjectEntity page = slotRow(step, "content");
            List<AppConfigObjectEntity> rows = piecesPerStep.get(i);
            WizardPart from = commonPart(source, rows);
            if (from != null && from.part() != null) carryPart(from, step, page);
            List<AppConfigObjectEntity> copies = new ArrayList<>();
            for (AppConfigObjectEntity row : rows) {
                String pieceCode = used.contains(row.getCode()) ? freeCode(row.getCode(), used) : row.getCode();
                AppConfigObjectEntity copy = copyInto(row, page, pieceCode, used, renamed, inside);
                inside.add(copy);
                copies.add(copy);
            }
            renumber(copies);
        }
        followRenamed(inside, renamed);
        Set<String> copiedCodes = new HashSet<>();
        for (AppConfigObjectEntity r : inside) if (isPiece(r) && r.getCode() != null) copiedCodes.add(r.getCode());
        Set<String> reloadTypes = reloadTypes();
        for (AppConfigObjectEntity r : inside) {
            if (r.getType() == null || !reloadTypes.contains(r.getType().getCode()) || r.getCode() == null) continue;
            if (!copiedCodes.contains(r.getCode())) objectRepo.delete(r);
        }
        return form.getId();
    }

    private AppConfigObjectEntity formById(Long formId) {
        AppConfigObjectEntity form = objectRepo.findById(formId)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + formId));
        if (!isFormRow(form)) throw new IllegalArgumentException("Row " + formId + " is no form");
        return form;
    }

    private String formLabel(AppConfigObjectEntity form) {
        AppConfigObjectEntity label = singleChild(form, propertyType("DataForm", "label"));
        return label != null && value(label) != null ? value(label) : form.getCode();
    }

    /** Why a piece is not proposed for a wizard's step, or null. */
    private String wizardLeaves(AppConfigObjectEntity piece) {
        String kind = kindOf(piece);
        if ("Table".equals(kind)) return "left out: a table needs a saved record";
        if ("DataFormElement".equals(kind)) {
            AppConfigObjectEntity editable = singleChild(piece, "Editable");
            if (editable != null && "false".equals(editable.getCode())) return "set by the server";
        }
        return null;
    }

    /** The parts of a form that become steps, in page order. */
    private List<WizardPart> wizardParts(AppConfigObjectEntity form) {
        List<WizardPart> parts = new ArrayList<>();
        AppConfigObjectEntity content = singleChild(form, "FormContent");
        if (content == null) return parts;
        WizardPart current = null;
        for (AppConfigObjectEntity piece : pieceSiblings(content, null)) {
            String kind = kindOf(piece);
            if ("Tabs".equals(kind)) {
                for (AppConfigObjectEntity tab : pieceSiblings(piece, null)) {
                    AppConfigObjectEntity page = singleChild(tab, "TabContent");
                    AppConfigObjectEntity label = singleChild(tab, propertyType("Tab", "label"));
                    current = new WizardPart(tab, page, label != null && value(label) != null ? value(label)
                            : FieldLabels.fromFieldName(tab.getCode()),
                            page == null ? new ArrayList<>() : pieceSiblings(page, null));
                    parts.add(current);
                }
            } else if ("Group".equals(kind)) {
                AppConfigObjectEntity page = singleChild(piece, "GroupContent");
                String title = groupTitle(piece);
                current = new WizardPart(piece, page, title != null ? title : FieldLabels.fromFieldName(piece.getCode()),
                        page == null ? new ArrayList<>() : pieceSiblings(page, null));
                parts.add(current);
            } else {
                if (current == null) {
                    current = new WizardPart(null, content, formLabel(form), new ArrayList<>());
                    parts.add(current);
                }
                current.pieces().add(piece);
            }
        }
        return parts;
    }

    /** A Group's title: the value of the Literal in its title slot, or null. */
    private String groupTitle(AppConfigObjectEntity group) {
        var relation = metamodel.kind("Group").flatMap(k -> k.relation("title")).orElse(null);
        if (relation == null || relation.allowedKinds().isEmpty()) return null;
        AppConfigObjectEntity slot = singleChild(group, relation.allowedKinds().get(0));
        if (slot == null) return null;
        for (AppConfigObjectEntity c : pieceSiblings(slot, null)) {
            if ("Literal".equals(kindOf(c))) {
                AppConfigObjectEntity v = singleChild(c, propertyType("Literal", "value"));
                if (v != null && value(v) != null) return value(v);
            }
        }
        return null;
    }

    /** The part all {@code rows} stand in directly, or null. */
    private WizardPart commonPart(AppConfigObjectEntity form, List<AppConfigObjectEntity> rows) {
        if (rows.isEmpty()) return null;
        for (WizardPart part : wizardParts(form)) {
            Set<Long> ids = new HashSet<>();
            for (AppConfigObjectEntity p : part.pieces()) ids.add(p.getId());
            boolean all = true;
            for (AppConfigObjectEntity r : rows) all &= ids.contains(r.getId());
            if (all) return part;
        }
        return null;
    }

    /** A Tab's or Group's visibility rule (with its reload entries) and its content's layout onto the Step and its page. */
    private void carryPart(WizardPart from, AppConfigObjectEntity step, AppConfigObjectEntity page) {
        RuleRows.RuleKey rule = RuleRows.of(objectRepo, from.part());
        if (rule != null && metamodel.allowsChild("Step", RuleRows.RULE)) {
            RuleRows.write(objectRepo, typeRepo, step, rule);
            String reloadType = ConfigReferenceIndex.reloadTypeOf(metamodel, "Step");
            if (reloadType != null) {
                for (AppConfigObjectEntity entry : reloadRows(from.part())) {
                    if (entry.getCode() != null) add(new AddNodeRequest(step.getId(), reloadType, entry.getCode(), null));
                }
            }
        }
        if (from.content() == null) return;
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(from.content())) {
            if (isPiece(c) || !isKindRow(c) || !metamodel.allowsChild(kindOf(page), kindOf(c))) continue;
            String c0 = c.getCode();
            String code = c0 != null && c0.startsWith(from.content().getCode())
                    ? page.getCode() + c0.substring(from.content().getCode().length()) : c0;
            copyRecursive(c, page, code, null);
        }
    }

    /** A step's code from its label: "Price and capacity" → priceAndCapacity; the smallest free number when taken. */
    static String stepCode(String label, Set<String> taken) {
        StringBuilder b = new StringBuilder();
        for (String word : (label == null ? "step" : label).split("[^\\p{Alnum}]+")) {
            if (word.isEmpty()) continue;
            String w = word.toLowerCase(java.util.Locale.ROOT);
            b.append(b.length() == 0 ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        }
        String code = b.length() == 0 ? "step" : b.toString();
        if (Character.isDigit(code.charAt(0))) code = "step" + code;
        return taken.contains(code) ? freeCode(code, taken) : code;
    }
}

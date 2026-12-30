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
        if (holds == Holds.TABS && !"Tab".equals(typeCode)) {
            throw structureRule("The Tabs '" + parent.getCode() + "' holds only Tabs, not "
                    + ("DataFormElement".equals(typeCode) ? "an Input" : "a " + typeCode) + " '" + code
                    + "': put it into a Tab's content");
        }
        if (holds == Holds.STEPS && !"Step".equals(typeCode)) {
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
     * {@code addresses_footer}), at {@code position} among the pieces there
     * (null: the end), keeping their order: the first at {@code position},
     * the next at {@code position + 1} … (formDesigner.md DS4.2; phase D2a,
     * item a3; D2 sends one id, D3's selection several). One change: one
     * step of the undo log. Without a slot, a Group or Alert as the new
     * parent means its content slot ({@link #moveNode}).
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
        Integer at = position;
        for (Long id : ids) {
            moveOne(id, parentId, at);
            if (at != null) at = at + 1;
        }
    }

    private void moveOne(Long id, Long newParentId, Integer position) {
        AppConfigObjectEntity row = objectRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Node not found: " + id));
        requireType(row);
        if (!isPiece(row) && row.getParentObject() != null && row.getType().isCollection()
                && Objects.equals(row.getParentObject().getId(), newParentId)) {
            // a row of a legacy list (a Table's column) moves inside its own
            // list (formDesigner.md DS4.16; phase D1b): its rows of that type
            // renumbered, one change
            List<AppConfigObjectEntity> list = objectRepo.findByParentObject(row.getParentObject()).stream()
                    .filter(c -> !Objects.equals(c.getId(), row.getId())
                            && Objects.equals(c.getType().getId(), row.getType().getId()))
                    .sorted(AppConfigObjectEntity.SIBLING_ORDER)
                    .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
            int at = position == null || position > list.size() ? list.size() : Math.max(0, position);
            list.add(at, row);
            renumber(list);
            return;
        }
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
        AppConfigObjectEntity oldParent = row.getParentObject();
        row.setParentObject(target);
        objectRepo.save(row);
        if (!Objects.equals(oldParent.getId(), target.getId())) renumber(pieceSiblings(oldParent, row));
        placeAt(row, position);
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
        List<AppConfigObjectEntity> all = new java.util.ArrayList<>();
        if (owner != null) descendants(owner, all);
        Set<String> ownerCodes = new HashSet<>();
        for (AppConfigObjectEntity r : all) if (isPiece(r) && r.getCode() != null) ownerCodes.add(r.getCode());
        String code = newCode != null ? newCode : freeCode(source.getCode(), ownerCodes);
        requireUniqueCode(owner, code, null);
        int index = pieceSiblings(source.getParentObject(), null).indexOf(source);
        AppConfigObjectEntity copy = copyRecursive(source, source.getParentObject(), code, null);
        List<AppConfigObjectEntity> inside = new java.util.ArrayList<>();
        descendants(copy, inside);
        Set<String> taken = new HashSet<>(ownerCodes);
        taken.add(code);
        String old = source.getCode();
        Map<String, String> renamed = new java.util.HashMap<>();
        renamed.put(old, code);
        for (AppConfigObjectEntity r : inside) {
            if (!isKindRow(r) || r.getCode() == null) continue;
            String c = r.getCode();
            if (c.startsWith(old + "_")) {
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
        // reload entries inside the copy naming a renamed piece follow it
        Set<String> reloadTypes = reloadTypes();
        for (AppConfigObjectEntity r : inside) {
            if (r.getType() != null && reloadTypes.contains(r.getType().getCode()) && renamed.containsKey(r.getCode())) {
                r.setCode(renamed.get(r.getCode()));
                objectRepo.save(r);
            }
        }
        placeAt(copy, index < 0 ? null : index + 1);
        return copy.getId();
    }
}

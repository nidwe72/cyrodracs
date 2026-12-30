package sciens.cyrodracs.form;

import sciens.cyrodracs.appconfig.DataForm;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The form's actions slot as the framework fills it (renderables.md RN10,
 * RN15.2, RN15.16 "3-7 built"; parley P97 A, P141 A; phase 3-7): from the
 * form's flags, nothing stored. Save (flag {@code save}, on by default)
 * gives the Action {@code <form>_save}, Delete (flag {@code delete}, off by
 * default) the Action {@code <form>_delete}; in this order (the slot's
 * default layout, an HBoxLayout aligned right, RN2.8). Today's forms store
 * no flag, so every form keeps its Save and has no Delete, as before.
 *
 * <p><b>A Table's actions</b> (phase 3-8, RN15.16 "3-8 built"; P32 A):
 * {@link #ofTable} fills the Table's slots {@code actions} (Add,
 * {@code <table>_add}) and {@code rowActions} (Edit {@code <table>_edit},
 * Delete {@code <table>_delete}) from its flags, in the same way; the stored
 * Actions of those slots follow as extras ({@link #tableSlotJson}).
 */
public final class FrameworkActions {

    private FrameworkActions() {}

    /** The code of the actions slot: {@code <form>_actions}. */
    public static String slotCode(DataForm form) {
        return form.getCode() + "_actions";
    }

    /** The code of the framework action {@code type} in {@code form}: {@code <form>_save}, {@code <form>_delete}. */
    public static String code(DataForm form, ActionType type) {
        return form.getCode() + "_" + type.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The framework's actions of {@code form}, from its flags, in drawing order. */
    public static List<Action> of(DataForm form) {
        List<Action> out = new ArrayList<>();
        if (!Boolean.FALSE.equals(form.getSave())) {
            out.add(new Action(code(form, ActionType.SAVE), ActionType.SAVE, ActionStyle.PRIMARY));
        }
        if (Boolean.TRUE.equals(form.getDelete())) {
            out.add(new Action(code(form, ActionType.DELETE), ActionType.DELETE, ActionStyle.DESTRUCTIVE));
        }
        return out;
    }

    /**
     * The actions slot as a node of the form's JSON tree ({@code dataForms.tree}):
     * kind {@code FormActions}, its code and the framework's Actions as
     * {@code children} (kind, code, type, style; no {@code id}: not stored).
     */
    public static Map<String, Object> slotJson(DataForm form) {
        Map<String, Object> slot = new LinkedHashMap<>();
        slot.put("kind", "FormActions");
        slot.put("code", slotCode(form));
        List<Object> children = new ArrayList<>();
        for (Action a : of(form)) children.add(json(a));
        slot.put("children", children);
        return slot;
    }

    /** One Action as a tree node. */
    static Map<String, Object> json(Action a) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("kind", "Action");
        node.put("code", a.getCode());
        node.put("type", a.getType().name());
        if (a.getLabel() != null) node.put("label", a.getLabel());
        node.put("style", a.styleOrDefault().name());
        return node;
    }

    /** The framework's actions of a Table's slot {@code actions} (true) or {@code rowActions} (false), from its flags. */
    public static List<Action> ofTable(Table table, boolean header) {
        List<Action> out = new ArrayList<>();
        boolean editable = Boolean.TRUE.equals(table.getEditable());
        if (!editable) return out; // a read-only table shows its rows only (G9.8.4)
        boolean rowForm = table.getDataFormRef() != null && !table.getDataFormRef().isBlank();
        if (header) {
            if (rowForm && !Boolean.FALSE.equals(table.getAllowAdd())) {
                out.add(new Action(tableCode(table, ActionType.ADD), ActionType.ADD, ActionStyle.NORMAL));
            }
        } else {
            if (rowForm && !Boolean.FALSE.equals(table.getAllowEdit())) {
                out.add(new Action(tableCode(table, ActionType.EDIT), ActionType.EDIT, ActionStyle.NORMAL));
            }
            if (!Boolean.FALSE.equals(table.getAllowDelete())) {
                out.add(new Action(tableCode(table, ActionType.DELETE), ActionType.DELETE, ActionStyle.DESTRUCTIVE));
            }
        }
        return out;
    }

    /** The code of the table's framework action {@code type}: {@code <table>_add}, {@code <table>_edit}, {@code <table>_delete}. */
    public static String tableCode(Table table, ActionType type) {
        return table.getCode() + "_" + type.name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * A Table's slot {@code actions} (true) or {@code rowActions} (false) as a
     * node of the form's JSON tree: kind {@code TableActions} /
     * {@code TableRowActions}, its code (and id when stored), the framework's
     * Actions from the flags (no id) and then the stored children as
     * {@code stored} gives them (already in the tree's shape).
     */
    public static Map<String, Object> tableSlotJson(Table table, boolean header, Object stored) {
        Map<String, Object> slot = new LinkedHashMap<>();
        String suffix = header ? "actions" : "rowActions";
        slot.put("kind", header ? "TableActions" : "TableRowActions");
        if (stored instanceof Map<?, ?> m && m.get("id") != null) slot.put("id", m.get("id"));
        slot.put("code", stored instanceof Map<?, ?> m && m.get("code") != null ? m.get("code")
                : table.getCode() + "_" + suffix);
        if (stored instanceof Map<?, ?> m && m.get("layout") != null) slot.put("layout", m.get("layout"));
        List<Object> children = new ArrayList<>();
        for (Action a : ofTable(table, header)) children.add(json(a));
        if (stored instanceof Map<?, ?> m && m.get("children") instanceof List<?> l) children.addAll(l);
        slot.put("children", children);
        return slot;
    }
}

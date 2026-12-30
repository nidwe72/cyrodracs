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
}

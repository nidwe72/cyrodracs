package sciens.cyrodracs.form;

import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.RendererChecks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The checker's rules for form trees (renderables.md RN15.3, RN15.4, RN15.7;
 * phase 3-1), called by {@code ConfigIntegrityChecker} for every form. Every
 * issue is a warning (the issue list has no errors) and names the form.
 *
 * <ul>
 *   <li>{@code DUPLICATE_CODE} (P92 A): unique in the whole form are Inputs,
 *       Tables, pieces with a rule and (phase 3-6, RN15.4) the pieces the
 *       evaluation answers for by their code: every piece the form view draws
 *       one by one, and (phase 3-7) the stored Actions (FormRefs come later); two
 *       Inputs or Tables with one code are already the build's
 *       {@code DUPLICATE_CODE} (as before 3-1), so this rule names a pair only
 *       when a piece with a rule is one of them. Columns are unique in their
 *       Table (the same code in two Tables is fine), slot nodes in their
 *       form.</li>
 *   <li>{@code NOT_DRAWN_YET} (P109 A): a stored node in the content slot of a
 *       kind a form does not draw yet
 *       ({@link MetamodelConfiguration#NOT_DRAWN_IN_FORM}); Input, Table and
 *       the FormLayout are drawn. A flat form has none.</li>
 *   <li>{@code FIELD_OUTSIDE_CONTENT} (RN15.7, P106 A), on the rows
 *       ({@link #fieldsOutsideContent}): an Input or Table stored directly
 *       under a form that has a content slot (an A script or the importer
 *       wrote it there after V0073); the form loader leaves it out, so it is
 *       never drawn. A form without a content slot is a flat form: its
 *       elements are read as its content until every database is converted.</li>
 *   <li>{@code FIELD_OUTSIDE_CONTENT} in the tree (phase 3-6): an Input or a
 *       Table where the form view does not draw fields (the title slot, an
 *       Alert, a Group's title, an Each); the form view draws fields in the
 *       content slot and in the Groups and Boxes there.</li>
 *   <li>{@code DUPLICATE_CODE} for the framework's actions (phase 3-7): a
 *       drawn node coded {@code <form>_save} or {@code <form>_delete} while
 *       that flag is on ({@link FrameworkActions}).</li>
 *   <li>A Table's slots (phase 3-8, RN15.16 "3-8 built"): an Action in its
 *       {@code actions} or {@code rowActions} slot is drawn (no
 *       {@code FIELD_OUTSIDE_CONTENT}); an Input or Table in any of its slots
 *       is not ({@code FIELD_OUTSIDE_CONTENT}); another piece in
 *       {@code actions} or {@code rowActions} is {@code NOT_DRAWN_YET} (those
 *       slots draw Actions only); {@code ACTION_NOT_HERE} for an Action whose
 *       type the place does not run (the actions slot runs {@code ADD}, the
 *       row actions {@code EDIT} and {@code DELETE}, the form's content
 *       {@code SAVE} and {@code DELETE}); the stored Actions of the slots and
 *       the codes of the stored slots {@code title}, {@code empty} and
 *       {@code footer} (answered by the evaluation) are unique in the form
 *       ({@code DUPLICATE_CODE}), and so are the framework's table action
 *       codes ({@code <table>_add}, {@code _edit}, {@code _delete}) while
 *       their flags give them.</li>
 *   <li>Tabs (phase 3-9, RN15.16 "3-9 built"): a Tabs and a Tab are form
 *       pieces, drawn where fields are drawn; a Tab's content is such a place.
 *       A Tab that does not stand directly in a Tabs is
 *       {@code TAB_OUTSIDE_TABS} (neither it nor what it holds is drawn); the
 *       codes of Tabs and Tab are unique in the form ({@code DUPLICATE_CODE}).</li>
 *   <li>{@code GRID_ON_INPUT} (RN15.2, phase 3-2): an Input whose editor is
 *       {@code GRID} in a tree form; a table is a {@link Table} since V0073,
 *       so such an Input would be drawn as a table without the Table's
 *       properties (a script or an editor change wrote it). A flat form reads
 *       a GRID element as a Table, so it has none.</li>
 * </ul>
 */
public final class FormChecks {

    private FormChecks() {}

    /** The tree rules of one form (codes and kinds not drawn). */
    public static List<ConfigIssue> check(DataForm form) {
        List<ConfigIssue> issues = new ArrayList<>();
        uniqueCodes(form, issues);
        notDrawnYet(form, issues);
        gridOnInput(form, issues);
        fieldsNotDrawn(form, issues);
        frameworkActionCodes(form, issues);
        tableSlots(form, issues);
        return issues;
    }

    /**
     * The nodes the form view draws one by one (phase 3-6), in tree order: the
     * children of the content slot and, inside a Group or Box that holds
     * fields, that container's children (the walk of {@link FormLoader}).
     */
    static List<Object> drawnNodes(DataForm form) {
        List<Object> out = new ArrayList<>();
        if (form.getContent() != null) drawn(form.getContent().getChildren(), out);
        return out;
    }

    private static void drawn(List<?> children, List<Object> out) {
        drawn(children, false, out);
    }

    /** {@code inTabs}: the children of a Tabs, the only place a Tab is drawn (phase 3-9). */
    private static void drawn(List<?> children, boolean inTabs, List<Object> out) {
        for (Object child : children) {
            if (child instanceof Tab && !inTabs) continue;
            out.add(child);
            List<?> inner = FormLoader.containerChildren(child);
            if (inner != null && FormLoader.drawnByForm(child)) drawn(inner, child instanceof Tabs, out);
        }
    }

    /**
     * {@code FIELD_OUTSIDE_CONTENT} inside a form tree (phase 3-6): an Input or
     * a Table that stands where the form view does not draw fields (in the
     * title slot, an Alert, a Group's title, an Each …); it is never shown.
     */
    private static void fieldsNotDrawn(DataForm form, List<ConfigIssue> issues) {
        Set<Object> drawn = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        drawn.addAll(drawnNodes(form));
        for (Table table : tables(form)) drawn.addAll(slotActions(table));
        List<Object> all = new ArrayList<>();
        if (form.getContent() != null) all.addAll(RendererChecks.nodesBelow(form.getContent()));
        if (form.getTitle() != null) all.addAll(RendererChecks.nodesBelow(form.getTitle()));
        for (Object node : all) {
            if (!(node instanceof IFormPiece field) || drawn.contains(node)) continue;
            if (node instanceof Tab) {
                issues.add(ConfigIssue.warning("TAB_OUTSIDE_TABS", RendererChecks.idOfNode(node), "Form '"
                        + form.getCode() + "', Tab '" + field.getCode() + "': a Tab stands only directly in a Tabs;"
                        + " this one and what it holds are never shown"));
                continue;
            }
            issues.add(ConfigIssue.warning("FIELD_OUTSIDE_CONTENT", RendererChecks.idOfNode(node), "Form '"
                    + form.getCode() + "', " + kindOf(node) + " '" + field.getCode() + "': a form draws input"
                    + " fields, tables, actions and tabs only in its content slot, in a Group's content, in a Box"
                    + " and in a Tab's content there (and actions in a table's actions and rowActions); this one"
                    + " is never shown"));
        }
    }

    private static void gridOnInput(DataForm form, List<ConfigIssue> issues) {
        FormContent content = form.getContent();
        if (content == null) return;
        for (Object child : drawnNodes(form)) {
            if (child instanceof Input input && input.getEditor() == DataFormElementType.GRID) {
                issues.add(ConfigIssue.warning("GRID_ON_INPUT", input.getEditorNodeId() != null
                        ? input.getEditorNodeId() : input.getId(), "Form '" + form.getCode() + "', Input '"
                        + input.getCode() + "': the editor GRID belongs to a Table, not to an Input"
                        + " (renderables.md RN15.2); store the table as a Table"));
            }
        }
    }

    private static void uniqueCodes(DataForm form, List<ConfigIssue> issues) {
        String where = "Form '" + form.getCode() + "'";
        // slot nodes: unique in their form
        Map<String, String> slots = new HashMap<>();
        slot(where, "title", form.getTitle() == null ? null : form.getTitle().getId(),
                form.getTitle() == null ? null : form.getTitle().getCode(), slots, issues);
        slot(where, "content", form.getContent() == null ? null : form.getContent().getId(),
                form.getContent() == null ? null : form.getContent().getCode(), slots, issues);
        slot(where, "message", form.getMessage() == null ? null : form.getMessage().getId(),
                form.getMessage() == null ? null : form.getMessage().getCode(), slots, issues);
        slot(where, "actions", form.getActions() == null ? null : form.getActions().getId(),
                form.getActions() == null ? null : form.getActions().getCode(), slots, issues);
        FormContent content = form.getContent();
        if (content == null) return;
        // form-wide: Inputs, Tables, the pieces the evaluation answers for (keyed
        // by their code, RN15.4, phase 3-6) and pieces with a rule
        Map<String, Object> formWide = new LinkedHashMap<>();
        Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Object child : drawnNodes(form)) {
            if (child instanceof IFormPiece piece) {
                formWide(where, piece, piece.getCode(), formWide, issues);
            } else if (child instanceof AbstractPiece p) {
                formWide(where, p, p.getCode(), formWide, issues);
                seen.add(p);
            }
            if (child instanceof Table table) {
                columns(where, table, issues);
                for (sciens.cyrodracs.renderer.Slot slot : table.renderedSlots()) {
                    formWide(where, slot, table.slotCode(slot, slot.suffix()), formWide, issues);
                }
                for (Action a : slotActions(table)) formWide(where, a, a.getCode(), formWide, issues);
            }
        }
        for (Object child : drawnNodes(form)) {
            if (child instanceof IFormPiece) continue;
            List<Object> nodes = new ArrayList<>(RendererChecks.nodesBelow(child));
            for (Object n : nodes) {
                if (seen.contains(n) || n instanceof IFormPiece) continue;
                seen.add(n);
                if (n instanceof AbstractPiece p && p.getVisibilityRule() != null) formWide(where, p, p.getCode(), formWide, issues);
            }
        }
    }

    private static void formWide(String where, Object node, String code, Map<String, Object> formWide,
                                 List<ConfigIssue> issues) {
        if (code == null) return;
        Object other = formWide.putIfAbsent(code, node);
        if (other == null) return;
        // two Inputs or Tables: the build's DUPLICATE_CODE already (FormLoader.derive)
        if (isField(other) && isField(node)) return;
        if (other == node) return;
        issues.add(ConfigIssue.warning("DUPLICATE_CODE", RendererChecks.idOfNode(node), where + ", "
                + kindOf(node) + " '" + code + "': the code is taken in the form (" + kindOf(other)
                + "); Inputs, Tables and pieces with a rule need a code unique in the whole form (P92)"));
    }

    private static boolean isField(Object node) {
        return node instanceof Input || node instanceof Table;
    }

    /**
     * The framework's actions (phase 3-7) keep their codes {@code <form>_save}
     * and {@code <form>_delete}: a drawn node with such a code while the flag
     * is on is a {@code DUPLICATE_CODE} (the form view keys buttons by code).
     */
    private static void frameworkActionCodes(DataForm form, List<ConfigIssue> issues) {
        Set<String> reserved = new HashSet<>();
        for (Action a : FrameworkActions.of(form)) reserved.add(a.getCode());
        List<Object> nodes = new ArrayList<>(drawnNodes(form));
        for (Table table : tables(form)) {
            for (Action a : FrameworkActions.ofTable(table, true)) reserved.add(a.getCode());
            for (Action a : FrameworkActions.ofTable(table, false)) reserved.add(a.getCode());
            nodes.addAll(slotActions(table));
        }
        for (Object node : nodes) {
            String code = codeOf(node);
            if (!reserved.contains(code)) continue;
            issues.add(ConfigIssue.warning("DUPLICATE_CODE", RendererChecks.idOfNode(node), "Form '" + form.getCode()
                    + "', " + kindOf(node) + " '" + code + "': the code belongs to the form's own "
                    + code.substring(code.lastIndexOf('_') + 1) + " action of the form or a table (its flag is on);"
                    + " choose another code"));
        }
    }

    /** The Tables the form view draws (content slot, Groups and Boxes there), in tree order. */
    static List<Table> tables(DataForm form) {
        List<Table> out = new ArrayList<>();
        for (Object node : drawnNodes(form)) if (node instanceof Table t) out.add(t);
        return out;
    }

    /** The stored Actions of a Table's slots {@code actions} and {@code rowActions} (phase 3-8). */
    static List<Action> slotActions(Table table) {
        List<Action> out = new ArrayList<>();
        for (sciens.cyrodracs.renderer.Slot slot : java.util.Arrays.asList(table.getActions(), table.getRowActions())) {
            if (slot == null) continue;
            for (Object child : slot.getChildren()) if (child instanceof Action a) out.add(a);
        }
        return out;
    }

    /**
     * A Table's slots (phase 3-8): what its {@code actions} and
     * {@code rowActions} slots hold (Actions only, of the types the place
     * runs) and the Actions of the content (Save and Delete).
     */
    private static void tableSlots(DataForm form, List<ConfigIssue> issues) {
        String where = "Form '" + form.getCode() + "'";
        for (Table table : tables(form)) {
            actionSlot(where, table, table.getActions(), "actions", java.util.EnumSet.of(ActionType.ADD), issues);
            actionSlot(where, table, table.getRowActions(), "rowActions",
                    java.util.EnumSet.of(ActionType.EDIT, ActionType.DELETE), issues);
        }
        for (Object node : drawnNodes(form)) {
            if (node instanceof Action a && a.getType() != null
                    && a.getType() != ActionType.SAVE && a.getType() != ActionType.DELETE) {
                issues.add(actionNotHere(where, a, "the form's content runs SAVE and DELETE"));
            }
        }
    }

    private static void actionSlot(String where, Table table, sciens.cyrodracs.renderer.Slot slot, String name,
                                   Set<ActionType> runs, List<ConfigIssue> issues) {
        if (slot == null) return;
        for (Object child : slot.getChildren()) {
            if (child instanceof Action a) {
                if (a.getType() != null && !runs.contains(a.getType())) {
                    issues.add(actionNotHere(where, a, "the " + name + " of table '" + table.getCode() + "' run "
                            + String.join(" and ", runs.stream().map(Enum::name).toList())));
                }
            } else if (!(child instanceof IFormPiece)) {
                String kind = kindOf(child);
                issues.add(ConfigIssue.warning("NOT_DRAWN_YET", RendererChecks.idOfNode(child), where + ", table '"
                        + table.getCode() + "', " + kind + " '" + codeOf(child) + "': the slot " + name
                        + " draws Actions only; the " + kind + " is stored and checked, but left out"));
            }
        }
    }

    private static ConfigIssue actionNotHere(String where, Action a, String reason) {
        return ConfigIssue.warning("ACTION_NOT_HERE", a.getTypeNodeId() != null ? a.getTypeNodeId() : a.getId(),
                where + ", Action '" + a.getCode() + "' of type " + a.getType() + ": " + reason
                + "; it is not drawn here");
    }

    private static void columns(String where, Table table, List<ConfigIssue> issues) {
        Set<String> seen = new HashSet<>();
        for (TableColumn col : table.getTableColumns()) {
            if (col.getCode() != null && !seen.add(col.getCode())) {
                issues.add(ConfigIssue.warning("DUPLICATE_CODE", col.getId(), where + ", table '" + table.getCode()
                        + "', column '" + col.getCode() + "': the code is taken by another column of this table"));
            }
        }
    }

    private static void slot(String where, String name, Long id, String code, Map<String, String> slots,
                             List<ConfigIssue> issues) {
        if (code == null) return;
        String other = slots.putIfAbsent(code, name);
        if (other != null) {
            issues.add(ConfigIssue.warning("DUPLICATE_CODE", id, where + ": its slot " + name + " has the code '"
                    + code + "' of its slot " + other));
        }
    }

    private static void notDrawnYet(DataForm form, List<ConfigIssue> issues) {
        FormContent content = form.getContent();
        if (content == null) return;
        for (Object node : RendererChecks.nodesBelow(content)) {
            if (!MetamodelConfiguration.NOT_DRAWN_IN_FORM.contains(node.getClass())) continue;
            String kind = kindOf(node);
            issues.add(ConfigIssue.warning("NOT_DRAWN_YET", RendererChecks.idOfNode(node), "Form '" + form.getCode()
                    + "', " + kind + " '" + codeOf(node) + "': a form does not draw the kind " + kind
                    + " yet; it is stored and checked, but left out of the form"));
        }
    }

    /**
     * {@code FIELD_OUTSIDE_CONTENT}: rows of an Input ({@code DataFormElement})
     * or a Table directly under a form row that has a content slot
     * ({@code FormContent}). {@code typeOf} gives a row's type code.
     */
    public static List<ConfigIssue> fieldsOutsideContent(Collection<AppConfigObjectEntity> rows,
                                                         Function<AppConfigObjectEntity, String> typeOf) {
        Map<Long, AppConfigObjectEntity> forms = new HashMap<>();
        Set<Long> withContent = new HashSet<>();
        for (AppConfigObjectEntity row : rows) {
            if ("DataForm".equals(typeOf.apply(row))) forms.put(row.getId(), row);
        }
        for (AppConfigObjectEntity row : rows) {
            if (FormLoader.CONTENT.equals(typeOf.apply(row)) && forms.containsKey(row.getParentObjectId())) {
                withContent.add(row.getParentObjectId());
            }
        }
        List<ConfigIssue> issues = new ArrayList<>();
        for (AppConfigObjectEntity row : rows) {
            String type = typeOf.apply(row);
            if (!FormLoader.isField(type) || !withContent.contains(row.getParentObjectId())) continue;
            AppConfigObjectEntity form = forms.get(row.getParentObjectId());
            issues.add(ConfigIssue.warning("FIELD_OUTSIDE_CONTENT", row.getId(), "Form '" + form.getCode() + "', "
                    + (FormLoader.TABLE.equals(type) ? "Table" : "Input") + " '" + row.getCode()
                    + "' (row " + row.getId() + ") is stored directly under the form, outside its content slot '"
                    + form.getCode() + "_content'; it is not loaded and never drawn: move it into the content slot"));
        }
        return issues;
    }

    private static String kindOf(Object node) {
        if (node instanceof Input) return "Input";
        ConfigKind kind = node.getClass().getAnnotation(ConfigKind.class);
        return kind != null ? kind.value() : node.getClass().getSimpleName();
    }

    private static String codeOf(Object node) {
        if (node instanceof AbstractPiece p) return p.getCode();
        if (node instanceof IFormPiece p) return p.getCode();
        try {
            return String.valueOf(node.getClass().getMethod("getCode").invoke(node));
        } catch (ReflectiveOperationException e) {
            return "?";
        }
    }
}

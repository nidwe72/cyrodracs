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
 *   <li>{@code TAB_WITHOUT_LABEL} and {@code STEP_WITHOUT_LABEL} (FD50 D,
 *       phase D2a): a Tab or Step without a label shows its code; a warning,
 *       never blocking.</li>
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
        labels(form, issues);
        stepOrder(form, issues);
        return issues;
    }

    /**
     * {@code STEP_ORDER} (formDesigner.md DS4.10, G13; phase D4a, K7): a piece
     * inside a Step whose reload entry names a piece of a <b>later</b> Step of
     * the same Wizard: picking that value later empties what was entered
     * before. A checker warning, never blocking (not a build issue).
     */
    private static void stepOrder(DataForm form, List<ConfigIssue> issues) {
        for (Object node : drawnNodes(form)) {
            if (!(node instanceof Wizard wizard)) continue;
            Map<String, Integer> stepOf = new HashMap<>();
            List<Step> steps = wizard.getChildren();
            for (int i = 0; i < steps.size(); i++) {
                if (steps.get(i).getContent() == null) continue;
                for (Object n : RendererChecks.nodesBelow(steps.get(i).getContent())) {
                    String code = codeOf(n);
                    if (code != null) stepOf.putIfAbsent(code, i);
                }
            }
            for (int i = 0; i < steps.size(); i++) {
                if (steps.get(i).getContent() == null) continue;
                for (Object n : RendererChecks.nodesBelow(steps.get(i).getContent())) {
                    for (String trigger : reloadsOf(n)) {
                        Integer later = stepOf.get(trigger);
                        if (later == null || later <= i) continue;
                        issues.add(ConfigIssue.warning("STEP_ORDER", RendererChecks.idOfNode(n), "Form '" + form.getCode()
                                + "', '" + codeOf(n) + "' (step " + (i + 1) + ") reloads on '" + trigger + "' (step "
                                + (later + 1) + "): picking the " + trigger + " empties it"));
                    }
                }
            }
        }
    }

    /** The reload entries of a piece (its {@code reloadOnChangeOf}), empty when it has none. */
    @SuppressWarnings("unchecked")
    private static List<String> reloadsOf(Object node) {
        try {
            Object v = node.getClass().getMethod("getReloadOnChangeOf").invoke(node);
            return v instanceof List<?> l ? (List<String>) l : List.of();
        } catch (ReflectiveOperationException e) {
            return List.of();
        }
    }

    /**
     * {@code TAB_WITHOUT_LABEL} / {@code STEP_WITHOUT_LABEL} (formDesigner.md
     * DS3.8, FD50 D; phase D2a): a Tab or Step without a label shows its code;
     * a checker warning, never a build issue (it never refuses a step).
     */
    private static void labels(DataForm form, List<ConfigIssue> issues) {
        for (Object node : drawnNodes(form)) { // a Tab not drawn is TAB_OUTSIDE_TABS already
            if (node instanceof Tab t && (t.getLabel() == null || t.getLabel().isBlank())) {
                issues.add(ConfigIssue.warning("TAB_WITHOUT_LABEL", t.getId(), "Form '" + form.getCode()
                        + "': Tab without label: shows its code " + t.getCode()));
            } else if (node instanceof Step s && (s.getLabel() == null || s.getLabel().isBlank())) {
                issues.add(ConfigIssue.warning("STEP_WITHOUT_LABEL", s.getId(), "Form '" + form.getCode()
                        + "': Step without label: shows its code " + s.getCode()));
            }
        }
    }

    /** The FormRefs the form view draws (content slot, Groups, Boxes, Tabs there), in tree order (phase 3-10). */
    public static List<FormRef> formRefs(DataForm form) {
        List<FormRef> out = new ArrayList<>();
        for (Object node : drawnNodes(form)) if (node instanceof FormRef r) out.add(r);
        return out;
    }

    /**
     * The FormRef rules that need the other forms (renderables.md RN15.16
     * "3-10 built"; phase 3-10, P135 A), warnings:
     * <ul>
     *   <li>{@code FORM_REF_LIMITS}: {@code min} above {@code max}, a negative
     *       limit, a {@code max} of 0, or {@code one} with a limit above 1;</li>
     *   <li>{@code FORM_REF_LEFT_OUT}: the embedded form holds a Table or a
     *       FormRef; an embedded form draws its Inputs and display pieces only,
     *       so they are left out of each child (nested children come later);</li>
     *   <li>{@code FORM_REF_ENTITY}: the embedded form has no entity (its
     *       children could not be saved).</li>
     * </ul>
     * An unknown form is the reference check's {@code DANGLING_REFERENCE};
     * a link that does not lead to the outer form's entity is
     * {@code PARENT_REFERENCE_WRONG_TYPE} (the checks of a table's row form
     * and parent reference, which a FormRef's derived element shares).
     */
    public static List<ConfigIssue> checkFormRefs(DataForm form, Map<String, DataForm> forms) {
        List<ConfigIssue> issues = new ArrayList<>();
        for (FormRef ref : formRefs(form)) {
            String where = "Form '" + form.getCode() + "', FormRef '" + ref.getCode() + "'";
            Integer min = ref.getMin();
            Integer max = ref.getMax();
            if ((min != null && min < 0) || (max != null && max < 1) || (min != null && max != null && min > max)
                    || (ref.one() && ((min != null && min > 1) || (max != null && max > 1)))) {
                issues.add(ConfigIssue.warning("FORM_REF_LIMITS", ref.getMinNodeId() != null ? ref.getMinNodeId()
                        : ref.getMaxNodeId() != null ? ref.getMaxNodeId() : ref.getId(), where + ": the limits min "
                        + min + " / max " + max + (ref.one() ? " do not fit one child" : " do not fit (0 ≤ min ≤ max, max ≥ 1)")
                        + "; the form view takes min " + ref.minOrZero() + " and max " + ref.maxOrNull()));
            }
            DataForm embedded = ref.getForm() == null ? null : forms.get(ref.getForm());
            if (embedded == null) continue;
            if (embedded.getEntity() == null || embedded.getEntity().isBlank()) {
                issues.add(ConfigIssue.warning("FORM_REF_ENTITY", ref.getFormNodeId() != null ? ref.getFormNodeId()
                        : ref.getId(), where + ": the embedded form '" + embedded.getCode()
                        + "' has no entity; its children cannot be saved"));
            }
            for (Object node : drawnNodes(embedded)) {
                if (node instanceof Table || node instanceof FormRef) {
                    issues.add(ConfigIssue.warning("FORM_REF_LEFT_OUT", ref.getId(), where + ": the embedded form '"
                            + embedded.getCode() + "' holds the " + kindOf(node) + " '" + codeOf(node)
                            + "'; an embedded form draws its Inputs and display pieces only, so it is left out"));
                }
            }
        }
        return issues;
    }

    /**
     * The Wizard rules that need the other forms (renderables.md RN15.16
     * "3-11 built"; phase 3-11), warnings: {@code DANGLING_REFERENCE} for an
     * {@code afterFinish} form that does not exist, and
     * {@code WIZARD_AFTER_FINISH_ENTITY} for one of another entity than the
     * wizard's form (the new record could not open there; the wizard then
     * goes back to its opener).
     */
    public static List<ConfigIssue> checkWizards(DataForm form, Map<String, DataForm> forms) {
        List<ConfigIssue> issues = new ArrayList<>();
        for (Object node : drawnNodes(form)) {
            if (!(node instanceof Wizard wizard) || wizard.getAfterFinish() == null || wizard.getAfterFinish().isBlank()) continue;
            String where = "Form '" + form.getCode() + "', Wizard '" + wizard.getCode() + "'";
            Long id = wizard.getAfterFinishNodeId() != null ? wizard.getAfterFinishNodeId() : wizard.getId();
            DataForm after = forms.get(wizard.getAfterFinish());
            if (after == null) {
                issues.add(ConfigIssue.warning("DANGLING_REFERENCE", id, where + ": the form after Finish '"
                        + wizard.getAfterFinish() + "' does not exist"));
            } else if (!java.util.Objects.equals(after.getEntity(), form.getEntity())) {
                issues.add(ConfigIssue.warning("WIZARD_AFTER_FINISH_ENTITY", id, where + ": the form after Finish '"
                        + after.getCode() + "' shows " + after.getEntity() + ", the wizard saves " + form.getEntity()
                        + "; after Finish the wizard goes back to where it was opened"));
            }
        }
        return issues;
    }

    /**
     * A form must not embed itself (renderables.md RN15.16 "3-10 built"; phase
     * 3-10, duck 5), directly or through a chain of FormRefs:
     * {@code FORM_EMBEDS_ITSELF} on every FormRef that starts such a cycle
     * (any FormRef in the form tree counts, drawn or not: an embedded form
     * leaves nested FormRefs out today, but the chain would still be a
     * cycle). The tree builder adds these to its build issues, so the server
     * refuses an insert, a move or a property change that closes a cycle.
     */
    public static List<ConfigIssue> embedCycles(Map<String, DataForm> forms) {
        Map<String, List<FormRef>> refs = new LinkedHashMap<>();
        for (DataForm form : forms.values()) {
            List<FormRef> own = new ArrayList<>();
            if (form.getContent() != null) {
                for (Object n : RendererChecks.nodesBelow(form.getContent())) if (n instanceof FormRef r) own.add(r);
            }
            refs.put(form.getCode(), own);
        }
        List<ConfigIssue> issues = new ArrayList<>();
        for (DataForm form : forms.values()) {
            for (FormRef ref : refs.getOrDefault(form.getCode(), List.of())) {
                if (ref.getForm() == null) continue;
                List<String> chain = pathBack(ref.getForm(), form.getCode(), refs, new HashSet<>());
                if (chain == null) continue;
                List<String> shown = new ArrayList<>();
                shown.add(form.getCode());
                shown.addAll(chain);
                issues.add(ConfigIssue.warning("FORM_EMBEDS_ITSELF", ref.getFormNodeId() != null ? ref.getFormNodeId()
                        : ref.getId(), "Form '" + form.getCode() + "', FormRef '" + ref.getCode()
                        + "': a form must not embed itself (" + String.join(" → ", shown) + ")"));
            }
        }
        return issues;
    }

    /**
     * A Wizard is its own form (formDesigner.md DS4.10, FD14 A; renderables.md
     * RN15.16 "3-11 built"; phase 3-11, duck 5): it stands directly in its
     * form's content slot and is the only piece there. {@code WIZARD_NOT_ALONE}
     * on every Wizard that has a sibling in the content slot or stands deeper
     * (in a Group, a Box, a Tab, a Step …). The tree builder adds these to its
     * build issues, so the server refuses an insert or a move beside a Wizard
     * and a Wizard put into a form that holds other pieces.
     */
    public static List<ConfigIssue> wizardsAlone(Map<String, DataForm> forms) {
        List<ConfigIssue> issues = new ArrayList<>();
        for (DataForm form : forms.values()) {
            FormContent content = form.getContent();
            if (content == null) continue;
            List<?> top = content.getChildren();
            for (Object n : RendererChecks.nodesBelow(content)) {
                if (!(n instanceof Wizard wizard)) continue;
                String where = "Form '" + form.getCode() + "', Wizard '" + wizard.getCode() + "': a Wizard is the only"
                        + " piece of its form's content (a wizard is its own form)";
                boolean direct = top.stream().anyMatch(c -> c == wizard);
                if (!direct) {
                    issues.add(ConfigIssue.warning("WIZARD_NOT_ALONE", wizard.getId(), where
                            + "; this one stands deeper, not directly in the content slot"));
                } else if (top.size() > 1) {
                    List<String> others = new ArrayList<>();
                    for (Object c : top) if (c != wizard) others.add(kindOf(c) + " '" + codeOf(c) + "'");
                    issues.add(ConfigIssue.warning("WIZARD_NOT_ALONE", wizard.getId(), where + "; beside it stand "
                            + String.join(", ", others)));
                }
            }
        }
        return issues;
    }

    /**
     * A wizard form (formDesigner.md DS4.10, FD84 A; phase D4a): its content
     * holds a Wizard. It opens only from ＋ Add of a list, so the designer's
     * choices of a row form, of inline forms and of the form after Finish
     * leave it out.
     */
    public static boolean isWizardForm(DataForm form) {
        if (form == null || form.getContent() == null) return false;
        for (Object n : RendererChecks.nodesBelow(form.getContent())) if (n instanceof Wizard) return true;
        return false;
    }

    /**
     * The chain of forms from {@code target} through {@code from} back to
     * {@code target} along FormRefs (formDesigner.md DS4.21; phase D4a): with
     * {@code from} as the form of a FormRef of {@code target}, the forms that
     * would show themselves ({@code [contactForm, contactForm]}); null when
     * {@code from} does not lead back. The words of {@code FORM_EMBEDS_ITSELF}.
     */
    public static List<String> embedChain(Map<String, DataForm> forms, String from, String target) {
        if (from == null || target == null) return null;
        Map<String, List<FormRef>> refs = new LinkedHashMap<>();
        for (DataForm form : forms.values()) {
            List<FormRef> own = new ArrayList<>();
            if (form.getContent() != null) {
                for (Object n : RendererChecks.nodesBelow(form.getContent())) if (n instanceof FormRef r) own.add(r);
            }
            refs.put(form.getCode(), own);
        }
        List<String> path = pathBack(from, target, refs, new HashSet<>());
        if (path == null) return null;
        List<String> shown = new ArrayList<>();
        shown.add(target);
        shown.addAll(path);
        return shown;
    }

    /**
     * What an embedded form leaves out (the words of {@code FORM_REF_LEFT_OUT};
     * formDesigner.md DS4.21, phase D4a): its drawn Tables and FormRefs as
     * "table employees", "inline forms phones", in tree order.
     */
    public static List<String> leftOutWhenEmbedded(DataForm form) {
        List<String> out = new ArrayList<>();
        if (form == null) return out;
        for (Object node : drawnNodes(form)) {
            if (node instanceof Table t) out.add("table " + t.getCode());
            else if (node instanceof FormRef r) out.add("inline forms " + r.getCode());
        }
        return out;
    }

    /** The forms from {@code from} to {@code target} along FormRefs (both included), or null when there is no way. */
    private static List<String> pathBack(String from, String target, Map<String, List<FormRef>> refs, Set<String> seen) {
        if (from.equals(target)) return new ArrayList<>(List.of(from));
        if (!seen.add(from)) return null;
        for (FormRef r : refs.getOrDefault(from, List.of())) {
            if (r.getForm() == null) continue;
            List<String> rest = pathBack(r.getForm(), target, refs, seen);
            if (rest != null) {
                rest.add(0, from);
                return rest;
            }
        }
        return null;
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
        drawn(children, null, out);
    }

    /**
     * {@code parent}: the container whose children these are (null: the
     * content slot); a Tab is drawn only in a Tabs (phase 3-9), a Step only in
     * a Wizard, a Wizard only directly in the content slot (phase 3-11).
     */
    private static void drawn(List<?> children, Object parent, List<Object> out) {
        for (Object child : children) {
            if (!FormLoader.drawnIn(child, parent)) continue;
            out.add(child);
            List<?> inner = FormLoader.containerChildren(child);
            if (inner != null && FormLoader.drawnByForm(child)) drawn(inner, child, out);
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
            if (node instanceof Wizard) continue; // the build issue WIZARD_NOT_ALONE names it (wizardsAlone)
            if (node instanceof Step) {
                issues.add(ConfigIssue.warning("STEP_OUTSIDE_WIZARD", RendererChecks.idOfNode(node), "Form '"
                        + form.getCode() + "', Step '" + field.getCode() + "': a Step stands only directly in a Wizard;"
                        + " this one and what it holds are never shown"));
                continue;
            }
            if (node instanceof Tab) {
                issues.add(ConfigIssue.warning("TAB_OUTSIDE_TABS", RendererChecks.idOfNode(node), "Form '"
                        + form.getCode() + "', Tab '" + field.getCode() + "': a Tab stands only directly in a Tabs;"
                        + " this one and what it holds are never shown"));
                continue;
            }
            issues.add(ConfigIssue.warning("FIELD_OUTSIDE_CONTENT", RendererChecks.idOfNode(node), "Form '"
                    + form.getCode() + "', " + kindOf(node) + " '" + field.getCode() + "': a form draws input"
                    + " fields, tables, form refs, actions, tabs and wizards only in its content slot, in a Group's content, in a Box,"
                    + " in a Tab's content and in a Step's content there (and actions in a table's actions and rowActions); this one"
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
        return node instanceof Input || node instanceof Table || node instanceof FormRef;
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
            // the types each slot runs come from what the place holds (Places, phase D2a)
            actionSlot(where, table, table.getActions(), "actions", runs(TableActions.class), issues);
            actionSlot(where, table, table.getRowActions(), "rowActions", runs(TableRowActions.class), issues);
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

    /** The action types a slot kind runs, read from what it holds ({@link Places#actionTypes(Class)}), in enum order. */
    private static Set<ActionType> runs(Class<?> slotKind) {
        Set<ActionType> out = java.util.EnumSet.noneOf(ActionType.class);
        for (String t : Places.actionTypes(slotKind)) out.add(ActionType.valueOf(t));
        return out;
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
                    + (FormLoader.TABLE.equals(type) ? "Table" : FormLoader.FORM_REF.equals(type) ? "FormRef" : "Input") + " '" + row.getCode()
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

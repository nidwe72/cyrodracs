package sciens.cyrodracs.form;

import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Group;
import sciens.cyrodracs.renderer.IPiece;
import sciens.cyrodracs.renderer.LayoutHints;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A piece of a form that the form's evaluation answers for (renderables.md
 * RN10, RN15.4; phase 3-6), filled by the form loader beside the derived
 * index ({@code DataForm.getPieces()}, by code, in tree order).
 *
 * <ul>
 *   <li>A <b>display unit</b>: a renderer piece in a place where the form view
 *       draws pieces (the content slot, the content of a Group that holds
 *       input fields, a Box that holds input fields) whose subtree holds no
 *       input field: the evaluation renders it for the record as the form
 *       state makes it (context page) and sends the filled tree.</li>
 *   <li>A <b>container</b> ({@link #holdsFields()}): a Group or a Box that holds
 *       an Input or a Table somewhere below. The form view draws it itself
 *       (frame, layout); the evaluation answers its visibility and, for a
 *       Group with a title, the filled title. A hidden container hides and
 *       saves empty everything inside it (RN10).</li>
 * </ul>
 *
 * <p>The answer is keyed by the piece's code (RN15.4, decided in 3-6): the
 * checker warns {@code DUPLICATE_CODE} when an answered piece shares its code
 * with another answered piece, an Input or a Table.
 *
 * @param piece                the piece
 * @param holdsFields          a container with input fields below (drawn by the form view)
 * @param autoReloadOnChangeOf the reload entries computed at load, never stored (RN3.4): the
 *                             fields whose binding starts the paths the piece reads (a display
 *                             unit: every path of its subtree; a container: its path rule)
 */
public record FormPiece(IPiece piece, boolean holdsFields, List<String> autoReloadOnChangeOf) {

    public FormPiece {
        autoReloadOnChangeOf = List.copyOf(autoReloadOnChangeOf);
    }

    /** The piece's code: its key in the evaluation's answer. */
    public String code() {
        return piece.getCode();
    }

    /** The piece's own visibility rule, or null. */
    public VisibilityRule rule() {
        return piece instanceof AbstractPiece a ? a.getVisibilityRule() : null;
    }

    /** The hint label the form view draws above a display unit (the piece's {@code hints.label}), or null. */
    public String hintLabel() {
        return piece instanceof AbstractPiece a && a.getHints() instanceof LayoutHints h ? h.getLabel() : null;
    }

    /** The stored reload entries (a Group's, a Box's, since 3-9 a Tabs' or a Tab's, since 3-11 a Wizard's or a Step's {@code reloadOnChangeOf}); empty for other kinds. */
    public List<String> storedReloadOnChangeOf() {
        if (piece instanceof Group g && g.getReloadOnChangeOf() != null) return g.getReloadOnChangeOf();
        if (piece instanceof Box b && b.getReloadOnChangeOf() != null) return b.getReloadOnChangeOf();
        if (piece instanceof Tabs t && t.getReloadOnChangeOf() != null) return t.getReloadOnChangeOf();
        if (piece instanceof Tab t && t.getReloadOnChangeOf() != null) return t.getReloadOnChangeOf();
        if (piece instanceof Wizard w && w.getReloadOnChangeOf() != null) return w.getReloadOnChangeOf();
        if (piece instanceof Step s && s.getReloadOnChangeOf() != null) return s.getReloadOnChangeOf();
        return List.of();
    }

    /** The stored and the computed reload entries, without repeats. */
    public List<String> reloadOnChangeOf() {
        Set<String> all = new LinkedHashSet<>(storedReloadOnChangeOf());
        all.addAll(autoReloadOnChangeOf);
        return new ArrayList<>(all);
    }
}

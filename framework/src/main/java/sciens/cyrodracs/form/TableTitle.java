package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;
import sciens.cyrodracs.renderer.TextRole;

/**
 * The slot {@code title} of a {@link Table} (renderables.md RN2.8, RN15.16
 * "3-8 built"; parley P18 A; phase 3-8): the single child {@code title},
 * coded {@code <table>_title}, holding its layout (an HBoxLayout by default,
 * no row) and its pieces, drawn in the table's header instead of the table's
 * code. Its pieces are rendered on the form's record (context page) by the
 * form's evaluation, which answers the slot by its code like a display piece.
 * Not stored by default: the header shows the table's code, as before.
 */
@ConfigKind(value = "TableTitle", fieldName = "title")
public class TableTitle extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "title"; }

    @Override
    public TextRole defaultRole() { return TextRole.title; }
}

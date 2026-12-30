package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;

/**
 * The slot {@code footer} of a {@link Table} (renderables.md RN2.8, RN15.16
 * "3-8 built"; parley P18 A; phase 3-8): the single child {@code footer},
 * coded {@code <table>_footer}, holding its layout (an HBoxLayout by default,
 * no row) and its pieces, drawn under the rows. Rendered on the form's record
 * by the form's evaluation (answered by its code). Not stored by default.
 */
@ConfigKind(value = "TableFooter", fieldName = "footer")
public class TableFooter extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "footer"; }
}

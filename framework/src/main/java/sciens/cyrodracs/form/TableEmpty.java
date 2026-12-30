package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;

/**
 * The slot {@code empty} of a {@link Table} (renderables.md RN2.8, RN15.16
 * "3-8 built"; parley P18 A, P34 A; phase 3-8): the single child
 * {@code empty}, coded {@code <table>_empty}, holding its layout (an
 * HBoxLayout by default, no row) and its pieces: what the table shows when it
 * has no row, instead of the framework's "No entries.". Rendered on the
 * form's record by the form's evaluation (answered by its code). Not stored by
 * default.
 */
@ConfigKind(value = "TableEmpty", fieldName = "empty")
public class TableEmpty extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "empty"; }
}

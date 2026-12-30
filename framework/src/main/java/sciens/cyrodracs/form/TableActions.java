package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.PlaceHolds;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;

/**
 * The slot {@code actions} of a {@link Table} (renderables.md RN2.8, RN15.16
 * "3-8 built"; parley P18 A, P32 A; phase 3-8): the single child
 * {@code actions}, coded {@code <table>_actions}: the table's buttons in its
 * header. The framework fills it from the table's flags (Add, from
 * {@code allowAdd} and {@code editable}: {@link FrameworkActions#ofTable});
 * stored children are <b>extra</b> Actions of type {@code ADD} (an Add with
 * its own label or style). Clear filters and reload stay the header's own
 * icons. Not stored by default.
 */
@PlaceHolds(value = Holds.ACTIONS, actionTypes = {"ADD"})
@ConfigKind(value = "TableActions", fieldName = "actions")
public class TableActions extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "actions"; }
}

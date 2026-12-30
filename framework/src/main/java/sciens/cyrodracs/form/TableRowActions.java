package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.PlaceHolds;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;

/**
 * The slot {@code rowActions} of a {@link Table} (renderables.md RN2.8,
 * RN15.16 "3-8 built"; parley P18 A, P32 A; phase 3-8): the single child
 * {@code rowActions}, coded {@code <table>_rowActions}: the buttons of every
 * saved row. The framework fills it from the table's flags (Edit at the row's
 * start from {@code allowEdit}, Delete at its end from {@code allowDelete},
 * both only for an editable table: {@link FrameworkActions#ofTable}); stored
 * children are <b>extra</b> Actions of type {@code EDIT} or {@code DELETE}
 * (drawn after the framework's Delete). Not stored by default.
 */
@PlaceHolds(value = Holds.ACTIONS, actionTypes = {"EDIT", "DELETE"})
@ConfigKind(value = "TableRowActions", fieldName = "rowActions")
public class TableRowActions extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "rowActions"; }
}

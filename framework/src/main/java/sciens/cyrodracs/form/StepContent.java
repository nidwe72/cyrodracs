package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.PlaceHolds;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.FormLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;

/**
 * The slot {@code content} of a {@link Step} (renderables.md RN10, RN15.16
 * "3-11 built"; phase 3-11): the single child {@code content}, coded
 * {@code <step>_content}, holding its layout (a {@link FormLayout} by
 * default, no row: it stacks the fields as the form's content does, P103 A)
 * and its pieces: what a form's content holds (Inputs, FormRefs, Tables,
 * Actions, Tabs, renderer pieces), never a Wizard or a Step.
 */
@PlaceHolds(Holds.FIELDS)
@ConfigKind(value = "StepContent", fieldName = "content")
public class StepContent extends Slot {

    @Override
    protected ILayout defaultLayout() { return new FormLayout(); }

    @Override
    public String suffix() { return "content"; }
}

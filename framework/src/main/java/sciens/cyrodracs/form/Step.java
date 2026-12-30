package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.IBlockPiece;
import sciens.cyrodracs.renderer.IComposite;
import sciens.cyrodracs.renderer.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * One step of a {@link Wizard} (renderables.md RN10, RN15.16 "3-11 built";
 * parley P23 A, P136 A; phase 3-11): a composite with the slot
 * {@code content} ({@link StepContent}, a FormLayout by default, which stacks
 * the fields like the form's content) and a plain {@link #getLabel() label}
 * (as a Tab's, FD40 A: a property, not a title slot; after T1 a text key).
 * Without a label the step shows its code.
 *
 * <ul>
 *   <li>It stands only directly in a Wizard ({@code STEP_OUTSIDE_WIZARD}
 *       elsewhere; the tree editor refuses it); its code is unique in the
 *       whole form (P92).</li>
 *   <li>Its content holds what a form's content holds (Inputs, FormRefs,
 *       display pieces, Groups, Boxes, Tabs, Actions); a Step's content is a
 *       place where a form draws fields.</li>
 *   <li>Its visibility rule (P136 A) is answered by the evaluation like a
 *       Tab's; a hidden step (or one whose pieces are all hidden) is skipped by
 *       Back and Next, left out of "Step n of m" and the summary, and its
 *       fields are saved empty (RN10).</li>
 * </ul>
 */
@ConfigKind(value = "Step", fieldName = "children", collection = true)
public class Step extends AbstractPiece implements IFormPiece, IBlockPiece, IComposite {

    /** The step's word in the bar; null: its code. A plain string until T1. */
    @ConfigProperty(askOnAdd = true)
    private String label;
    /** The fields whose change re-evaluates the Step's rule (as a Tab's); a list. */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigChild(allowed = StepContent.class)
    private StepContent content;

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public StepContent getContent() { return content; }
    public void setContent(StepContent content) { this.content = content; }

    /** The word in the step bar: the label, else the code. */
    public String labelOrCode() {
        return label == null || label.isBlank() ? getCode() : label;
    }

    @Override
    public List<Slot> slots() {
        return content == null ? List.of() : List.of(content);
    }
}

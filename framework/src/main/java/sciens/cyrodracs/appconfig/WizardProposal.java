package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * The proposal of "New wizard from this form" (formDesigner.md DS4.22; FD54 A;
 * phase D4a, K6): the answer of the query {@code configWizardProposal(formId)}.
 * One step per part of the form (each Tab of a Tabs at the outermost level and
 * each outermost Group; loose pieces before the first part make a first step
 * named by the form's label, loose pieces after a part join the step before).
 *
 * @param code    the proposed code of the new form ({@code eventFormWizard}, free among the forms)
 * @param label   the proposed label ("New " + the form's label)
 * @param steps   the proposed steps in page order
 * @param leftOut the reload entries that go with the proposed ticks
 *                ("date: reload on year removed (year not copied)")
 */
public record WizardProposal(String code, String label, List<WizardStepProposal> steps,
                             List<RuleTidyUp.TidyRow> leftOut) {

    /**
     * One proposed step.
     *
     * @param label  the part's label (a Tab's label, a Group's title, else from its code; the form's for loose pieces)
     * @param code   the step's code from the label ("Price and capacity" → {@code priceAndCapacity})
     * @param ticked proposed; false with {@code reason} ("only tables")
     * @param pieces the part's pieces (outermost in it), each ticked or not with its reason
     */
    public record WizardStepProposal(String label, String code, boolean ticked, String reason,
                                     List<WizardPieceProposal> pieces) {}

    /**
     * One piece of a proposed step.
     *
     * @param id     the piece's row id (sent back in {@code WizardStepInput.ids})
     * @param reason why it is not ticked: "left out: a table needs a saved record", "set by the server"
     */
    public record WizardPieceProposal(Long id, String code, boolean ticked, String reason) {}
}

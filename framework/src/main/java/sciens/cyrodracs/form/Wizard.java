package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.IBlockPiece;

import java.util.ArrayList;
import java.util.List;

/**
 * A Wizard (renderables.md RN10, RN15.16 "3-11 built"; parley P23 A, P136 A;
 * formDesigner.md DS4.10, FD14 A; phase 3-11): a container of {@link Step}
 * pieces, shown one step at a time (the framework's inner StackedLayout, never
 * stored nor offered), with a step bar and the framework's buttons Cancel,
 * Back, Next and Finish (not configured). It holds Steps only (ordered), the
 * same model as {@link Tabs} and {@link Tab} (rubber duck 7, D3).
 *
 * <ul>
 *   <li>A Wizard is <b>its own form</b> (FD14 A): it stands directly in its
 *       form's content slot and is the only piece there; anything else is the
 *       build issue {@code WIZARD_NOT_ALONE}, so the server refuses a change
 *       that brings it ({@link FormChecks#wizardsAlone}).</li>
 *   <li>Next checks the current step only (mandatory fields, validity rules,
 *       a FormRef's limits); Finish saves the whole record with the children
 *       of its FormRefs in one transaction (the form's Save); Cancel leaves
 *       nothing behind.</li>
 *   <li>{@link #getSummary() summary} (on by default, P136 A): the last step
 *       starts with a read-only summary of the earlier steps, each with an
 *       "Edit" link.</li>
 *   <li>{@link #getAfterFinish() afterFinish} (P136 A, screen 7 A): the form
 *       the new record opens in after Finish (the daily form, so its tables
 *       can be filled at once); empty: back to where the wizard was opened.</li>
 *   <li>A Wizard never fills the window (decided in 3-11): a wizard form
 *       scrolls whatever its height setting says; a step is a short form.</li>
 * </ul>
 */
@ConfigKind(value = "Wizard", fieldName = "children", collection = true)
public class Wizard extends AbstractPiece implements IFormPiece, IBlockPiece {

    /** A read-only summary of the earlier steps on the last one; on by default. */
    @ConfigProperty(defaultValue = "true")
    private Boolean summary;
    private Long summaryNodeId;
    /** The form the new record opens in after Finish (a form's code); null: back to the opener. */
    @ConfigProperty(refersTo = ConfigProperty.FORM)
    private String afterFinish;
    private Long afterFinishNodeId;
    /** The fields whose change re-evaluates the Wizard's rule (as a Tabs'); a list. */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigChildren(allowed = Step.class, ordered = true, holds = Holds.STEPS)
    private List<Step> children = new ArrayList<>();

    public Boolean getSummary() { return summary; }
    public void setSummary(Boolean summary) { this.summary = summary; }
    public Long getSummaryNodeId() { return summaryNodeId; }

    public String getAfterFinish() { return afterFinish; }
    public void setAfterFinish(String afterFinish) { this.afterFinish = afterFinish; }
    public Long getAfterFinishNodeId() { return afterFinishNodeId; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public List<Step> getChildren() { return children; }
    public void setChildren(List<Step> children) { this.children = children; }

    /** The summary is shown unless switched off. */
    public boolean summaryOrDefault() { return !Boolean.FALSE.equals(summary); }
}

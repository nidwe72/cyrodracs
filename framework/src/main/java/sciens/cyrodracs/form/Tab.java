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
 * One tab of a {@link Tabs} container (renderables.md RN2.8, RN15.16 "3-9
 * built"; parley P17 A, P134 A, FD40 A; phase 3-9): a composite with the slot
 * {@code content} ({@link TabContent}, a FormLayout by default, which stacks
 * the fields like the form's content) and a plain {@link #getLabel() label}
 * (FD40 A: a property like an Input's label, not a title slot; after T1 a text
 * key). Without a label the tab shows its code.
 *
 * <ul>
 *   <li>It stands only directly in a Tabs ({@code TAB_OUTSIDE_TABS} elsewhere;
 *       the tree editor refuses it); its code is unique in the whole form
 *       (P92).</li>
 *   <li>A Tab whose pieces are all hidden is not drawn; the first visible tab
 *       opens, also after Save (the open tab is not remembered); a tab that
 *       holds an error gets a mark and Save switches to the first such tab
 *       (P134 A). A Tab not open is not hidden: its fields keep their values
 *       and are saved.</li>
 *   <li>Its visibility rule is answered by the evaluation like a Group's; a
 *       hidden Tab hides and saves empty everything inside it (RN10).</li>
 * </ul>
 */
@ConfigKind(value = "Tab", fieldName = "children", collection = true)
public class Tab extends AbstractPiece implements IFormPiece, IBlockPiece, IComposite {

    /** The tab's word; null: its code. A plain string until T1 (FD40 A). */
    @ConfigProperty(askOnAdd = true)
    private String label;
    /** The fields whose change re-evaluates the Tab's rule (as a Group's); a list. */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigChild(allowed = TabContent.class)
    private TabContent content;

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public TabContent getContent() { return content; }
    public void setContent(TabContent content) { this.content = content; }

    /** The word on the tab: the label, else the code. */
    public String labelOrCode() {
        return label == null || label.isBlank() ? getCode() : label;
    }

    @Override
    public List<Slot> slots() {
        return content == null ? List.of() : List.of(content);
    }
}

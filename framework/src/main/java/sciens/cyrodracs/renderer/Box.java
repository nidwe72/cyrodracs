package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.metamodel.ConfigKind;

import java.util.ArrayList;
import java.util.List;

/**
 * A plain container (renderables.md RN2.3, RN4; phase 1b-2): exactly one layout
 * (an {@link HBoxLayout} by default, stored without a row, RN14.2) and its
 * ordered children, any piece. A Box is a block (RN2.9): a text run never
 * crosses it, and inside it the pieces form their own runs. A Box that draws
 * nothing but spacers is not drawn (decided while building 1b-2). In a cell
 * every layout gives one line (RN4).
 */
@ConfigKind(value = "Box", fieldName = "children", collection = true)
public class Box extends AbstractPiece implements IBlockPiece {

    @ConfigChild(allowed = ILayout.class)
    private ILayout layout;
    /**
     * In a form (phase 3-6, renderables.md RN10): the fields whose change
     * re-evaluates the Box (its rule); a list. A renderer ignores it.
     */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigChildren(allowed = IPiece.class, ordered = true, holds = Holds.FIELDS)
    private List<IPiece> children = new ArrayList<>();

    public ILayout getLayout() { return layout; }
    public void setLayout(ILayout layout) { this.layout = layout; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public List<IPiece> getChildren() { return children; }
    public void setChildren(List<IPiece> children) { this.children = children; }

    /** The layout to use: the stored one, else the default HBoxLayout with default settings. */
    public ILayout layoutOrDefault() {
        return layout != null ? layout : new HBoxLayout();
    }
}

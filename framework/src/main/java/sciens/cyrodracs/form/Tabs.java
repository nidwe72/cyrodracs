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
 * Tabs (renderables.md RN2.8, RN4, RN15.16 "3-9 built"; parley P17 A, P11 A,
 * P134 A; phase 3-9): a container of {@link Tab} pieces, one visible at a
 * time (the framework's inner StackedLayout, never stored nor offered). It
 * holds Tabs only (ordered); there is no layout node. On a compact container
 * (below 600 px, measured on the nearest container, P22 A) the tab row
 * becomes one dropdown; nothing is configured for it.
 *
 * <p>A form piece ({@link IFormPiece}): only a form draws it, where fields may
 * stand (the content slot, a Group's content, a Box there, a Tab's content);
 * in a renderer the checker warns {@code FIELD_OUTSIDE_CONTENT} and the render
 * service draws nothing. The form view draws it itself (a container, like a
 * Group that holds fields); the evaluation answers its visibility rule and a
 * hidden Tabs hides and saves empty everything inside it (RN10).
 */
@ConfigKind(value = "Tabs", fieldName = "children", collection = true)
public class Tabs extends AbstractPiece implements IFormPiece, IBlockPiece {

    /** The fields whose change re-evaluates the Tabs' rule (as a Group's); a list. */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigChildren(allowed = Tab.class, ordered = true, holds = Holds.TABS)
    private List<Tab> children = new ArrayList<>();

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public List<Tab> getChildren() { return children; }
    public void setChildren(List<Tab> children) { this.children = children; }
}

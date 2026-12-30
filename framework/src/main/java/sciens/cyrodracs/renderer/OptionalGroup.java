package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;

import java.util.ArrayList;
import java.util.List;

/**
 * An inline container that disappears when all its value pieces are empty or
 * hidden (renderables.md RN2.3, parley P1 A): {@code name} + group
 * [{@code " ("}, {@code company.name}, {@code ")"}] reads "Leica (Leitz)" or
 * "Leica". It holds inline pieces only (P42 A); the registry allows only
 * {@link IInlinePiece} kinds in {@link #getChildren()}, so a block row below it
 * is reported by the loader ({@code UNKNOWN_CHILD}). It has no layout node
 * (RN2.9).
 *
 * <p>Value pieces (P35 A): Field, Range, Text with placeholders, and (step 1b)
 * Ref (phase 1b-3) and Injectable by what they return; Literals and Texts without
 * placeholders do not count. A group inside a group counts by its own value
 * pieces. A group without any value piece is refused by the checker
 * ({@link RendererChecks}) unless it has its own visibility rule: then the
 * rule decides (a converted section that holds only Literals).
 */
@ConfigKind(value = "OptionalGroup", fieldName = "children", collection = true)
public class OptionalGroup extends AbstractPiece implements IInlinePiece {

    @ConfigChildren(allowed = IInlinePiece.class, ordered = true, holds = Holds.DISPLAY)
    private List<IInlinePiece> children = new ArrayList<>();

    public List<IInlinePiece> getChildren() { return children; }
    public void setChildren(List<IInlinePiece> children) { this.children = children; }

    /** True when a piece is a value piece of a group (P35 A); a nested group counts by its own pieces. */
    public static boolean isValuePiece(IPiece piece) {
        if (piece instanceof FormattedPiece) return true;
        if (piece instanceof ISplicedPiece) return true; // counts by what it returns (a Ref, phase 1b-3)
        if (piece instanceof Text text) return !text.placeholders().isEmpty();
        if (piece instanceof OptionalGroup group) return group.hasValuePiece();
        return false;
    }

    /** True when the group holds at least one value piece (P35 A). */
    public boolean hasValuePiece() {
        return children != null && children.stream().anyMatch(OptionalGroup::isValuePiece);
    }
}

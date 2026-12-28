package sciens.cyrodracs.renderer;

/**
 * The hints a piece gives its parent's layout (renderables.md RN4, RN14.2,
 * parley P86 A): the single child {@code hints} of any piece, of the one kind
 * {@link LayoutHints}. An interface so the relation stays out of the
 * production descriptors until the kind is registered (metamodel.md MM3).
 */
public interface ILayoutHints {

    /** The hints node's code ({@code <child>_hints}). */
    String getCode();

    /** The stretch factor (0: keeps its size). */
    Integer getStretch();

    /** The alignment across the parent's direction; null: the parent layout's. */
    Alignment getAlignment();
}

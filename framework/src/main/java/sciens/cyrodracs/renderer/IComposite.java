package sciens.cyrodracs.renderer;

import java.util.List;

/**
 * A composite piece (renderables.md RN2.8, parley P9 A, P16 A; phase R2A):
 * a piece with named slots instead of one child list. {@link Group} and
 * {@link Alert} in step 2. The composite places its slots; inside a slot the
 * slot's layout places the children. Used by the walks of the render
 * service, the collect phase and the checker.
 */
public interface IComposite extends IPiece {

    /** The stored slots in drawing order (title before content); an empty slot is not stored. */
    List<Slot> slots();
}

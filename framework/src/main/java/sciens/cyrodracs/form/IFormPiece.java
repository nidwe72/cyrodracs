package sciens.cyrodracs.form;

import sciens.cyrodracs.renderer.IPiece;

/**
 * A piece that only a form draws (renderables.md RN15.3): an {@link Input}
 * or a {@link Table}, and since phase 3-7 an {@link Action} (a button; it
 * follows the same place rules but is no field: not in the derived index). Since phase 3-6 it is an {@link IPiece}, so a form's
 * containers hold it too: the content of a Group and a Box inside a form's
 * content slot (RN10, "a hidden container hides and saves empty everything
 * inside it"; formDesigner.md DS4.3). Where a form does not draw it (a
 * renderer, a title, an Alert, an Each) the checker warns
 * {@code FIELD_OUTSIDE_CONTENT} and the tree editor refuses the step
 * ({@code STRUCTURE_RULE}); the render service draws nothing for it. Until
 * 3-6 it was no {@code IPiece} and the loader refused it outside the content
 * slot ({@code UNKNOWN_CHILD}).
 */
public interface IFormPiece extends IPiece {
}

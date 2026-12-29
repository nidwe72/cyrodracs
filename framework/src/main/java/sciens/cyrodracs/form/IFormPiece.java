package sciens.cyrodracs.form;

/**
 * A piece that only a form holds (renderables.md RN15.3): an {@link Input}
 * or a {@link Table}. Deliberately not an {@code IPiece}: a renderer and a
 * renderer's slots may not hold one (the loader's {@code UNKNOWN_CHILD});
 * only the form's content slot ({@link FormContent}) allows it.
 */
public interface IFormPiece {

    String getCode();
}

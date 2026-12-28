package sciens.cyrodracs.renderer;

/**
 * An {@link IRenderer} that stands below a root (renderables.md RN2): every
 * renderer kind except the {@code EntityRenderer}, which appears only as a root
 * and is reused through a Ref (RN1). The relation {@code children} of the
 * {@code EntityRenderer} allows every registered kind implementing this
 * interface (RN5).
 */
public interface IPiece extends IRenderer {

    /** The piece's code, unique within its renderer (RN2, RN5). */
    String getCode();
}

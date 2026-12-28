package sciens.cyrodracs.renderer;

/**
 * A configured kind that draws (renderables.md RN1, RN1.1, parley P49 A): the
 * annotated class is the config node loaded from the tree and, from phase
 * 1a-3 on, renders a record into a filled tree. The {@code EntityRenderer} is
 * the named root; every other kind is an {@link IPiece}.
 *
 * <p>Phase 1a-1 has the kinds as configuration only; the render method comes
 * with phase 1a-3.
 */
public interface IRenderer {
}

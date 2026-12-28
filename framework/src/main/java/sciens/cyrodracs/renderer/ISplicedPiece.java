package sciens.cyrodracs.renderer;

/**
 * A spliced piece (renderables.md RN2.9, parley P24 A): it is replaced by what
 * it returns, as if those pieces were configured in its place. Returned inline
 * pieces join the neighbouring text run, returned blocks are placed by the
 * layout. It may stand wherever an inline piece may, an
 * {@link OptionalGroup} included (it counts there by what it returns, P35 A),
 * and in every container. {@link Ref} is spliced (phase 1b-3); the Injectable
 * follows in 1b-5.
 *
 * <p>It extends {@link IInlinePiece} only so the registry allows it where
 * inline pieces are allowed; the render service and the checker treat it
 * before the inline/block split.
 */
public interface ISplicedPiece extends IInlinePiece {
}

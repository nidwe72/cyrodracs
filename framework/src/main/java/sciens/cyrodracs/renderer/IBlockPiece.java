package sciens.cyrodracs.renderer;

/**
 * A block (box-like) piece (renderables.md RN2.9, parley P15 A): placed by its
 * parent's layout, never part of a text run. A text run never crosses a block:
 * the inline pieces before and after it are two runs. Badge, Chip, StatusDot,
 * Box, Stretch and Spacing are blocks (step 1b); an {@link OptionalGroup}
 * refuses them (P42 A).
 */
public interface IBlockPiece extends IPiece {
}

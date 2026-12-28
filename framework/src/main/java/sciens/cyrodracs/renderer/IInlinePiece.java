package sciens.cyrodracs.renderer;

/**
 * An inline (word-like) piece (renderables.md RN2.9): neighbouring inline
 * pieces join into one text run. Text, Field, Range, Literal and OptionalGroup
 * are inline; an {@link OptionalGroup} holds inline pieces only (RN2.3, parley
 * P42 A).
 */
public interface IInlinePiece extends IPiece {
}

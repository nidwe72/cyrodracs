package sciens.cyrodracs.renderer;

import sciens.cyrodracs.renderer.format.DateStyle;
import sciens.cyrodracs.renderer.format.Format;

/**
 * A piece that shows a value by path with a format and its options
 * (renderables.md RN2.1, RN2.2, RN2.7): the word pieces Field and Range
 * ({@link FormattedPiece}) and the display leaves Badge, Chip and StatusDot
 * ({@link DisplayPiece}, "a path with a format, like a Field", parley P29 A).
 * The render service and the checker read the options through this
 * interface.
 */
public interface IFormatted extends IPiece {

    /** The value's path; a display leaf may have fixed words instead (then null). */
    String getPath();
    /** The format; null means {@code asIs}. */
    Format getFormat();
    String getPattern();
    Integer getDigits();
    String getCurrency();
    String getCurrencyPath();
    DateStyle getStyle();
    Boolean getSeconds();
    String getYesWord();
    String getNoWord();
    Boolean getCheckMark();
}

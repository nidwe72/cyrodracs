package sciens.cyrodracs.renderer.format;

import sciens.cyrodracs.renderer.FormattedPiece;
import sciens.cyrodracs.renderer.IFormatted;

/**
 * The options one format call reads (renderables.md RN2.7): those of a
 * {@link FormattedPiece} (Field, Range), or a Text placeholder's format and
 * pattern ({@code {price:money}}, {@code {startTime:time:HH:mm}}). Every
 * format reads only its own options (see {@link Format}). The currency of
 * money is resolved by the caller (it may come from a path of the record).
 */
public record FormatOptions(Format format, String pattern, Integer digits, DateStyle style, Boolean seconds,
                            String yesWord, String noWord, Boolean checkMark) {

    /** A format with an optional pattern and no other options (a Text placeholder). */
    public static FormatOptions of(Format format, String pattern) {
        return new FormatOptions(format, pattern, null, null, null, null, null, null);
    }

    /** The options of a Field, a Range or a display leaf ({@link IFormatted}). */
    public static FormatOptions of(IFormatted piece) {
        return new FormatOptions(piece.getFormat(), piece.getPattern(), piece.getDigits(), piece.getStyle(),
                piece.getSeconds(), piece.getYesWord(), piece.getNoWord(), piece.getCheckMark());
    }

    /** The format; {@code asIs} when none is set (RN2.1). */
    public Format formatOrAsIs() {
        return format == null ? Format.asIs : format;
    }
}

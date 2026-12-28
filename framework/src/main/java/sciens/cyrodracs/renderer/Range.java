package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * Two values by path and one format (renderables.md RN2.1, RN2.7):
 * {@code price … maxPrice} reads {@code € 12,00–20,00} (the currency once).
 * With only the first value it shows the first alone, or with the open-end
 * word ({@code € 12,00 or more}, {@code 1950–Now}). The separator replaces the
 * dash ({@code "-"} keeps {@code 1950-Now}, parley P43 A). The open-end word is
 * stored in the source language until T1 (P61 A). A value piece of an
 * {@link OptionalGroup} (RN2.3).
 */
@ConfigKind(value = "Range", fieldName = "children", collection = true)
public class Range extends FormattedPiece {

    /** The second value's path ({@code maxPrice}); the first is {@link #getPath()}. */
    @ConfigProperty(required = true)
    private String toPath;
    /** Between the two values; the dash by default. */
    @ConfigProperty(defaultValue = "\u2013")
    private String separator;
    /** Shown for a missing second value ({@code Now}); none: the first value alone. */
    @ConfigProperty
    private String openEndWord;

    public String getToPath() { return toPath; }
    public void setToPath(String toPath) { this.toPath = toPath; }

    public String getSeparator() { return separator; }
    public void setSeparator(String separator) { this.separator = separator; }

    public String getOpenEndWord() { return openEndWord; }
    public void setOpenEndWord(String openEndWord) { this.openEndWord = openEndWord; }
}

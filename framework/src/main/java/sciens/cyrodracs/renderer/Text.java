package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.format.Format;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translatable words with values from paths (renderables.md RN2.1):
 * {@code "surface {index}"}, {@code "from {price:money}"},
 * {@code "{startTime:time:HH:mm}"}. Every placeholder takes a format like a
 * Field: {@code {path}}, {@code {path:format}} or {@code {path:format:pattern}}
 * (the pattern is the rest up to the closing brace, colons included). Braces
 * that do not form a placeholder stay words. The words are stored in the
 * source language until T1 (parley P61 A).
 *
 * <p>A Text with placeholders is a value piece of an {@link OptionalGroup}; a
 * Text without placeholders is not (RN2.3).
 */
@ConfigKind(value = "Text", fieldName = "children", collection = true)
public class Text extends AbstractPiece implements IRolePiece {

    private static final Pattern PLACEHOLDER =
            Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_.]*)(?::([A-Za-z]+)(?::([^{}]+))?)?}");

    @ConfigProperty(required = true)
    private String words;

    /** The text role (RN14.7; phase R2B); none: the slot's default. Described only with the step 2 kinds. */
    @ConfigProperty(requires = GroupTitle.class)
    private TextRole role;

    public String getWords() { return words; }
    public void setWords(String words) { this.words = words; }

    /** A part of the words: plain words or a placeholder. */
    public sealed interface Part permits Words, Placeholder {}

    /** Plain words between placeholders. */
    public record Words(String text) implements Part {}

    /**
     * A placeholder: the path, the format as written (null: {@code asIs}) and
     * the pattern (or null).
     */
    public record Placeholder(String path, String formatName, String pattern) implements Part {

        /** The format; {@code asIs} without a name; null for a name that is not a {@link Format}. */
        public Format format() {
            if (formatName == null) return Format.asIs;
            return Arrays.stream(Format.values()).filter(f -> f.name().equals(formatName)).findFirst().orElse(null);
        }
    }

    /** The words split into plain words and placeholders, in order (empty for no words). */
    public List<Part> parts() {
        return parse(words);
    }

    /** The placeholders of the words, in order. */
    public List<Placeholder> placeholders() {
        return parts().stream().filter(p -> p instanceof Placeholder).map(p -> (Placeholder) p).toList();
    }

    /** {@link #parts()} of any text. */
    public static List<Part> parse(String text) {
        List<Part> parts = new ArrayList<>();
        if (text == null) return parts;
        Matcher m = PLACEHOLDER.matcher(text);
        int at = 0;
        while (m.find()) {
            if (m.start() > at) parts.add(new Words(text.substring(at, m.start())));
            parts.add(new Placeholder(m.group(1), m.group(2), m.group(3)));
            at = m.end();
        }
        if (at < text.length()) parts.add(new Words(text.substring(at)));
        return parts;
    }

    @Override
    public TextRole getRole() { return role; }
    public void setRole(TextRole role) { this.role = role; }
}

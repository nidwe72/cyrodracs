package sciens.cyrodracs.renderer;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The URL check of an {@link Image} (renderables.md RN14.6, duck 13; phase
 * R2B): on the server, before a URL goes into the Filled JSON. Allowed are
 * {@code https://host/…} and relative paths of the app's own server
 * ({@code /files/a.png}, {@code files/a.png}); refused is every other form:
 * {@code http:}, {@code data:}, {@code javascript:}, any other scheme, a
 * protocol-relative {@code //host}, and forms a browser would turn into one of
 * these (a backslash, which browsers read as a slash; blanks or control
 * characters, which browsers strip from a scheme). The risk is tracking (an
 * edited URL makes every reader's browser call that host), not the server.
 */
public final class ImageUrls {

    private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.\\-]*:");
    private static final Pattern HTTPS = Pattern.compile("^https://[^/?#@\\s]+([/?#].*)?$", Pattern.CASE_INSENSITIVE);

    private ImageUrls() {}

    /** The outcome: the URL to send, or null with the reason it was refused (or null for no value). */
    public record Checked(String url, String refused) {
        public boolean empty() { return url == null && refused == null; }
    }

    /** Checks a source value: blank or NULL is empty; else the URL or the reason for refusing it. */
    public static Checked check(Object value) {
        if (value == null) return new Checked(null, null);
        String s = value.toString();
        if (s.isBlank()) return new Checked(null, null);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7f || Character.isWhitespace(c) || Character.isISOControl(c)) {
                return new Checked(null, "it holds blanks or control characters");
            }
            if (c == '\\') return new Checked(null, "it holds a backslash (a browser reads it as a slash)");
        }
        if (s.startsWith("//")) return new Checked(null, "a protocol-relative URL (//host) names another host");
        if (SCHEME.matcher(s).find()) {
            String scheme = s.substring(0, s.indexOf(':')).toLowerCase(Locale.ROOT);
            if (!scheme.equals("https")) return new Checked(null, "the scheme '" + scheme + ":' is not allowed (https only)");
            if (!HTTPS.matcher(s).matches()) return new Checked(null, "not a well-formed https URL");
            return new Checked(s, null);
        }
        // relative: no scheme; a colon before the first slash would read as a scheme in some browsers
        int colon = s.indexOf(':');
        int slash = s.indexOf('/');
        if (colon >= 0 && (slash < 0 || colon < slash)) return new Checked(null, "a colon before the first slash");
        return new Checked(s, null);
    }
}

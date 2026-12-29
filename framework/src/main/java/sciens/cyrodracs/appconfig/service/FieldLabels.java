package sciens.cyrodracs.appconfig.service;

/**
 * The label a new Input gets from the field it is bound to (formDesigner.md
 * DS4.1, DS4.5; parley FD31 B; phase D1a): the last segment of the binding,
 * its words split at capitals and digits, the first word with a capital,
 * the others in small letters: {@code foundedYear} becomes "Founded year",
 * {@code partOf} "Part of", {@code contact.email} "Email".
 */
public final class FieldLabels {

    private FieldLabels() {}

    /** The label for binding {@code path}; null for an empty path. */
    public static String fromFieldName(String path) {
        if (path == null || path.isBlank()) return null;
        String name = path.substring(path.lastIndexOf('.') + 1).trim();
        if (name.isEmpty()) return null;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '_' || c == '-') {
                if (out.length() > 0 && out.charAt(out.length() - 1) != ' ') out.append(' ');
                continue;
            }
            boolean boundary = i > 0 && out.length() > 0 && out.charAt(out.length() - 1) != ' '
                    && ((Character.isUpperCase(c) && !Character.isUpperCase(name.charAt(i - 1)))
                        || (Character.isDigit(c) && !Character.isDigit(name.charAt(i - 1))));
            if (boundary) out.append(' ');
            out.append(out.length() == 0 ? Character.toUpperCase(c)
                    : (Character.isUpperCase(c) && isAcronym(name, i) ? c : Character.toLowerCase(c)));
        }
        return out.toString().trim();
    }

    /** True inside a run of capitals ({@code vatID}): such words keep their capitals. */
    private static boolean isAcronym(String name, int i) {
        boolean prev = i > 0 && Character.isUpperCase(name.charAt(i - 1));
        boolean next = i + 1 < name.length() && Character.isUpperCase(name.charAt(i + 1));
        return prev || next;
    }
}

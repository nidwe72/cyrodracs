package sciens.cyrodracs.renderer;

/**
 * A reverse path (renderables.md RN2.4, F2 B, P3 A; phase 1b-4): the children
 * of a record, written as the child's entity class and its link field,
 * {@code Address.contact} read backwards: "the addresses whose contact is this
 * record". Neither app maps collections; children point to their parent with a
 * {@code @ManyToOne}, and the framework finds the link by itself. Where an
 * entity has two links to the same parent (Employment: employee and employer)
 * the field says which one.
 *
 * <p>A path is a reverse path when it has exactly two parts and the first one
 * starts with a capital letter (a class name); a property never does. A
 * reverse path gives a list: in an {@link Each} its items, in the path form of
 * a visibility rule "has items" (RN3.2). The children are loaded for all
 * records of a page by the collect phase ({@link RenderCollector}, RN6.4), one
 * query per reverse path and chunk, and read while filling from
 * {@link RelatedChildren}; filling runs no query.
 *
 * @param type  the child's entity class name ({@code Address}, {@code Contact2Tag})
 * @param field the child's link field to the parent ({@code contact})
 */
public record ReversePath(String type, String field) {

    /** The reverse path written in a path, or null when the path is an ordinary (forward) path. */
    public static ReversePath parse(String path) {
        if (path == null) return null;
        int dot = path.indexOf('.');
        if (dot <= 0 || dot == path.length() - 1 || path.indexOf('.', dot + 1) >= 0) return null;
        if (!Character.isUpperCase(path.charAt(0))) return null;
        String field = path.substring(dot + 1);
        if (!Character.isJavaIdentifierStart(field.charAt(0))) return null;
        return new ReversePath(path.substring(0, dot), field);
    }

    /** True when the path is a reverse path. */
    public static boolean isReverse(String path) {
        return parse(path) != null;
    }

    @Override
    public String toString() {
        return type + "." + field;
    }
}

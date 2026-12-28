package sciens.cyrodracs.renderer;

/**
 * The text role of a word piece (renderables.md RN14.7, parley P82 A; phase
 * R2B): the property {@code role} of Text, Field, Range and Literal (type
 * codes {@code TextRole}, {@code FieldRole}, {@code RangeRole},
 * {@code LiteralRole}). No row means the slot's default: the title slots
 * (GroupTitle, AlertTitle) give {@link #title}, every other place
 * {@link #body}. Precedence piece › slot › body (duck 14).
 *
 * <p>The browser maps the roles to the library's type tokens: body is the
 * place's own style, caption the small size in the secondary text colour,
 * title the title size in the strong text colour (one line in a 44 px row).
 * A run with roles other than body is sent as a {@code run} node with spans
 * (P84 A, RN8); plain text ignores roles.
 */
public enum TextRole {
    title, body, caption
}

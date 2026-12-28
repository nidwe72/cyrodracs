package sciens.cyrodracs.renderer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a render call gives (renderables.md RN7.2, RN8): the filled tree and
 * the plain string flattened from it (P55 A), for the context it was rendered
 * in.
 *
 * <p>Transport ({@link #toTransportJson()}): the plain string always; the
 * filled tree only when it is more than text (R16 B):
 * <pre>
 * {"plain": "Jazz Nights · 2026"}
 * {"plain": "…", "filled": {"v": 1, "kind": "EntityRenderer", …}}
 * </pre>
 * No {@code filled} means: draw the plain string. In step 1a every tree is
 * one text run at most (there are no blocks yet), so only {@code plain}
 * travels.
 */
public record RenderResult(String plain, Filled filled, RenderContext context) {

    /** The filled tree's JSON when it is more than text, else null (R16 B). */
    public Map<String, Object> filledForTransport() {
        return filled == null || filled.isOnlyText() ? null : filled.toJson();
    }

    /** The plain string and, when it is more than text, the filled tree (R16 B). */
    public Map<String, Object> toTransportJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plain", plain);
        Map<String, Object> tree = filledForTransport();
        if (tree != null) out.put("filled", tree);
        return out;
    }
}

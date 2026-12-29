package sciens.cyrodracs.renderer;

import java.util.Map;

/**
 * One record drawn by a renderer, as the render query sends it
 * (renderables.md RN8; phase 1b-7; GraphQL type {@code RenderedRecord}):
 * the plain string always, the filled tree ({@code v} 1) when it is more
 * than text (R16 B), or always with the trace on.
 *
 * @param renderer the renderer's code
 * @param recordId the record's id
 * @param context  the context it was drawn in
 * @param plain    the plain string (RN7.2)
 * @param filled   the filled tree's JSON, or null (draw the plain string)
 * @param trace    true when every part of {@code filled} names its pieces ({@code pieces})
 */
public record RenderedRecord(String renderer, Long recordId, RenderContext context, String plain,
                             Map<String, Object> filled, Boolean trace) {

    /** The record from a render result: the tree by the transport rule, or always with the trace. */
    static RenderedRecord of(String renderer, Long recordId, RenderResult result, boolean trace) {
        Map<String, Object> filled = trace
                ? (result.filled() == null ? null : result.filled().toJson())
                : result.filledForTransport();
        return new RenderedRecord(renderer, recordId, result.context(), result.plain(), filled, trace);
    }
}

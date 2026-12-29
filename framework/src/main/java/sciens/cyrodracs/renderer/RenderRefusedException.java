package sciens.cyrodracs.renderer;

/**
 * A render query the server does not answer (phase 1b-7): an unknown
 * renderer, a renderer without entity type or with an entity type the
 * application does not have. Sent to the client as a readable BAD_REQUEST
 * error ({@code ConfigChangeExceptionResolver}).
 */
public class RenderRefusedException extends IllegalArgumentException {

    public RenderRefusedException(String message) {
        super(message);
    }
}

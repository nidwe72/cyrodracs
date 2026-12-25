package sciens.cyrodracs.appconfig.service;

/**
 * A list asked by name that the server does not answer
 * (`widgetLibrary.md` WG5.2): an unknown provider or renderer, a renderer
 * that does not fit the provider, an unknown {@code cy:} list, a bad page.
 * Sent to the client as a BAD_REQUEST error naming the problem.
 */
public class ProviderListRefusedException extends IllegalArgumentException {
    public ProviderListRefusedException(String message) {
        super(message);
    }
}

package sciens.cyrodracs.appconfig.service;

import java.util.Map;

/**
 * What an editor sends with a configuration change (renderables.md RN7.3,
 * formDesigner.md DS5.3–DS5.5, DS5.8; phase 1b-6, the GraphQL input
 * {@code ConfigEditInput}):
 *
 * @param session the editor session, an id the browser makes when the
 *                configuration editor opens (DS5.8); the session copy and
 *                the undo log belong to it
 * @param version the configuration version the change was made on
 *                ({@code AppConfigStore.getVersion}); an older one is
 *                refused (FD25 A); null: not checked
 * @param step    the step's name for the undo log ("move city up"); null:
 *                the operation's own name
 */
public record ConfigEdit(String session, String version, String step) {

    /** The edit of a GraphQL input map; null when there is none or it has no session. */
    public static ConfigEdit of(Map<String, Object> input) {
        if (input == null) return null;
        Object session = input.get("session");
        if (!(session instanceof String s) || s.isBlank()) return null;
        return new ConfigEdit(s, (String) input.get("version"), (String) input.get("step"));
    }

    /** The same edit with {@code step} as its name when it has none. */
    public ConfigEdit named(String fallback) {
        return step != null && !step.isBlank() ? this : new ConfigEdit(session, version, fallback);
    }
}

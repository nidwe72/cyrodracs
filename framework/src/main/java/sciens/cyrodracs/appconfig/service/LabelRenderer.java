package sciens.cyrodracs.appconfig.service;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.EntityRenderer;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The one place that turns a record into its label: the Mustache template of
 * an EntityRenderer, run on the record itself (`viewIntegration.md` V6, bug
 * fixes FB1, FB3, FB6). Every label of the framework comes from here: list
 * and table columns, selects and their shown value, column pickers and
 * pending table rows.
 *
 * <ul>
 *   <li>No HTML escaping: the library shows labels only as plain Flutter text,
 *       so {@code &} and {@code '} stay as they are (FB1).</li>
 *   <li>The template runs on the record, so it reads only the paths it names
 *       ({@code {{series.organiser.name}}}): a reference circle no longer
 *       matters (FB3), getters and other no-argument methods
 *       ({@code {{displayName}}}) and {@code {{id}}} work, and a section over
 *       {@code false} is hidden (FB6).</li>
 *   <li>Null (V6.4, BF1b = A): an empty value renders as empty text
 *       ({@code nullValue("")}), also behind an empty reference
 *       ({@code {{partOf.name}}}), so one record with an empty value never
 *       breaks a whole list, table or select. A section over null is empty,
 *       an inverted section shows; a name the record does not have (a typo)
 *       still throws.</li>
 * </ul>
 *
 * Compiled templates are kept by their text (a template edited in the config
 * editor gets a new entry).
 */
@Component
public class LabelRenderer {

    private static final Mustache.Compiler COMPILER = Mustache.compiler().escapeHTML(false).nullValue("");

    private final Map<String, Template> compiled = new ConcurrentHashMap<>();

    /** The compiled template of this text (kept for the next call). */
    public Template compile(String template) {
        return compiled.computeIfAbsent(template, COMPILER::compile);
    }

    /** The compiled template of a renderer; null when it has none. */
    public Template compile(EntityRenderer renderer) {
        if (renderer == null || renderer.getTemplate() == null) return null;
        return compile(renderer.getTemplate());
    }

    /** The label of a record: the template run on the record itself. */
    public String render(String template, Object record) {
        return compile(template).execute(record);
    }
}

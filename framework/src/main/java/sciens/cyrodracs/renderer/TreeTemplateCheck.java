package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.service.LabelRenderer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The old = new comparison of step 1 (renderables.md RN11; phase 1a-6, the
 * core of 1a-7's gate): every record of a renderer's entity type rendered
 * with the old Java engine ({@link LabelRenderer}, the template) and with the
 * new tree ({@link RenderService}, context plain) must give the same text.
 *
 * <p>No database here: the caller hands in the renderers and, per entity
 * type, the records ({@code null} for a type it does not know). A renderer
 * with a template but no tree is listed as such (a new one, or one the
 * converter refused, RN11), one without a template is not compared.
 */
public final class TreeTemplateCheck {

    /** One record whose texts differ (or whose tree threw). */
    public record Difference(String renderer, String record, String template, String tree) {
        @Override
        public String toString() {
            return renderer + " " + record + ": template '" + template + "', tree '" + tree + "'";
        }
    }

    /** The result of a run. */
    public record Report(int renderers, int records, List<String> withoutTree, List<String> unknownTypes,
                         List<Difference> differences) {

        /** No difference (renderers without a tree and unknown types are listed, not failures). */
        public boolean ok() {
            return differences.isEmpty();
        }

        /** One paragraph for a log or an assertion message. */
        public String summary() {
            StringBuilder s = new StringBuilder();
            s.append(renderers).append(" renderers compared over ").append(records).append(" records, ")
                    .append(differences.size()).append(" differences");
            if (!withoutTree.isEmpty()) s.append("; without a tree: ").append(withoutTree);
            if (!unknownTypes.isEmpty()) s.append("; entity type without records source: ").append(unknownTypes);
            differences.stream().limit(50).forEach(d -> s.append("\n  ").append(d));
            if (differences.size() > 50) s.append("\n  ... ").append(differences.size() - 50).append(" more");
            return s.toString();
        }
    }

    private final LabelRenderer labels;
    private final RenderService service;
    private final Locale locale;

    /** A check in the locale de-AT (the tree's asIs words do not depend on it, 1a-3 "Locale"). */
    public TreeTemplateCheck(LabelRenderer labels) {
        this(labels, new RenderService(), Locale.forLanguageTag("de-AT"));
    }

    public TreeTemplateCheck(LabelRenderer labels, RenderService service, Locale locale) {
        this.labels = labels;
        this.service = service;
        this.locale = locale;
    }

    /** Compares every renderer with a template and a tree over the records of its entity type. */
    public Report check(Collection<EntityRenderer> renderers, Function<String, List<?>> recordsOfType) {
        int compared = 0, records = 0;
        List<String> withoutTree = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        List<Difference> differences = new ArrayList<>();
        for (EntityRenderer renderer : renderers) {
            if (renderer.getTemplate() == null) continue;
            if (renderer.getChildren() == null || renderer.getChildren().isEmpty()) {
                withoutTree.add(renderer.getCode());
                continue;
            }
            List<?> list = recordsOfType.apply(renderer.getEntityType());
            if (list == null) {
                unknown.add(renderer.getCode() + " (" + renderer.getEntityType() + ")");
                continue;
            }
            compared++;
            records += list.size();
            differences.addAll(compare(renderer, list));
        }
        return new Report(compared, records, withoutTree, unknown, differences);
    }

    /** The differences of one renderer over the given records. */
    public List<Difference> compare(EntityRenderer renderer, List<?> records) {
        List<Difference> differences = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            Object record = records.get(i);
            String old;
            try {
                old = labels.render(renderer.getTemplate(), record);
            } catch (RuntimeException e) {
                old = "(template threw " + e + ")";
            }
            String now;
            try {
                now = service.render(renderer, record, RenderContext.PLAIN, locale).plain();
            } catch (RuntimeException e) {
                now = "(tree threw " + e + ")";
            }
            if (!old.equals(now)) differences.add(new Difference(renderer.getCode(), name(record, i), old, now));
        }
        return differences;
    }

    private static String name(Object record, int index) {
        try {
            Object id = PathValues.valueAt(record, "id");
            if (id != null) return "id " + id;
        } catch (RuntimeException e) {
            // a record without id: its index
        }
        return "#" + index;
    }
}

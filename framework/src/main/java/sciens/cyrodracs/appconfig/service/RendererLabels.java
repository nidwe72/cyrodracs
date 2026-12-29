package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Field;
import sciens.cyrodracs.renderer.Group;
import sciens.cyrodracs.renderer.Alert;
import sciens.cyrodracs.renderer.DisplayPiece;
import sciens.cyrodracs.renderer.IPiece;
import sciens.cyrodracs.renderer.JpaRecordLoader;
import sciens.cyrodracs.renderer.OptionalGroup;
import sciens.cyrodracs.renderer.Range;
import sciens.cyrodracs.renderer.RenderContext;
import sciens.cyrodracs.renderer.RenderResult;
import sciens.cyrodracs.renderer.RenderService;
import sciens.cyrodracs.renderer.Text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The one place that turns records into their labels by a renderer since the
 * switch (renderables.md RN11, phase 1b-8): every list cell, table cell,
 * select, picker and pending row asks here. A renderer with a tree is drawn
 * by its tree ({@link RenderService}, the bean with the live configuration's
 * renderers and expressions; many records in one call with the collect phase
 * through {@link JpaRecordLoader}, RN6.4); a renderer without a tree (a new
 * one made with only a template, RN11: "the gate lists renderers without a
 * tree") still by its template ({@link LabelRenderer}), so nothing a user
 * configured stops showing.
 *
 * <p>The trees are the loaded configuration snapshot's renderers: built once
 * per snapshot by the loader and renewed with it ({@code AppConfigChangeService},
 * RN11 "compiled trees are cached per renderer"); what is computed from a tree
 * (its sort fields from the tree paths, RN7.1) is kept per renderer object of
 * the current snapshot and dropped with it.
 *
 * <p>Words are formatted in the JVM's default format locale (no reader
 * locale exists before T1), as everywhere else.
 */
@Component
public class RendererLabels {

    private final RenderService renderService;
    private final LabelRenderer templates;
    private final EntityManager entityManager;
    private final AppConfigStore store;
    private final EntityTypeRegistry entityTypes;

    /** The tree paths per renderer of the snapshot {@link #cachedFor} (RN7.1). */
    private Map<EntityRenderer, List<String>> treePaths = new IdentityHashMap<>();
    private AppConfig cachedFor;

    public RendererLabels(RenderService renderService, LabelRenderer templates, EntityManager entityManager,
                          AppConfigStore store, EntityTypeRegistry entityTypes) {
        this.entityTypes = entityTypes;
        this.renderService = renderService;
        this.templates = templates;
        this.entityManager = entityManager;
        this.store = store;
    }

    /** True when the renderer can draw a record: it has a tree or a template. */
    public static boolean canDraw(EntityRenderer renderer) {
        return renderer != null && (renderer.isHasTree()
                || (renderer.getTemplate() != null && !renderer.getTemplate().isEmpty()));
    }

    /**
     * Draws every record with the renderer in {@code context}: by its tree
     * when it has one, else by its template (the result then has no filled
     * tree). A null record gives a null result; a renderer that cannot draw
     * ({@link #canDraw}) gives null results.
     *
     * @return one result per record, in the records' order
     */
    public List<RenderResult> render(EntityRenderer renderer, List<?> records, RenderContext context) {
        List<RenderResult> out = new ArrayList<>(Collections.nCopies(records.size(), (RenderResult) null));
        if (!canDraw(renderer)) return out;
        if (renderer.isHasTree()) {
            List<Object> present = new ArrayList<>();
            for (Object r : records) if (r != null) present.add(r);
            if (present.isEmpty()) return out;
            List<RenderResult> drawn = renderService.renderAll(renderer, present, context, locale(),
                    new JpaRecordLoader(entityManager));
            int k = 0;
            for (int i = 0; i < records.size(); i++) if (records.get(i) != null) out.set(i, drawn.get(k++));
            return out;
        }
        for (int i = 0; i < records.size(); i++) {
            Object r = records.get(i);
            if (r != null) out.set(i, new RenderResult(templates.render(renderer.getTemplate(), r), null, context));
        }
        return out;
    }

    /** The plain strings of {@link #render} (null for a null record). */
    public List<String> plain(EntityRenderer renderer, List<?> records, RenderContext context) {
        List<String> out = new ArrayList<>(records.size());
        for (RenderResult r : render(renderer, records, context)) out.add(r == null ? null : r.plain());
        return out;
    }

    /** The plain string of one record (null for a null record or a renderer that cannot draw). */
    public String plain(EntityRenderer renderer, Object record, RenderContext context) {
        return plain(renderer, Collections.singletonList(record), context).get(0);
    }

    /**
     * The key of a list row (GraphQL {@code viewData} and {@code gridData}
     * items) that holds the filled trees of its renderer cells, by column key
     * (renderables.md RN7.1, RN8, O6 A, phase 1b-8): {@code {"@filled":
     * {"kind": {"v": 1, "kind": "EntityRenderer", …}}}}. Only cells whose
     * tree is more than text are in it (R16 B), and a row without such a cell
     * has no such key, so a list of text-only renderers travels exactly as
     * before. The cell itself keeps the plain string under its column key.
     */
    public static final String FILLED_KEY = "@filled";

    /**
     * Fills the renderer columns of list rows (entity lists and form tables,
     * renderables.md RN7.1; phase 1b-8): per column with a renderer that can
     * draw, the column's value of every row is drawn in context cell, all rows
     * of a column in one render call (the collect phase once per column). A
     * value that is a record is drawn by the renderer, as before by its
     * template; a value that is no record (a text, an enum, a number) draws
     * <b>the row itself</b> when the renderer's entity type is the row's
     * (R13 C: the column keeps its key, so sorting and filtering go on using
     * the raw value), else stays as it is. The cell gets the plain string;
     * a tree that is more than text goes into {@link #FILLED_KEY}.
     *
     * @param entities the rows' records, in the order of {@code rows}
     * @param rows     the rows as built so far (the columns' raw values set)
     */
    public void fillRendererColumns(List<?> entities, List<Map<String, Object>> rows, List<TableColumn> columns,
                                    Map<String, EntityRenderer> renderers, ColumnRenderer values) {
        if (columns == null || renderers == null) return;
        for (TableColumn col : columns) {
            EntityRenderer renderer = col.getEntityRendererRef() == null ? null
                    : renderers.get(col.getEntityRendererRef());
            if (!canDraw(renderer)) continue;
            Class<?> rendererType = renderer.getEntityType() != null && entityTypes.contains(renderer.getEntityType())
                    ? entityTypes.classOf(renderer.getEntityType()) : null;
            List<Object> records = new ArrayList<>(entities.size());
            for (Object entity : entities) {
                Object value = values.resolveValue(entity, col.getKey());
                if (value != null && values.isJpaEntity(value.getClass())) records.add(value);
                else if (value != null && rendererType != null && rendererType.isInstance(entity)) records.add(entity);
                else records.add(null);
            }
            List<RenderResult> drawn = render(renderer, records, RenderContext.CELL);
            for (int i = 0; i < rows.size(); i++) {
                RenderResult r = drawn.get(i);
                if (r == null) continue;
                Map<String, Object> row = rows.get(i);
                row.put(col.getKey(), r.plain());
                Map<String, Object> tree = r.filledForTransport();
                if (tree != null) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> filled = (Map<String, Object>) row.computeIfAbsent(FILLED_KEY,
                            k -> new java.util.LinkedHashMap<String, Object>());
                    filled.put(col.getKey(), tree);
                }
            }
        }
    }

    /**
     * The value paths a renderer's tree shows, in tree order (RN7.1, the
     * fallback of sorting by a renderer column): the paths of its Field and
     * Range pieces (Range: path, then toPath) and the placeholders of its
     * Texts and display leaves, through optional groups, boxes and the slots
     * of groups and alerts; a path once. Refs, Eaches and Java pieces add
     * none (a tree with them needs explicit sort fields). Kept per renderer
     * of the current snapshot.
     */
    public List<String> treePaths(EntityRenderer renderer) {
        AppConfig config = store == null ? null : store.getAppConfig();
        synchronized (this) {
            if (config != cachedFor) {
                treePaths = new IdentityHashMap<>();
                cachedFor = config;
            }
            List<String> cached = treePaths.get(renderer);
            if (cached != null) return cached;
        }
        List<String> out = pathsOf(renderer);
        synchronized (this) {
            if (config == cachedFor) treePaths.put(renderer, out);
        }
        return out;
    }

    /** The tree paths of {@link #treePaths}, computed without the cache. */
    public static List<String> pathsOf(EntityRenderer renderer) {
        Set<String> paths = new LinkedHashSet<>();
        collectPaths(renderer.getChildren(), paths);
        return List.copyOf(paths);
    }

    /** The tree paths as ascending sort fields (RN7.1). */
    public List<SortField> treeSortFields(EntityRenderer renderer) {
        List<SortField> out = new ArrayList<>();
        for (String p : treePaths(renderer)) {
            SortField f = new SortField();
            f.setField(p);
            f.setDirection(SortDirection.ASC);
            out.add(f);
        }
        return out;
    }

    static void collectPaths(List<? extends IPiece> pieces, Set<String> out) {
        if (pieces == null) return;
        for (IPiece piece : pieces) collectPaths(piece, out);
    }

    private static void collectPaths(IPiece piece, Set<String> out) {
        if (piece instanceof Range r) {
            add(out, r.getPath());
            add(out, r.getToPath());
        } else if (piece instanceof Field f) {
            add(out, f.getPath());
        } else if (piece instanceof Text t) {
            t.placeholders().forEach(p -> add(out, p.path()));
        } else if (piece instanceof DisplayPiece d) {
            add(out, d.getPath());
            if (d.getWords() != null) {
                for (Text.Part part : Text.parse(d.getWords())) {
                    if (part instanceof Text.Placeholder p) add(out, p.path());
                }
            }
        } else if (piece instanceof OptionalGroup g) {
            collectPaths(g.getChildren(), out);
        } else if (piece instanceof Box b) {
            collectPaths(b.getChildren(), out);
        } else if (piece instanceof Group g) {
            if (g.getTitle() != null) collectPaths(g.getTitle().getChildren(), out);
            if (g.getContent() != null) collectPaths(g.getContent().getChildren(), out);
        } else if (piece instanceof Alert a) {
            if (a.getTitle() != null) collectPaths(a.getTitle().getChildren(), out);
            if (a.getContent() != null) collectPaths(a.getContent().getChildren(), out);
        }
    }

    private static void add(Set<String> out, String path) {
        if (path != null && !path.isBlank()) out.add(path.trim());
    }

    private static Locale locale() {
        return Locale.getDefault(Locale.Category.FORMAT);
    }
}

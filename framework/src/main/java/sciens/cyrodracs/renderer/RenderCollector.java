package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The collect phase of rendering many records (renderables.md RN6.4, parley
 * P2 A; phase 1b-3): before any record is filled, walk the renderer tree once
 * per record and gather every related record that the tree will read and
 * that is not in memory yet: the targets of {@link Ref}s (and the trees of
 * their target renderers, up to {@link RenderService#MAX_REF_DEPTH}), and the
 * references on the way of dotted paths ({@code series.organiser.name}) of
 * Fields, Ranges, Text placeholders, display leaves and visibility rules.
 * They are handed to the {@link RecordLoader} in one batch per round, which
 * loads them by entity type and ids (one query per type and chunk). Rounds
 * repeat while a round finds new records (a Ref target's own references),
 * so filling afterwards runs no query.
 *
 * <p><b>What it does in this codebase.</b> Lists load full entities
 * ({@code FilterExecutor}: {@code select(root)} with paging, in a read-only
 * transaction), and every {@code @ManyToOne} of both apps is eager (JPA's
 * default); so the records a list hands over already carry their references,
 * and the collect phase finds nothing to load: its cost is one walk in
 * memory. It loads where something is <i>not</i> loaded: a reference mapped
 * {@code fetch = LAZY} (an uninitialised Hibernate proxy), records given as
 * references ({@code getReference}), or a Ref chain that reaches beyond what
 * the page query fetched. Then it replaces the per-row proxy loads of the
 * fill phase by one query per type.
 *
 * <p><b>Reverse paths</b> (phase 1b-4, RN2.4): an {@link Each} on a reverse
 * path ({@code Contact2Tag.contact}) and a visibility rule whose path is one
 * ("has addresses", RN3.2) need the children of every record. The walk
 * gathers the parents per reverse path; the loader fetches their children in
 * one query per reverse path and chunk ({@code where c.contact.id in
 * (:ids)}), grouped by parent into {@link #children()}, which the fill phase
 * reads. The next round walks the children with the item renderer (their own
 * references, nested Each), so an Each inside an item is collected too. A
 * list path (an entity that maps a collection) is followed in memory; an
 * unloaded collection is handed to the loader like an unloaded reference.
 *
 * <p>{@link RenderService#renderAll} runs it before filling; every place
 * that draws renderers reaches it that way since phase 1b-8 (through
 * {@code RendererLabels} and {@code RenderQueryService}), inside the same
 * transaction as the page query.
 */
public final class RenderCollector {

    /** At most this many load rounds (each Ref level and each path segment may need one). */
    static final int MAX_ROUNDS = 4 * RenderService.MAX_REF_DEPTH + 8;

    /**
     * Loads related records for the collect phase. The backend's is
     * {@link JpaRecordLoader}; records that are all in memory use
     * {@link #IN_MEMORY}.
     */
    public interface RecordLoader {

        /** True when the record's values are in memory (not an uninitialised proxy). */
        boolean isLoaded(Object record);

        /**
         * Loads the given records (not loaded yet), batched by entity type
         * and ids; afterwards {@link #isLoaded} is true for each that exists.
         *
         * @return the number of queries it ran
         */
        int load(Collection<?> records);

        /**
         * Loads the children of a reverse path for the given parents (all
         * loaded records of one entity type), batched (phase 1b-4): every
         * parent is marked collected in {@code into} ({@link
         * RelatedChildren#ensure}), and each child is added under its parent,
         * in id order.
         *
         * <p>The default knows no children: every parent gets an empty list
         * (records built in memory have no stored children).
         *
         * @return the number of queries it ran
         */
        default int loadChildren(ReversePath path, Collection<?> parents, RelatedChildren into) {
            for (Object parent : parents) into.ensure(path, parent);
            return 0;
        }

        /** Every record is in memory; nothing is loaded, and reverse paths have no children. */
        RecordLoader IN_MEMORY = new RecordLoader() {
            @Override public boolean isLoaded(Object record) { return true; }
            @Override public int load(Collection<?> records) { return 0; }
        };

        /**
         * Every record is in memory, and the children of reverse paths are
         * found in {@code pool}: the records whose class is the path's type and
         * whose link field holds the parent (one "query" per call). For tests
         * and previews on records built in memory.
         */
        static RecordLoader inMemory(Collection<?> pool) {
            List<Object> records = List.copyOf(pool);
            return new RecordLoader() {
                @Override public boolean isLoaded(Object record) { return true; }
                @Override public int load(Collection<?> rs) { return 0; }
                @Override public int loadChildren(ReversePath path, Collection<?> parents, RelatedChildren into) {
                    java.util.Map<String, Object> byKey = new java.util.HashMap<>();
                    for (Object parent : parents) {
                        into.ensure(path, parent);
                        byKey.put(RecordKeys.keyOf(parent), parent);
                    }
                    for (Object candidate : records) {
                        if (candidate == null || !RecordKeys.entityName(candidate.getClass()).equals(path.type())) {
                            continue;
                        }
                        Object link;
                        try {
                            link = PathValues.valueAt(candidate, path.field());
                        } catch (RuntimeException e) {
                            continue;
                        }
                        Object parent = link == null ? null : byKey.get(RecordKeys.keyOf(link));
                        if (parent != null) into.add(path, parent, candidate);
                    }
                    return 1;
                }
            };
        }
    }

    /**
     * What a collect call did: the load rounds, the records it handed to the
     * loader (unloaded references and the parents of reverse paths), the
     * queries the loader reported, and the children of reverse paths it
     * holds afterwards.
     */
    public record Stats(int rounds, int records, int queries, int children) {}

    private final Function<String, EntityRenderer> renderers;
    private final RecordLoader loader;
    private final RelatedChildren children = new RelatedChildren();
    private final InjectableRuns runs;

    /**
     * @param renderers the lookup of Ref targets by code (as given to the
     *                  render service); null: Refs are not followed
     * @param loader    the record loader
     */
    public RenderCollector(Function<String, EntityRenderer> renderers, RecordLoader loader) {
        this(renderers, loader, null);
    }

    /**
     * A collector that also runs the call's Java pieces (phase 1b-5, RN6.4)
     * once the configured tree's needs are loaded, so the Refs and Each they
     * return are collected in further rounds.
     */
    RenderCollector(Function<String, EntityRenderer> renderers, RecordLoader loader, InjectableRuns runs) {
        this.renderers = renderers;
        this.loader = loader == null ? RecordLoader.IN_MEMORY : loader;
        this.runs = runs;
    }

    /** The children of reverse paths collected so far, for the fill phase ({@link RenderService#render(EntityRenderer, Object, RenderContext, java.util.Locale, RelatedChildren)}). */
    public RelatedChildren children() {
        return children;
    }

    /**
     * What one walk over all records still needs: unloaded records, parents
     * per reverse path, and Java pieces met that have not run yet (phase 1b-5).
     */
    private static final class Needs {
        final Set<Object> missing = identitySet();
        final Map<ReversePath, Map<String, Object>> parents = new LinkedHashMap<>();
        final List<Pending> pending = new ArrayList<>();
    }

    /** A Java piece to run for a record of a row, with the renderer it stands in. */
    private record Pending(Injectable node, EntityRenderer renderer, Object record, Object row) {}

    /** Collects for one renderer and many records (one list column, one page). */
    public Stats collect(EntityRenderer renderer, Collection<?> records) {
        int rounds = 0;
        int handed = 0;
        int queries = 0;
        int javaRounds = 0;
        Set<Object> asked = identitySet();
        while (rounds < MAX_ROUNDS) {
            Needs needs = new Needs();
            for (Object record : records) {
                if (record == null) continue;
                if (!loader.isLoaded(record)) {
                    needs.missing.add(record);
                } else {
                    walk(renderer, record, 0, Set.of(RenderService.visitKey(renderer, record)), needs, record);
                }
            }
            needs.missing.removeAll(asked);
            if (needs.missing.isEmpty() && needs.parents.isEmpty()) {
                // everything the tree reads is loaded: now the Java pieces met run (on copies made after this
                // round, RN6.2), and what they return is walked in the next round (RN6.4)
                if (runs == null || needs.pending.isEmpty() || javaRounds >= MAX_ROUNDS) break;
                for (Pending p : needs.pending) runPending(p);
                javaRounds++;
                continue;
            }
            if (runs != null) runs.copiesStale();
            if (!needs.missing.isEmpty()) {
                asked.addAll(needs.missing);
                queries += loader.load(needs.missing);
                handed += needs.missing.size();
            }
            for (Map.Entry<ReversePath, Map<String, Object>> e : needs.parents.entrySet()) {
                Collection<Object> parents = e.getValue().values();
                queries += loader.loadChildren(e.getKey(), parents, children);
                // a loader that forgets a parent must not make the walk ask again
                for (Object parent : parents) children.ensure(e.getKey(), parent);
                handed += parents.size();
            }
            rounds++;
        }
        return new Stats(rounds, handed, queries, children.size());
    }

    private static Set<Object> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * Runs a Java piece met by the walk, unless its rule hides it (a hidden
     * Injectable does not run, RN2.9) or the rule cannot be read here (the
     * fill phase then shows what it does there).
     */
    private void runPending(Pending p) {
        if (runs.known(p.node(), p.record()) != null || runs.isSkipped(p.node(), p.record())) return;
        VisibilityRule rule = p.node().getVisibilityRule();
        try {
            if (rule != null && !shown(rule, p)) {
                runs.skip(p.node(), p.record());
                return;
            }
        } catch (RuntimeException e) {
            runs.skip(p.node(), p.record());
            return;
        }
        runs.pieces(p.node(), p.renderer(), p.record(), p.row());
    }

    private boolean shown(VisibilityRule rule, Pending p) {
        switch (rule.way()) {
            case PATH:
                return RenderService.pathRuleHolds(rule, p.record(), children);
            case EXPRESSION:
                InjectableRuns.Outcome o = runs.rule(rule, p.renderer(), p.node(), p.record(), p.row());
                if (!o.ok()) throw new IllegalStateException(o.message());
                return o.holds();
            default:
                return true;
        }
    }

    private void walk(EntityRenderer renderer, Object record, int depth, Set<String> visited, Needs needs,
                      Object row) {
        pieces(renderer, renderer.getChildren(), record, depth, visited, needs, row);
    }

    private void pieces(EntityRenderer renderer, List<? extends IPiece> pieces, Object record, int depth,
                        Set<String> visited, Needs needs, Object row) {
        if (pieces == null) return;
        for (IPiece piece : pieces) piece(renderer, piece, record, depth, visited, needs, row);
    }

    /** The parent needs the children of this reverse path, unless they are collected already. */
    private void want(ReversePath path, Object parent, Needs needs) {
        if (children.has(path, parent)) return;
        needs.parents.computeIfAbsent(path, p -> new LinkedHashMap<>()).putIfAbsent(RecordKeys.keyOf(parent), parent);
    }

    private void piece(EntityRenderer renderer, IPiece piece, Object record, int depth, Set<String> visited,
                       Needs needs, Object row) {
        Set<Object> missing = needs.missing;
        if (piece instanceof AbstractPiece a && a.getVisibilityRule() != null) {
            ReversePath reverse = ReversePath.parse(a.getVisibilityRule().getPath());
            if (reverse != null) want(reverse, record, needs);
            else reach(record, a.getVisibilityRule().getPath(), false, missing);
        }
        if (piece instanceof Injectable injectable) {
            // a Java piece (phase 1b-5): what it returned is walked like configured pieces in its place
            if (runs == null) return;
            InjectableRuns.Outcome o = runs.known(injectable, record);
            if (o == null) {
                if (!runs.isSkipped(injectable, record)) needs.pending.add(new Pending(injectable, renderer, record, row));
            } else if (o.ok()) {
                pieces(renderer, o.pieces(), record, depth, visited, needs, row);
            }
        } else if (piece instanceof Ref ref) {
            Object target = reach(record, ref.getPath(), true, missing);
            if (target == null || renderers == null || ref.getRenderer() == null) return;
            EntityRenderer next = renderers.apply(ref.getRenderer());
            follow(next, target, depth, visited, needs, row);
        } else if (piece instanceof Each each) {
            if (each.getEmpty() != null) pieces(renderer, each.getEmpty().getChildren(), record, depth, visited, needs, row);
            EntityRenderer next = renderers == null || each.getRenderer() == null
                    ? null : renderers.apply(each.getRenderer());
            ReversePath reverse = ReversePath.parse(each.getPath());
            List<?> items;
            if (reverse != null) {
                if (!children.has(reverse, record)) {
                    want(reverse, record, needs);
                    return;
                }
                items = children.get(reverse, record);
            } else {
                Object list = reach(record, each.getPath(), true, missing);
                items = RenderService.asList(list);
            }
            boolean table = each.showAsOrDefault() == EachShowAs.table && each.getColumns() != null
                    && !each.getColumns().isEmpty();
            for (Object item : items) {
                if (item == null) continue;
                if (!loader.isLoaded(item)) missing.add(item);
                else if (table) columns(each, next, item, depth, visited, needs, row);
                else follow(next, item, depth, visited, needs, row);
            }
        } else if (piece instanceof DisplayPiece d) {
            reach(record, d.getPath(), false, missing);
            reach(record, d.getCurrencyPath(), false, missing);
            if (d.getWords() != null) placeholders(record, Text.parse(d.getWords()), missing);
        } else if (piece instanceof Range r) {
            reach(record, r.getPath(), false, missing);
            reach(record, r.getToPath(), false, missing);
            reach(record, r.getCurrencyPath(), false, missing);
        } else if (piece instanceof FormattedPiece f) {
            reach(record, f.getPath(), false, missing);
            reach(record, f.getCurrencyPath(), false, missing);
        } else if (piece instanceof Text t) {
            placeholders(record, t.parts(), missing);
        } else if (piece instanceof OptionalGroup g) {
            pieces(renderer, g.getChildren(), record, depth, visited, needs, row);
        } else if (piece instanceof Box b) {
            pieces(renderer, b.getChildren(), record, depth, visited, needs, row);
        } else if (piece instanceof IComposite c) {
            // a Group or Alert (phase R2A): its slots' pieces, on the same record
            for (Slot slot : c.slots()) pieces(renderer, slot.getChildren(), record, depth, visited, needs, row);
        }
    }

    /**
     * The cells of an Each's table for one item (phase 3-8): a column with a
     * renderer walks the record at its key (else the item) with that renderer
     * one level deeper; a column without one reaches its key's value.
     */
    private void columns(Each each, EntityRenderer itemRenderer, Object item, int depth, Set<String> visited,
                         Needs needs, Object row) {
        if (itemRenderer == null || depth + 1 > RenderService.MAX_REF_DEPTH) return;
        String key = RenderService.visitKey(itemRenderer, item);
        if (visited.contains(key)) return;
        Set<String> path = new HashSet<>(visited);
        path.add(key);
        Set<String> inner = Set.copyOf(path);
        for (sciens.cyrodracs.appconfig.TableColumn col : each.getColumns()) {
            if (col.getEntityRendererRef() != null && renderers != null) {
                EntityRenderer r = renderers.apply(col.getEntityRendererRef());
                Object value = col.getKey() == null || col.getKey().isBlank() ? null
                        : reach(item, col.getKey(), true, needs.missing);
                Object target = value != null && RecordKeys.idOf(value) != null ? value : item;
                follow(r, target, depth + 1, inner, needs, row);
            } else {
                reach(item, col.getKey(), false, needs.missing);
            }
        }
    }

    /** Walks a Ref's target or an Each's item with its renderer one level deeper, under the cycle guard (RN12). */
    private void follow(EntityRenderer next, Object target, int depth, Set<String> visited, Needs needs, Object row) {
        if (next == null || depth + 1 > RenderService.MAX_REF_DEPTH) return;
        String key = RenderService.visitKey(next, target);
        if (visited.contains(key)) return;
        Set<String> path = new HashSet<>(visited);
        path.add(key);
        walk(next, target, depth + 1, Set.copyOf(path), needs, row);
    }

    private void placeholders(Object record, List<Text.Part> parts, Set<Object> missing) {
        for (Text.Part part : parts) {
            if (part instanceof Text.Placeholder p) reach(record, p.path(), false, missing);
        }
    }

    /**
     * Follows a dotted path from the record. Every reference on the way (and,
     * with {@code toTarget}, the value at the end: a Ref's target) must be
     * loaded; the first one that is not goes into {@code missing}, and the
     * walk stops there until the next round.
     *
     * @return the value at the end when {@code toTarget} and everything is loaded, else null
     */
    private Object reach(Object record, String path, boolean toTarget, Set<Object> missing) {
        if (path == null || path.isEmpty()) return null;
        String[] parts = path.split("\\.", -1);
        int steps = toTarget ? parts.length : parts.length - 1;
        Object value = record;
        for (int i = 0; i < steps; i++) {
            Object next;
            try {
                next = PathValues.valueAt(value, parts[i]);
            } catch (RuntimeException e) {
                return null; // a typo: the fill phase reports it
            }
            if (next == null) return null;
            if (!loader.isLoaded(next)) {
                missing.add(next);
                return null;
            }
            value = next;
        }
        return toTarget ? value : null;
    }
}

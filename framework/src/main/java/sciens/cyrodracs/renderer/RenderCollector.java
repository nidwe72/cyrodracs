package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.EntityRenderer;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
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
 * fill phase by one query per type. The children of reverse paths (Each,
 * 1b-4) join this walk with their own grouped query.
 *
 * <p>Not called by any place yet (RN11: the places switch to trees after
 * step 1b); {@link RenderService#renderAll} runs it before filling, and a
 * list service can call {@link #collect} after its page query, inside the
 * same transaction.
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

        /** Every record is in memory; nothing is loaded. */
        RecordLoader IN_MEMORY = new RecordLoader() {
            @Override public boolean isLoaded(Object record) { return true; }
            @Override public int load(Collection<?> records) { return 0; }
        };
    }

    /**
     * What a collect call did: the load rounds, the records it handed to the
     * loader, and the queries the loader reported.
     */
    public record Stats(int rounds, int records, int queries) {}

    private final Function<String, EntityRenderer> renderers;
    private final RecordLoader loader;

    /**
     * @param renderers the lookup of Ref targets by code (as given to the
     *                  render service); null: Refs are not followed
     * @param loader    the record loader
     */
    public RenderCollector(Function<String, EntityRenderer> renderers, RecordLoader loader) {
        this.renderers = renderers;
        this.loader = loader == null ? RecordLoader.IN_MEMORY : loader;
    }

    /** Collects for one renderer and many records (one list column, one page). */
    public Stats collect(EntityRenderer renderer, Collection<?> records) {
        int rounds = 0;
        int handed = 0;
        int queries = 0;
        Set<Object> asked = identitySet();
        while (rounds < MAX_ROUNDS) {
            Set<Object> missing = identitySet();
            for (Object record : records) {
                if (record == null) continue;
                if (!loader.isLoaded(record)) {
                    missing.add(record);
                } else {
                    walk(renderer, record, 0, Set.of(RenderService.visitKey(renderer, record)), missing);
                }
            }
            missing.removeAll(asked);
            if (missing.isEmpty()) break;
            asked.addAll(missing);
            queries += loader.load(missing);
            handed += missing.size();
            rounds++;
        }
        return new Stats(rounds, handed, queries);
    }

    private static Set<Object> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    private void walk(EntityRenderer renderer, Object record, int depth, Set<String> visited, Set<Object> missing) {
        pieces(renderer.getChildren(), record, depth, visited, missing);
    }

    private void pieces(List<? extends IPiece> pieces, Object record, int depth, Set<String> visited,
                        Set<Object> missing) {
        if (pieces == null) return;
        for (IPiece piece : pieces) piece(piece, record, depth, visited, missing);
    }

    private void piece(IPiece piece, Object record, int depth, Set<String> visited, Set<Object> missing) {
        if (piece instanceof AbstractPiece a && a.getVisibilityRule() != null) {
            reach(record, a.getVisibilityRule().getPath(), false, missing);
        }
        if (piece instanceof Ref ref) {
            Object target = reach(record, ref.getPath(), true, missing);
            if (target == null || renderers == null || ref.getRenderer() == null) return;
            EntityRenderer next = renderers.apply(ref.getRenderer());
            if (next == null || depth + 1 > RenderService.MAX_REF_DEPTH) return;
            String key = RenderService.visitKey(next, target);
            if (visited.contains(key)) return;
            Set<String> path = new HashSet<>(visited);
            path.add(key);
            walk(next, target, depth + 1, Set.copyOf(path), missing);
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
            pieces(g.getChildren(), record, depth, visited, missing);
        } else if (piece instanceof Box b) {
            pieces(b.getChildren(), record, depth, visited, missing);
        }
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

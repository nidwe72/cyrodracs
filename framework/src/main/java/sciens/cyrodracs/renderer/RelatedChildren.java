package sciens.cyrodracs.renderer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The children of reverse paths that the collect phase loaded (renderables.md
 * RN2.4, RN6.4; phase 1b-4): per reverse path and parent record, the child
 * records in the order they were loaded. The fill phase reads them for
 * {@link Each} and for visibility rules on reverse paths; it never queries.
 * A parent that was asked for and has no children has an empty list, which
 * differs from a parent that was never collected ({@link #has}).
 *
 * <p>Parents are keyed by entity class and id, or by object identity for
 * records without an id (records built in memory).
 */
public final class RelatedChildren {

    private final Map<String, List<Object>> byKey = new HashMap<>();

    private static String key(ReversePath path, Object parent) {
        return path + "|" + RecordKeys.keyOf(parent);
    }

    /** True when the children of this parent were collected (possibly none). */
    public boolean has(ReversePath path, Object parent) {
        return byKey.containsKey(key(path, parent));
    }

    /** The collected children of this parent; an empty list when none or not collected. */
    public List<Object> get(ReversePath path, Object parent) {
        List<Object> list = byKey.get(key(path, parent));
        return list == null ? List.of() : list;
    }

    /** Marks the parent as collected (with no children so far). */
    public void ensure(ReversePath path, Object parent) {
        byKey.computeIfAbsent(key(path, parent), k -> new ArrayList<>());
    }

    /** Adds one child of the parent. */
    public void add(ReversePath path, Object parent, Object child) {
        byKey.computeIfAbsent(key(path, parent), k -> new ArrayList<>()).add(child);
    }

    /** The number of collected children over all parents. */
    public int size() {
        return byKey.values().stream().mapToInt(List::size).sum();
    }
}

package sciens.cyrodracs.metamodel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The side map of a loaded tree (metamodel.md MM6): for each loaded node
 * and property, the ids of the rows that hold its values. The config editor
 * and the mutations need them to change one value.
 *
 * <p>Keyed by the node's own row id, not by the loaded object (S0-4): a
 * copy of the object, or the node as JSON (MM8), still finds its ids. A
 * load meets every node row once (the cycle guard), so the key is unique.
 */
public final class NodeIds {

    private final Map<Long, Map<String, List<Long>>> ids = new LinkedHashMap<>();

    void add(Long nodeId, String property, Long rowId) {
        ids.computeIfAbsent(nodeId, n -> new LinkedHashMap<>())
                .computeIfAbsent(property, p -> new ArrayList<>()).add(rowId);
    }

    /** The row id of a single-valued property of the node row {@code nodeId} (the last row when several were stored), or null. */
    public Long of(Long nodeId, String property) {
        List<Long> list = all(nodeId, property);
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    /** The row ids of a property of the node row {@code nodeId}, in load order (one per value of a multi-valued property). */
    public List<Long> all(Long nodeId, String property) {
        return List.copyOf(ids.getOrDefault(nodeId, Map.of()).getOrDefault(property, List.of()));
    }
}

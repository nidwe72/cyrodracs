package sciens.cyrodracs.metamodel;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The side map of a loaded tree (metamodel.md MM6): for each loaded object
 * and property, the ids of the rows that hold its values. The config editor
 * and the mutations need them to change one value.
 */
public final class NodeIds {

    private final Map<Object, Map<String, List<Long>>> ids = new IdentityHashMap<>();

    void add(Object node, String property, Long rowId) {
        ids.computeIfAbsent(node, n -> new LinkedHashMap<>())
                .computeIfAbsent(property, p -> new ArrayList<>()).add(rowId);
    }

    /** The row id of a single-valued property (the last row when several were stored), or null. */
    public Long of(Object node, String property) {
        List<Long> list = all(node, property);
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    /** The row ids of a property, in load order (one per value of a multi-valued property). */
    public List<Long> all(Object node, String property) {
        return List.copyOf(ids.getOrDefault(node, Map.of()).getOrDefault(property, List.of()));
    }
}

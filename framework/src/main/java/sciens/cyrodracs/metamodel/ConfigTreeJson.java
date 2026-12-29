package sciens.cyrodracs.metamodel;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A loaded configuration tree as plain JSON data in the shape of the
 * descriptors (renderables.md RN15.9, RN8; phase 3-3): the transport of a
 * form tree ({@code dataForms.tree}).
 *
 * <p>Every node is an object:
 * <pre>
 * {"v": 1, "kind": "DataForm", "id": 12, "code": "contactForm",
 *  "entity": "CONTACT", "label": "Contact", "ids": {"entity": 13, "label": 14},
 *  "content": {"kind": "FormContent", "id": 1849, "code": "contactForm_content",
 *              "children": [{"kind": "DataFormElement", "id": 20, "code": "name",
 *                            "editor": "INPUT_STRING", "binding": "name",
 *                            "mandatory": true, "editable": true, …,
 *                            "ids": {"editor": 21, "binding": 22, …}}]}}
 * </pre>
 * <ul>
 *   <li>{@code v} only on the root: the version of the shape (RN8, P6 A).
 *       Within a version changes only add.</li>
 *   <li>{@code kind}: the kind's type code ({@code DataFormElement} for an
 *       Input, {@code Table}, {@code FormContent} …); {@code id} the node's row
 *       id (missing for a node that is not stored, such as the content slot
 *       of a flat form); {@code code} its code.</li>
 *   <li>each property by its descriptor name with its value as loaded: a
 *       missing row gives the property's default, a property without value
 *       and without default is left out; an enum by its name; a
 *       multi-valued property as a list (left out when empty).</li>
 *   <li>{@code ids}: the row id of each single-valued property that is
 *       stored (from the class's {@code <property>NodeId} field), so a
 *       property without an entry is not stored; left out when empty.</li>
 *   <li>each relation by its name: a single child as an object (left out
 *       when there is none), an ordered or unordered list as a list of
 *       objects (left out when empty).</li>
 * </ul>
 * A node whose class is not a kind of the registry gives only
 * {@code {"kind": "<simple class name>"}}.
 */
public final class ConfigTreeJson {

    /** The version of the shape (RN8, P6 A). */
    public static final int VERSION = 1;

    private ConfigTreeJson() {}

    /** The tree below (and with) {@code root}, with the version field. */
    public static Map<String, Object> of(MetamodelRegistry registry, Object root) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("v", VERSION);
        out.putAll(node(registry, root));
        return out;
    }

    /** One node and its children, without the version field. */
    public static Map<String, Object> node(MetamodelRegistry registry, Object node) {
        Map<String, Object> out = new LinkedHashMap<>();
        KindDescriptor kind = registry.kindOf(node.getClass()).orElse(null);
        if (kind == null) {
            out.put("kind", node.getClass().getSimpleName());
            return out;
        }
        out.put("kind", kind.code());
        Object id = get(kind.idField(), node);
        if (id != null) out.put("id", id);
        Object code = get(kind.codeField(), node);
        if (code != null) out.put("code", code);
        Map<String, Object> ids = new LinkedHashMap<>();
        for (PropertyDescriptor p : kind.properties()) {
            Object value = get(p.field(), node);
            if (value instanceof List<?> list) {
                if (!list.isEmpty()) out.put(p.name(), list.stream().map(ConfigTreeJson::value).toList());
            } else if (value != null) {
                out.put(p.name(), value(value));
            }
            Object rowId = get(p.nodeIdField(), node);
            if (rowId != null) ids.put(p.name(), rowId);
        }
        if (!ids.isEmpty()) out.put("ids", ids);
        for (RelationDescriptor r : kind.relations()) {
            Object child = get(r.field(), node);
            if (child instanceof List<?> list) {
                if (list.isEmpty()) continue;
                List<Object> nodes = new ArrayList<>();
                for (Object c : list) if (c != null) nodes.add(node(registry, c));
                out.put(r.name(), nodes);
            } else if (child != null) {
                out.put(r.name(), node(registry, child));
            }
        }
        return out;
    }

    private static Object value(Object v) {
        if (v == null || v instanceof String || v instanceof Boolean || v instanceof Number) return v;
        if (v instanceof Enum<?> e) return e.name();
        return v.toString();
    }

    private static Object get(Field field, Object node) {
        if (field == null) return null;
        try {
            field.setAccessible(true);
            return field.get(node);
        } catch (IllegalAccessException e) {
            throw new MetamodelException("Cannot read " + field + ": " + e.getMessage());
        }
    }
}

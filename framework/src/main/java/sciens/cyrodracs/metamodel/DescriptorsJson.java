package sciens.cyrodracs.metamodel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The descriptors as plain JSON data (metamodel.md MM7, S0-5): per kind its
 * code, class, legacy place, properties (name, type code, Java type,
 * multi-valued, default, required, value set, enum values), relations
 * (name, multiple, ordered, allowed kinds, legacy type code and prefix, what
 * the place holds and its action types) and its
 * expected type rows ({@link TypeRowView}).
 *
 * <p>The framework commits the result as
 * {@code framework/src/main/resources/metamodel/descriptors.json}; the docs
 * tools read it ({@code cyrodracs_docs/docs/_ext/codefacts.py},
 * {@code {config-tree}}) and {@code DescriptorsJsonTest} fails when it differs
 * from the registry (check, don't sync); {@code tools/write-descriptors.sh}
 * writes it anew. The output is stable: same registry, same text.
 *
 * <p>{@link #kinds(MetamodelRegistry)} is the same content as plain data
 * (maps, lists, strings, Booleans, null; no reflection objects): the GraphQL
 * query {@code configKinds} answers it (MM8, S0-4), so the committed file and
 * the web app's answer have one shape.
 */
public final class DescriptorsJson {

    /** Where the committed file lives, relative to the framework module. */
    public static final String COMMITTED_FILE = "src/main/resources/metamodel/descriptors.json";

    private DescriptorsJson() {}

    public static String of(MetamodelRegistry registry) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("generated", "by DescriptorsJson from the framework's kinds (metamodel.md MM7);"
                + " do not edit: cyrodracs/tools/write-descriptors.sh writes it anew");
        root.put("kinds", kinds(registry));
        StringBuilder out = new StringBuilder();
        write(out, root, "");
        return out.append('\n').toString();
    }

    /**
     * The descriptors as plain data, one map per kind in registry order: the
     * {@code kinds} list of the committed file (MM8).
     */
    public static List<Map<String, Object>> kinds(MetamodelRegistry registry) {
        List<Map<String, Object>> kinds = new ArrayList<>();
        for (KindDescriptor k : registry.kinds()) kinds.add(kind(registry, k));
        return kinds;
    }

    private static Map<String, Object> kind(MetamodelRegistry registry, KindDescriptor k) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", k.code());
        m.put("class", k.javaClass().getName());
        if (k.legacyParent() != null || k.fieldName() != null) {
            Map<String, Object> place = new LinkedHashMap<>();
            place.put("parent", k.legacyParent());
            place.put("fieldName", k.fieldName());
            place.put("collection", k.collection());
            m.put("legacyPlace", place);
        } else {
            m.put("legacyPlace", null);
        }
        List<Object> properties = new ArrayList<>();
        for (PropertyDescriptor p : k.properties()) {
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("name", p.name());
            pm.put("typeCode", p.typeCode());
            pm.put("javaType", p.valueType().getName());
            pm.put("multiValued", p.multiValued());
            pm.put("default", p.defaultValue());
            pm.put("required", p.required());
            pm.put("valueSet", p.valueSet());
            // what a code value names (formDesigner.md DS6.3, phase D1a); only where set
            if (p.refersTo() != null) pm.put("refersTo", p.refersTo());
            // asked when added, may be skipped (formDesigner.md DS4.1; phase D2a); only where set
            if (p.askOnAdd()) pm.put("askOnAdd", true);
            pm.put("enumValues", p.valueType().isEnum()
                    ? Arrays.stream(p.valueType().getEnumConstants()).map(e -> ((Enum<?>) e).name()).toList()
                    : null);
            properties.add(pm);
        }
        m.put("properties", properties);
        List<Object> relations = new ArrayList<>();
        for (RelationDescriptor r : k.relations()) {
            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("name", r.name());
            rm.put("multiple", r.multiple());
            rm.put("ordered", r.ordered());
            rm.put("allowedKinds", r.allowedKinds());
            rm.put("typeCode", r.typeCode());
            rm.put("propertyPrefix", r.propertyPrefix());
            // what the place holds (formDesigner.md DS3.8; phase D2a): fields, actions, display, tabs, steps or null
            rm.put("holds", r.holds().word());
            rm.put("actionTypes", r.actionTypes());
            relations.add(rm);
        }
        m.put("relations", relations);
        List<Object> rows = new ArrayList<>();
        for (TypeRow t : TypeRowView.ofKind(registry, k)) {
            Map<String, Object> tm = new LinkedHashMap<>();
            tm.put("code", t.code());
            tm.put("parent", t.parentCode());
            tm.put("fieldName", t.fieldName());
            tm.put("collection", t.collection());
            tm.put("enum", t.enumType());
            tm.put("javaType", t.javaType());
            rows.add(tm);
        }
        m.put("typeRows", rows);
        return m;
    }

    // ---- a small, stable JSON writer (2 spaces, one entry per line; lists of plain values on one line) ----

    private static void write(StringBuilder out, Object v, String indent) {
        if (v == null) {
            out.append("null");
        } else if (v instanceof String s) {
            string(out, s);
        } else if (v instanceof Boolean || v instanceof Number) {
            out.append(v);
        } else if (v instanceof Map<?, ?> map) {
            if (map.isEmpty()) { out.append("{}"); return; }
            out.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                out.append(indent).append("  ");
                string(out, (String) e.getKey());
                out.append(": ");
                write(out, e.getValue(), indent + "  ");
                out.append(++i < map.size() ? ",\n" : "\n");
            }
            out.append(indent).append('}');
        } else if (v instanceof List<?> list) {
            if (list.isEmpty()) { out.append("[]"); return; }
            boolean plain = list.stream().noneMatch(e -> e instanceof Map || e instanceof List);
            if (plain) {
                out.append('[');
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) out.append(", ");
                    write(out, list.get(i), indent);
                }
                out.append(']');
                return;
            }
            out.append("[\n");
            for (int i = 0; i < list.size(); i++) {
                out.append(indent).append("  ");
                write(out, list.get(i), indent + "  ");
                out.append(i + 1 < list.size() ? ",\n" : "\n");
            }
            out.append(indent).append(']');
        } else {
            throw new IllegalArgumentException("not JSON data: " + v.getClass());
        }
    }

    private static void string(StringBuilder out, String s) {
        out.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }
}

package sciens.cyrodracs.metamodel;

import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.renderer.IconNames;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The generic loader (metamodel.md MM6): turns the rows below a node of an
 * annotated kind into an object of the kind's class, guided only by the
 * descriptors.
 *
 * <ul>
 *   <li>A child row of a property type of the kind is a value: {@code code}, or
 *       {@code enum_value} for an enum or a text with a value set, converted to
 *       the field's type with {@link sciens.cyrodracs.appconfig.value.ValueConverter} (a Boolean strictly, see below). A row without a value
 *       there (an enum row whose {@code enum_value} is NULL) counts as no row.</li>
 *   <li>A child row of a kind type allowed in a relation (or of a relation's
 *       legacy type code) is loaded recursively into that relation.</li>
 *   <li>Anything else is reported ({@code UNKNOWN_CHILD}) and skipped; a value
 *       that cannot be converted is reported and left unset (a single value
 *       keeps its node id so the editor can fix the row; a bad value of a
 *       multi-valued property is left out together with its node id, so
 *       values and ids stay in step). A Boolean is only {@code true} or
 *       {@code false} (any case, trimmed). The loader never fails on stored
 *       data, like {@code AppConfigTreeBuilder.build()}.</li>
 *   <li>A blank {@code code} of a number or Boolean property counts as no row,
 *       like an enum row without {@code enum_value}.</li>
 *   <li>A second row for a single child ({@link ConfigChild}) is reported
 *       ({@code DUPLICATE_CHILD}) and skipped with its subtree: the first one
 *       wins. A row met twice while loading (rows forming a cycle) is
 *       reported ({@code CONFIG_CYCLE}) and cut.</li>
 *   <li>A child row in an ordered relation ({@link ConfigChildren#ordered()})
 *       without a {@code position} is reported ({@code MISSING_POSITION}) and
 *       still loaded, in sibling order (metamodel.md MM4, P67 A).</li>
 *   <li>Properties without a row get their default; a missing required one is
 *       reported ({@code MISSING_REQUIRED}).</li>
 * </ul>
 *
 * <p>{@code UNKNOWN_CHILD}, {@code DUPLICATE_CHILD} and {@code CONFIG_CYCLE}
 * are new compared with the hand-written builder, on purpose (metamodel.md
 * MM6).
 *
 * <p>The row ids of property values are kept in {@link NodeIds}, keyed by
 * the node's row id; a class
 * with a {@code <property>NodeId} field gets it filled too.
 */
public final class ConfigTreeLoader {

    private final MetamodelRegistry registry;
    private final Map<String, ValueSet> valueSets;
    /** Property by type code, per kind and legacy prefix (built at construction). */
    private final Map<String, Map<String, PropertyDescriptor>> propertyTables = new HashMap<>();
    /** Child slot by type code, per kind (built at construction). */
    private final Map<String, Map<String, ChildSlot>> childTables = new HashMap<>();

    private record ChildSlot(RelationDescriptor relation, KindDescriptor kind) {}

    public ConfigTreeLoader(MetamodelRegistry registry, Map<String, ValueSet> valueSets) {
        this.registry = registry;
        // the framework's own value sets (the icon names, renderables.md RN14.8) are always known
        Map<String, ValueSet> all = new HashMap<>(valueSets);
        all.putIfAbsent(IconNames.VALUE_SET_NAME, IconNames.VALUE_SET);
        this.valueSets = Map.copyOf(all);
        for (KindDescriptor k : registry.kinds()) {
            for (PropertyDescriptor p : k.properties()) {
                if (p.valueSet() != null && !this.valueSets.containsKey(p.valueSet())) {
                    throw new MetamodelException(k.javaClass().getName() + "." + p.name()
                            + ": unknown value set '" + p.valueSet() + "'");
                }
            }
        }
        for (KindDescriptor k : registry.kinds()) {
            propertyTables.put(tableKey(k, null), buildPropertyTable(k, null));
            Map<String, ChildSlot> slots = new LinkedHashMap<>();
            for (RelationDescriptor r : k.relations()) {
                for (String allowed : r.allowedKinds()) {
                    KindDescriptor child = registry.kind(allowed).orElseThrow();
                    slots.put(r.typeCode() != null ? r.typeCode() : allowed, new ChildSlot(r, child));
                    if (r.propertyPrefix() != null) {
                        propertyTables.put(tableKey(child, r.propertyPrefix()),
                                buildPropertyTable(child, r.propertyPrefix()));
                    }
                }
            }
            childTables.put(k.code(), slots);
        }
    }

    /** Loads the node {@code row} as an object of {@code kindClass}. */
    public <T> LoadedTree<T> load(Class<T> kindClass, AppConfigObjectEntity row, ConfigRows rows) {
        KindDescriptor kind = registry.kindOf(kindClass).orElseThrow(() ->
                new IllegalArgumentException(kindClass.getName() + " is not a registered kind"));
        Run run = new Run(rows);
        run.visited.add(row.getId());
        Object root = run.loadNode(kind, null, row);
        return new LoadedTree<>(kindClass.cast(root), run.nodeIds, List.copyOf(run.issues));
    }

    /** One load: the rows, the side map, the issues and the node rows met so far. */
    private final class Run {
        private final ConfigRows rows;
        private final NodeIds nodeIds = new NodeIds();
        private final List<ConfigIssue> issues = new ArrayList<>();
        /** Ids of the node rows loaded in this run (cycle guard, B5). */
        private final Set<Long> visited = new HashSet<>();

        Run(ConfigRows rows) {
            this.rows = rows;
        }

        Object loadNode(KindDescriptor kind, String propertyPrefix, AppConfigObjectEntity row) {
            Object node = newInstance(kind);
            if (kind.idField() != null) set(kind.idField(), node, row.getId());
            if (kind.codeField() != null) set(kind.codeField(), node, row.getCode());

            Map<String, PropertyDescriptor> properties = propertyTables.get(tableKey(kind, propertyPrefix));
            Map<String, ChildSlot> children = childTables.get(kind.code());
            Set<String> present = new HashSet<>();
            Set<String> singleChildrenSet = new HashSet<>();

            for (AppConfigObjectEntity child : rows.childrenOf(row.getId())) {
                String typeCode = rows.typeOf(child);
                if (typeCode == null || typeCode.isEmpty()) continue; // reported by the source
                PropertyDescriptor property = properties.get(typeCode);
                ChildSlot slot = children.get(typeCode);
                if (property != null) {
                    if (readValue(node, row.getId(), property, typeCode, child)) present.add(property.name());
                } else if (slot != null) {
                    RelationDescriptor relation = slot.relation();
                    if (!relation.multiple() && singleChildrenSet.contains(relation.name())) {
                        issues.add(ConfigIssue.warning("DUPLICATE_CHILD", child.getId(),
                                "Row " + child.getId() + " ('" + child.getCode() + "', " + typeCode
                                + ") is a second " + relation.name() + " of " + kind.code() + " '" + row.getCode()
                                + "'; the first one is kept, this one ignored"));
                        continue;
                    }
                    if (!visited.add(child.getId())) {
                        issues.add(ConfigIssue.warning("CONFIG_CYCLE", child.getId(),
                                "Row " + child.getId() + " ('" + child.getCode() + "', " + typeCode
                                + ") is met a second time below " + kind.code() + " '" + row.getCode()
                                + "' (the rows form a cycle); cut here"));
                        continue;
                    }
                    if (relation.ordered() && child.getPosition() == null) {
                        issues.add(ConfigIssue.warning("MISSING_POSITION", child.getId(),
                                "Row " + child.getId() + " ('" + child.getCode() + "', " + typeCode
                                + ") in the ordered relation " + relation.name() + " of " + kind.code() + " '"
                                + row.getCode() + "' has no position; it is placed behind the positioned ones"
                                + " (metamodel.md MM4: a script must write positions)"));
                    }
                    Object loaded = loadNode(slot.kind(), relation.propertyPrefix(), child);
                    if (relation.multiple()) {
                        list(relation.field(), node).add(loaded);
                    } else {
                        set(relation.field(), node, loaded);
                        singleChildrenSet.add(relation.name());
                    }
                } else {
                    issues.add(ConfigIssue.warning("UNKNOWN_CHILD", child.getId(),
                            "Row " + child.getId() + " ('" + child.getCode() + "', " + typeCode
                            + ") is neither a property nor a child of " + kind.code() + " '" + row.getCode()
                            + "'; ignored"));
                }
            }

            for (PropertyDescriptor p : kind.properties()) {
                if (present.contains(p.name())) continue;
                if (p.defaultValue() != null) {
                    set(p.field(), node, p.defaultObject());
                } else if (p.required()) {
                    issues.add(ConfigIssue.warning("MISSING_REQUIRED", row.getId(),
                            kind.code() + " '" + row.getCode() + "' (row " + row.getId() + "): the required property "
                            + p.name() + " (" + p.typeCodeUnder(propertyPrefix) + ") is missing"));
                }
            }
            fillNodeIdFields(kind, node, row.getId());
            return node;
        }

        /**
         * Reads one value row into the node. Returns false when the row holds no
         * value (an enum row without enum_value, a blank number or Boolean):
         * then it counts as missing.
         */
        private boolean readValue(Object node, Long nodeId, PropertyDescriptor p, String typeCode, AppConfigObjectEntity row) {
            String raw = p.enumValued() ? row.getEnumValue() : row.getCode();
            if (raw == null) return false;
            if (!p.enumValued() && p.valueType() != String.class && raw.isBlank()) return false;
            Object value = convert(p, typeCode, raw, row);
            if (p.multiValued()) {
                if (value == null) return true; // reported; its id is left out too (B1)
                nodeIds.add(nodeId, p.name(), row.getId());
                list(p.field(), node).add(value);
            } else {
                nodeIds.add(nodeId, p.name(), row.getId());
                set(p.field(), node, value);
            }
            return true;
        }

        /** The value as the property's type, or null (reported) when it does not fit. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private Object convert(PropertyDescriptor p, String typeCode, String raw, AppConfigObjectEntity row) {
            if (p.valueType().isEnum()) {
                try {
                    return Enum.valueOf((Class<Enum>) p.valueType(), raw);
                } catch (IllegalArgumentException e) {
                    issues.add(ConfigIssue.warning("UNKNOWN_ENUM_VALUE", row.getId(), "Row " + row.getId()
                            + " (" + typeCode + "): '" + raw + "' is not a value of "
                            + p.valueType().getSimpleName() + "; ignored"));
                    return null;
                }
            }
            if (p.valueSet() != null) {
                ValueSet set = valueSets.get(p.valueSet());
                if (set.contains(raw)) return raw;
                issues.add(ConfigIssue.warning(set.issueCode(), row.getId(), "Row " + row.getId()
                        + " (" + typeCode + "): '" + raw + "' is not " + set.describe() + "; ignored"));
                return null;
            }
            try {
                return MetamodelRegistry.convertValue(raw, p.valueType());
            } catch (IllegalArgumentException e) { // includes InvalidValueException
                issues.add(ConfigIssue.warning("INVALID_VALUE", row.getId(), "Row " + row.getId()
                        + " (" + typeCode + "): '" + raw + "' is not a " + p.valueType().getSimpleName()
                        + " value; ignored"));
                return null;
            }
        }

        private void fillNodeIdFields(KindDescriptor kind, Object node, Long nodeId) {
            for (PropertyDescriptor p : kind.properties()) {
                if (p.nodeIdField() == null) continue;
                Long id = nodeIds.of(nodeId, p.name());
                if (id != null) set(p.nodeIdField(), node, id);
            }
        }
    }

    private static String tableKey(KindDescriptor kind, String prefix) {
        return kind.code() + "|" + prefix;
    }

    private static Map<String, PropertyDescriptor> buildPropertyTable(KindDescriptor kind, String prefix) {
        Map<String, PropertyDescriptor> table = new LinkedHashMap<>();
        kind.properties().forEach(p -> table.put(p.typeCodeUnder(prefix), p));
        return table;
    }

    private static Object newInstance(KindDescriptor kind) {
        try {
            return kind.constructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create " + kind.javaClass().getName(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Field field, Object node) {
        try {
            List<Object> list = (List<Object>) field.get(node);
            if (list == null) {
                list = new ArrayList<>();
                field.set(node, list);
            }
            return list;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(Field field, Object node, Object value) {
        try {
            field.set(node, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}

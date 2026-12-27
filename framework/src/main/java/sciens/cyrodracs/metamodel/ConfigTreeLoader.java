package sciens.cyrodracs.metamodel;

import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.value.ValueConverter;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The generic loader (metamodel.md MM6): turns the rows below a node of an
 * annotated kind into an object of the kind's class, guided only by the
 * descriptors.
 *
 * <ul>
 *   <li>A child row of a property type of the kind is a value: {@code code}, or
 *       {@code enum_value} for an enum or a text with a value set, converted to
 *       the field's type with {@link ValueConverter}. A row without a value
 *       there (an enum row whose {@code enum_value} is NULL) counts as no row.</li>
 *   <li>A child row of a kind type allowed in a relation (or of a relation's
 *       legacy type code) is loaded recursively into that relation.</li>
 *   <li>Anything else is reported ({@code UNKNOWN_CHILD}) and skipped; a value
 *       that cannot be converted is reported and left unset. The loader never
 *       fails on stored data, like {@code AppConfigTreeBuilder.build()}.</li>
 *   <li>Properties without a row get their default; a missing required one is
 *       reported ({@code MISSING_REQUIRED}).</li>
 * </ul>
 *
 * <p>The row ids of property values are kept in {@link NodeIds}; a class
 * with a {@code <property>NodeId} field gets it filled too.
 */
public final class ConfigTreeLoader {

    private final MetamodelRegistry registry;
    private final Map<String, ValueSet> valueSets;
    /** Property by type code, per kind and legacy prefix. */
    private final Map<String, Map<String, PropertyDescriptor>> propertyTables = new ConcurrentHashMap<>();
    /** Child slot by type code, per kind. */
    private final Map<String, Map<String, ChildSlot>> childTables = new ConcurrentHashMap<>();

    private record ChildSlot(RelationDescriptor relation, KindDescriptor kind, String propertyPrefix) {}

    public ConfigTreeLoader(MetamodelRegistry registry, Map<String, ValueSet> valueSets) {
        this.registry = registry;
        this.valueSets = Map.copyOf(valueSets);
        for (KindDescriptor k : registry.kinds()) {
            for (PropertyDescriptor p : k.properties()) {
                if (p.valueSet() != null && !this.valueSets.containsKey(p.valueSet())) {
                    throw new MetamodelException(k.javaClass().getName() + "." + p.name()
                            + ": unknown value set '" + p.valueSet() + "'");
                }
            }
        }
    }

    /** Loads the node {@code row} as an object of {@code kindClass}. */
    public <T> LoadedTree<T> load(Class<T> kindClass, AppConfigObjectEntity row, ConfigRows rows) {
        KindDescriptor kind = registry.kindOf(kindClass).orElseThrow(() ->
                new IllegalArgumentException(kindClass.getName() + " is not a registered kind"));
        Run run = new Run(rows);
        Object root = run.loadNode(kind, null, row);
        return new LoadedTree<>(kindClass.cast(root), run.nodeIds, List.copyOf(run.issues));
    }

    /** One load: the rows, the side map and the issues. */
    private final class Run {
        private final ConfigRows rows;
        private final NodeIds nodeIds = new NodeIds();
        private final List<ConfigIssue> issues = new ArrayList<>();

        Run(ConfigRows rows) {
            this.rows = rows;
        }

        Object loadNode(KindDescriptor kind, String propertyPrefix, AppConfigObjectEntity row) {
            Object node = newInstance(kind);
            if (kind.idField() != null) set(kind.idField(), node, row.getId());
            if (kind.codeField() != null) set(kind.codeField(), node, row.getCode());

            Map<String, PropertyDescriptor> properties = propertyTable(kind, propertyPrefix);
            Map<String, ChildSlot> children = childTable(kind);
            Set<String> present = new HashSet<>();

            for (AppConfigObjectEntity child : rows.childrenOf(row.getId())) {
                String typeCode = rows.typeOf(child);
                if (typeCode == null || typeCode.isEmpty()) continue; // reported by the source
                PropertyDescriptor property = properties.get(typeCode);
                ChildSlot slot = children.get(typeCode);
                if (property != null) {
                    if (readValue(node, property, typeCode, child)) present.add(property.name());
                } else if (slot != null) {
                    Object loaded = loadNode(slot.kind(), slot.propertyPrefix(), child);
                    if (slot.relation().multiple()) {
                        list(slot.relation().field(), node).add(loaded);
                    } else {
                        set(slot.relation().field(), node, loaded);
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
                    set(p.field(), node, ValueConverter.convert(p.defaultValue(), p.valueType()));
                } else if (p.required()) {
                    issues.add(ConfigIssue.warning("MISSING_REQUIRED", row.getId(),
                            kind.code() + " '" + row.getCode() + "' (row " + row.getId() + "): the required property "
                            + p.name() + " (" + p.typeCodeUnder(propertyPrefix) + ") is missing"));
                }
            }
            if (!kind.properties().isEmpty()) fillNodeIdFields(kind, node);
            return node;
        }

        /**
         * Reads one value row into the node. Returns false when the row holds no
         * value (an enum row without enum_value): then it counts as missing.
         */
        private boolean readValue(Object node, PropertyDescriptor p, String typeCode, AppConfigObjectEntity row) {
            String raw = p.enumValued() ? row.getEnumValue() : row.getCode();
            if (raw == null) return false;
            nodeIds.add(node, p.name(), row.getId());
            Object value = convert(p, typeCode, raw, row);
            if (p.multiValued()) {
                if (value != null) list(p.field(), node).add(value);
            } else {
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
                return ValueConverter.convert(raw, p.valueType());
            } catch (IllegalArgumentException e) { // includes InvalidValueException
                issues.add(ConfigIssue.warning("INVALID_VALUE", row.getId(), "Row " + row.getId()
                        + " (" + typeCode + "): '" + raw + "' is not a " + p.valueType().getSimpleName()
                        + " value; ignored"));
                return null;
            }
        }

        private void fillNodeIdFields(KindDescriptor kind, Object node) {
            for (PropertyDescriptor p : kind.properties()) {
                if (p.nodeIdField() == null) continue;
                Long id = nodeIds.of(node, p.name());
                if (id != null) set(p.nodeIdField(), node, id);
            }
        }
    }

    private Map<String, PropertyDescriptor> propertyTable(KindDescriptor kind, String prefix) {
        return propertyTables.computeIfAbsent(kind.code() + "|" + prefix, key -> {
            Map<String, PropertyDescriptor> table = new LinkedHashMap<>();
            kind.properties().forEach(p -> table.put(p.typeCodeUnder(prefix), p));
            return table;
        });
    }

    private Map<String, ChildSlot> childTable(KindDescriptor kind) {
        return childTables.computeIfAbsent(kind.code(), key -> {
            Map<String, ChildSlot> table = new LinkedHashMap<>();
            for (RelationDescriptor r : kind.relations()) {
                for (String allowed : r.allowedKinds()) {
                    KindDescriptor child = registry.kind(allowed).orElseThrow();
                    String code = r.typeCode() != null ? r.typeCode() : allowed;
                    table.put(code, new ChildSlot(r, child, r.propertyPrefix()));
                }
            }
            return table;
        });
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

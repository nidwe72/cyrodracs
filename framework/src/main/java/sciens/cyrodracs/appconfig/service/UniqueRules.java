package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The unique rules of an entity, as the save check needs them
 * (`gridElement.md` G9.8.6, FB4): every {@code @Table(uniqueConstraints)},
 * every {@code @Table(indexes = @Index(unique = true))} and every
 * {@code @Column(unique = true)} / {@code @JoinColumn(unique = true)}.
 *
 * <p>A rule names database columns; the check compares attributes. The
 * columns are mapped to attributes through Hibernate's mapping metamodel, so
 * default physical names ({@code organiser_id} for an attribute
 * {@code organiser} without {@code @JoinColumn(name)}) and inherited
 * attributes are found too. A rule with a column that no single-column
 * attribute maps is listed in {@link Rules#unmapped()}: the save check
 * cannot check it (the database still refuses the duplicate), and the
 * configuration check reports it as {@code UNIQUE_RULE_UNMAPPED}.
 */
@Component
public class UniqueRules {

    /**
     * One rule: its name (the constraint or index name, or the column for a
     * {@code unique} column), the attributes in the rule's column order and
     * whether each is a reference to another record.
     */
    public record Rule(String name, List<String> attributes, List<Boolean> references) {}

    /** A rule the check cannot map: the first column that no attribute maps. */
    public record Unmapped(String name, String column) {}

    public record Rules(List<Rule> rules, List<Unmapped> unmapped) {
        static final Rules NONE = new Rules(List.of(), List.of());
    }

    /** An attribute with exactly one column: its name and whether it references a record. */
    record MappedColumn(String attribute, boolean reference) {}

    private final EntityManagerFactory entityManagerFactory;
    private final Map<Class<?>, Rules> cache = new ConcurrentHashMap<>();

    public UniqueRules(EntityManagerFactory entityManagerFactory) {
        this.entityManagerFactory = entityManagerFactory;
    }

    /** The unique rules of an entity class (read once, then cached). */
    public Rules of(Class<?> entityClass) {
        return cache.computeIfAbsent(entityClass, c -> rulesOf(c, columnsOf(c)));
    }

    /** Every managed entity class with at least one rule the check cannot map. */
    public Map<Class<?>, List<Unmapped>> unmapped() {
        Map<Class<?>, List<Unmapped>> result = new LinkedHashMap<>();
        entityManagerFactory.getMetamodel().getEntities().stream()
                .map(EntityType::getJavaType)
                .sorted(java.util.Comparator.comparing(Class::getName))
                .forEach(c -> {
                    List<Unmapped> u = of(c).unmapped();
                    if (!u.isEmpty()) result.put(c, u);
                });
        return result;
    }

    /** Column (normalised) → attribute, for every attribute with exactly one column. */
    private Map<String, MappedColumn> columnsOf(Class<?> entityClass) {
        SessionFactoryImplementor sessionFactory = entityManagerFactory.unwrap(SessionFactoryImplementor.class);
        EntityPersister persister = sessionFactory.getMappingMetamodel().getEntityDescriptor(entityClass);
        EntityType<?> jpaType = entityManagerFactory.getMetamodel().entity(entityClass);
        Map<String, MappedColumn> columns = new HashMap<>();
        persister.forEachAttributeMapping(mapping -> {
            if (mapping.isPluralAttributeMapping()) return;
            List<String> selectables = new ArrayList<>();
            mapping.forEachSelectable((i, s) -> selectables.add(s.getSelectionExpression()));
            if (selectables.size() != 1) return;
            String name = mapping.getAttributeName();
            boolean reference = false;
            try {
                reference = jpaType.getAttribute(name).isAssociation();
            } catch (IllegalArgumentException ignored) {
                // not a JPA attribute (should not happen): a plain value
            }
            columns.put(normalise(selectables.get(0)), new MappedColumn(name, reference));
        });
        var id = persister.getIdentifierMapping();
        if (id != null) {
            List<String> selectables = new ArrayList<>();
            id.forEachSelectable((i, s) -> selectables.add(s.getSelectionExpression()));
            if (selectables.size() == 1) {
                Attribute<?, ?> idAttribute = jpaType.getId(jpaType.getIdType().getJavaType());
                columns.put(normalise(selectables.get(0)), new MappedColumn(idAttribute.getName(), false));
            }
        }
        return columns;
    }

    /**
     * The rules declared on the class, mapped with {@code columns}
     * (normalised column → attribute). Package-private for the unit test.
     */
    static Rules rulesOf(Class<?> entityClass, Map<String, MappedColumn> columns) {
        Map<String, MappedColumn> loose = looseIndex(columns);
        List<Rule> rules = new ArrayList<>();
        List<Unmapped> unmapped = new ArrayList<>();

        Table table = entityClass.getAnnotation(Table.class);
        if (table != null) {
            for (UniqueConstraint uc : table.uniqueConstraints()) {
                String name = uc.name().isBlank() ? "unique " + String.join(",", uc.columnNames()) : uc.name();
                addRule(name, List.of(uc.columnNames()), columns, loose, rules, unmapped);
            }
            for (Index index : table.indexes()) {
                if (!index.unique()) continue;
                List<String> cols = indexColumns(index.columnList());
                String name = index.name().isBlank() ? "unique index " + index.columnList() : index.name();
                addRule(name, cols, columns, loose, rules, unmapped);
            }
        }
        // @Column(unique = true) / @JoinColumn(unique = true), inherited fields too
        for (Class<?> c = entityClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field field : c.getDeclaredFields()) {
                Column column = field.getAnnotation(Column.class);
                JoinColumn joinColumn = field.getAnnotation(JoinColumn.class);
                if ((column != null && column.unique()) || (joinColumn != null && joinColumn.unique())) {
                    MappedColumn mapped = columns.values().stream()
                            .filter(m -> m.attribute().equals(field.getName())).findFirst().orElse(null);
                    String name = "unique " + field.getName();
                    if (mapped == null) unmapped.add(new Unmapped(name, field.getName()));
                    else rules.add(new Rule(name, List.of(mapped.attribute()), List.of(mapped.reference())));
                }
            }
        }
        return rules.isEmpty() && unmapped.isEmpty() ? Rules.NONE : new Rules(List.copyOf(rules), List.copyOf(unmapped));
    }

    private static void addRule(String name, List<String> columnNames, Map<String, MappedColumn> columns,
                                Map<String, MappedColumn> loose, List<Rule> rules, List<Unmapped> unmapped) {
        if (columnNames.isEmpty()) return;
        List<String> attributes = new ArrayList<>();
        List<Boolean> references = new ArrayList<>();
        for (String column : columnNames) {
            MappedColumn mapped = columns.get(normalise(column));
            if (mapped == null) mapped = loose.get(loose(column));
            if (mapped == null) {
                unmapped.add(new Unmapped(name, column.trim()));
                return;
            }
            attributes.add(mapped.attribute());
            references.add(mapped.reference());
        }
        rules.add(new Rule(name, List.copyOf(attributes), List.copyOf(references)));
    }

    /** {@code "version_id, filter_system_id DESC"} → [version_id, filter_system_id]. */
    static List<String> indexColumns(String columnList) {
        List<String> result = new ArrayList<>();
        for (String part : columnList.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            result.add(trimmed.split("\\s+")[0]);
        }
        return result;
    }

    /** Lower case, without SQL quotes: how SQLite compares column names. */
    static String normalise(String column) {
        return column.trim().replace("\"", "").replace("`", "").replace("[", "").replace("]", "")
                .toLowerCase(Locale.ROOT);
    }

    /** Also without underscores: a rule may name the logical column ({@code filterSystem_id}). */
    private static String loose(String column) {
        return normalise(column).replace("_", "");
    }

    /** The loose index; a loose name that two columns share is left out (ambiguous). */
    private static Map<String, MappedColumn> looseIndex(Map<String, MappedColumn> columns) {
        Map<String, MappedColumn> result = new HashMap<>();
        java.util.Set<String> ambiguous = new java.util.HashSet<>();
        columns.forEach((column, mapped) -> {
            String key = column.replace("_", "");
            if (result.putIfAbsent(key, mapped) != null) ambiguous.add(key);
        });
        ambiguous.forEach(result::remove);
        return result;
    }
}

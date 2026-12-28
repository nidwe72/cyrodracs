package sciens.cyrodracs.renderer;

import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.metamodel.ConfigRows;
import sciens.cyrodracs.metamodel.ValueSet;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Configuration rows in memory, in insertion order (each row gets the next position among its siblings), for loader tests of the renderer kinds. */
final class MemoryRows implements ConfigRows {

    /** The value set of {@code EntityRenderer.entityType} for tests: ADDRESS and EVENT. */
    static final Map<String, ValueSet> VALUE_SETS = Map.of("entityType", new ValueSet() {
        private final Set<String> names = Set.of("ADDRESS", "EVENT");
        @Override public boolean contains(String value) { return names.contains(value); }
        @Override public String issueCode() { return "UNKNOWN_ENTITY_TYPE"; }
        @Override public String describe() { return "an entity type"; }
    });

    private final Map<Long, AppConfigObjectEntity> byId = new LinkedHashMap<>();
    private final Map<String, AppConfigTypeEntity> types = new LinkedHashMap<>();

    Long add(long id, Long parent, String typeCode, String code) {
        return add(id, parent, typeCode, code, null);
    }

    Long add(long id, Long parent, String typeCode, String code, String enumValue) {
        AppConfigObjectEntity row = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(row, "id", id);
        AppConfigTypeEntity type = types.computeIfAbsent(typeCode, c -> {
            AppConfigTypeEntity t = new AppConfigTypeEntity();
            t.setCode(c);
            return t;
        });
        type.setEnumType(enumValue != null);
        row.setType(type);
        row.setCode(code);
        row.setEnumValue(enumValue);
        if (parent != null) {
            row.setParentObject(byId.get(parent));
            // the next place among the siblings, as written since V0069 (MM4)
            row.setPosition((int) byId.values().stream().filter(r -> parent.equals(r.getParentObjectId())).count() + 1);
        }
        byId.put(id, row);
        return id;
    }

    AppConfigObjectEntity get(Long id) {
        return byId.get(id);
    }

    @Override
    public List<AppConfigObjectEntity> childrenOf(Long parentId) {
        return byId.values().stream().filter(r -> parentId.equals(r.getParentObjectId())).toList();
    }

    @Override
    public String typeOf(AppConfigObjectEntity row) {
        return row.getType() == null ? null : row.getType().getCode();
    }
}

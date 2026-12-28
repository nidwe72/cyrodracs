package sciens.cyrodracs.appconfig.service;

import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.TypeRow;
import sciens.cyrodracs.metamodel.TypeRowView;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The stored type rows of annotated kinds against the descriptors
 * (metamodel.md MM7): used by the seeder at start (an ERROR log line per
 * difference) and by {@link ConfigIntegrityChecker} (an issue
 * {@code TYPE_ROW_MISMATCH} per difference). Reads parent codes through the
 * plain {@code parent_type_id} column, so no lazy load is needed.
 */
final class TypeRowCheck {

    static final String ISSUE_CODE = "TYPE_ROW_MISMATCH";

    private TypeRowCheck() {}

    /** A readable line per expected type row that is missing or differs; empty when all match. */
    static List<String> differences(MetamodelRegistry registry, Collection<AppConfigTypeEntity> stored) {
        Map<Long, String> codeById = new HashMap<>();
        stored.forEach(t -> codeById.put(t.getId(), t.getCode()));
        List<TypeRow> rows = stored.stream().map(t -> new TypeRow(t.getCode(),
                t.getParentTypeId() == null ? null : codeById.get(t.getParentTypeId()),
                t.getFieldName(), t.isCollection(), t.isEnumType(), t.getJavaType())).toList();
        return TypeRowView.differences(TypeRowView.of(registry), rows);
    }
}

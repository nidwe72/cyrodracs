package sciens.cyrodracs.graphql.controller;

import sciens.cyrodracs.appconfig.DataFormData;
import sciens.cyrodracs.appconfig.ParentLink;
import sciens.cyrodracs.appconfig.PendingChild;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads a GraphQL {@code DataFormDataInput}: used by the save
 * ({@code saveDataFormData}) and by the check ({@code checkDataForm}), so
 * both see the same record (FC1, `validity.md` VR3).
 */
final class DataFormDataInputs {

    private DataFormDataInputs() {}

    @SuppressWarnings("unchecked")
    static DataFormData toData(Map<String, Object> input) {
        DataFormData data = new DataFormData();
        data.setDataFormCode((String) input.get("dataFormCode"));
        if (input.get("entityId") != null) data.setEntityId(((Number) input.get("entityId")).longValue());
        if (input.get("values") != null) data.setValues(new LinkedHashMap<>((Map<String, Object>) input.get("values")));

        var parentRaw = (Map<String, Object>) input.get("parent");
        if (parentRaw != null) {
            Number parentId = (Number) parentRaw.get("entityId");
            data.setParent(new ParentLink((String) parentRaw.get("dataFormCode"),
                    (String) parentRaw.get("elementCode"),
                    parentId == null ? null : parentId.longValue()));
        }

        var pendingRaw = (List<Map<String, Object>>) input.get("pendingChildren");
        if (pendingRaw != null) {
            data.setPendingChildren(pendingRaw.stream().map(DataFormDataInputs::toPendingChild).toList());
        }
        return data;
    }

    @SuppressWarnings("unchecked")
    private static PendingChild toPendingChild(Map<String, Object> raw) {
        PendingChild child = new PendingChild();
        child.setDataFormCode((String) raw.get("dataFormCode"));
        child.setSourceElementCode((String) raw.get("sourceElementCode"));
        if (raw.get("values") != null) child.setValues(new LinkedHashMap<>((Map<String, Object>) raw.get("values")));
        // a stored child of a FormRef (phase 3-10): changed or removed with the save
        if (raw.get("entityId") != null) child.setEntityId(((Number) raw.get("entityId")).longValue());
        if (raw.get("remove") != null) child.setRemove((Boolean) raw.get("remove"));
        var nested = (List<Map<String, Object>>) raw.get("pendingChildren");
        if (nested != null) child.setPendingChildren(nested.stream().map(DataFormDataInputs::toPendingChild).toList());
        return child;
    }
}

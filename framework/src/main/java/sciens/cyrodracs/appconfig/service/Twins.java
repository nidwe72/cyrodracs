package sciens.cyrodracs.appconfig.service;

import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Two pieces on one value (formDesigner.md DS4.20; FD61 B, FD65 A, D2-25;
 * phase D2a, item a9): Inputs that write the same binding, or editable
 * Tables and inline forms (FormRefs) on the same link to the same child
 * entity. Per record the first of them in tree order that is shown writes;
 * the others' values are ignored; the value is saved empty only when every
 * one is hidden. Read by the save ({@link DataFormPersistenceService}), the
 * form's evaluation ({@code ElementState.writtenBy}), the visibility
 * question ({@link StepHurtService}) and the checker ({@code TWO_WRITERS}).
 */
public final class Twins {

    private Twins() {}

    /** The groups of two or more pieces on one value, each in tree order ({@code form.getElements()}). */
    public static List<List<DataFormElement>> of(DataForm form, AppConfig config) {
        Map<String, List<DataFormElement>> byValue = new LinkedHashMap<>();
        for (DataFormElement e : form.getElements().values()) {
            String key = key(e, config);
            if (key != null) byValue.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
        }
        List<List<DataFormElement>> out = new ArrayList<>();
        for (List<DataFormElement> g : byValue.values()) if (g.size() > 1) out.add(List.copyOf(g));
        return out;
    }

    /**
     * The checker's {@code TWO_WRITERS} (formDesigner.md DS4.20; FD61 B,
     * D2-25; phase D2a): a warning on every further piece of a group, never
     * blocking: "Form 'f': two pieces edit one value: email and email2; for
     * each record the first shown one writes".
     */
    public static List<sciens.cyrodracs.appconfig.ConfigIssue> issues(DataForm form, AppConfig config) {
        List<sciens.cyrodracs.appconfig.ConfigIssue> out = new ArrayList<>();
        for (List<DataFormElement> g : of(form, config)) {
            for (int i = 1; i < g.size(); i++) {
                out.add(sciens.cyrodracs.appconfig.ConfigIssue.warning("TWO_WRITERS", g.get(i).getId(), "Form '"
                        + form.getCode() + "': two pieces edit one value: " + g.get(0).getCode() + " and "
                        + g.get(i).getCode() + "; for each record the first shown one writes"));
            }
        }
        return out;
    }

    /** What an element writes: "value:<binding>" for an Input, "link:<link>:<child entity>" for an editable table or inline form; null: nothing. */
    static String key(DataFormElement e, AppConfig config) {
        if (e.getType() == DataFormElementType.GRID) {
            if (!e.isEditable() || e.getParentReference() == null) return null;
            return "link:" + e.getParentReference() + ":" + childEntity(e, config);
        }
        if (!e.canWrite() || e.getDataBinding() == null) return null;
        return "value:" + e.getDataBinding();
    }

    private static String childEntity(DataFormElement e, AppConfig config) {
        if (config != null && e.getDataFormRef() != null && config.getDataForms().get(e.getDataFormRef()) != null) {
            return config.getDataForms().get(e.getDataFormRef()).getEntity();
        }
        if (config != null && e.getEntityProviderRef() != null) {
            EntityProvider p = config.getEntityProviders().get(e.getEntityProviderRef());
            if (p != null) return p.getEntityType();
        }
        return e.getDataFormRef() != null ? e.getDataFormRef() : e.getEntityProviderRef();
    }
}

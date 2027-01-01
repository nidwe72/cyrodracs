package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.ConfigChoice;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.form.FormChecks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The designer's choices per property (formDesigner.md DS3.6, DS4.9, DS4.10,
 * DS4.21; FD84 A, FD87 D; phase D4a, item K1): the query
 * {@code configChoiceList(kind, property, formId, pieceId, binding)}. Unlike
 * D2's {@code configChoices(refersTo, ownerId)} (every code of a kind, still
 * used for the other properties) it knows the property and answers each code
 * with whether it is offered and a grey line:
 * <ul>
 *   <li>{@code FormRef.form}: the forms of the entities with a many-to-one link
 *       to the form's entity; each offered one says its links and what it leaves
 *       out; a form that would show itself and a wizard form are not offered;</li>
 *   <li>{@code Table.dataFormRef}: the forms of the table's row entity, wizard
 *       forms not offered;</li>
 *   <li>{@code Wizard.afterFinish}: the forms of the same entity, wizard forms
 *       left out (the screen adds "none: back to the list");</li>
 *   <li>{@code DataFormElement.entityProviderRef}, {@code Table.entityProviderRef}:
 *       all lists of the entity, each with a hint what its filter depends on
 *       and where it is used (FD87 D: the designer never picks one itself);</li>
 *   <li>{@code DataFormElement.entityRendererRef}: all renderers of the entity,
 *       with where they are used.</li>
 * </ul>
 */
@Service
public class ConfigChoiceService {

    static final String WIZARD_NOTE = "a wizard form opens only from ＋ Add of a list";

    private final AppConfigStore store;
    private final DataBindingService bindings;

    public ConfigChoiceService(AppConfigStore store, DataBindingService bindings) {
        this.store = store;
        this.bindings = bindings;
    }

    /**
     * @param kind     the kind the property belongs to (FormRef, Table, Wizard, DataFormElement)
     * @param property the property's name in the kind descriptions
     * @param formId   the id of the form the piece stands in
     * @param pieceId  the piece; null while it is being added
     * @param binding  while adding an Input: the field it will be bound to
     */
    public List<ConfigChoice> list(String kind, String property, Long formId, Long pieceId, String binding) {
        AppConfig config = store.getAppConfig();
        DataForm form = config == null ? null : config.getDataForms().values().stream()
                .filter(f -> Objects.equals(f.getId(), formId)).findFirst().orElse(null);
        if (form == null) throw new IllegalArgumentException("No form with id " + formId);
        DataFormElement piece = pieceId == null ? null : form.getElements().values().stream()
                .filter(e -> Objects.equals(e.getId(), pieceId)).findFirst().orElse(null);
        String key = kind + "." + property;
        String field = binding != null ? binding : piece == null ? null : fieldOf(piece);
        return switch (key) {
            case "FormRef.form" -> formRefForms(config, form);
            case "Table.dataFormRef" -> rowForms(config, form, piece);
            case "Wizard.afterFinish" -> afterFinishForms(config, form);
            case "DataFormElement.entityProviderRef" ->
                    lists(config, form, piece, field, bindings.referencedEntity(form.getEntity(), field));
            case "Table.entityProviderRef" -> lists(config, form, piece, field, rowEntity(config, form, piece));
            case "DataFormElement.entityRendererRef" ->
                    renderers(config, form, piece, field, bindings.referencedEntity(form.getEntity(), field));
            default -> throw new IllegalArgumentException("configChoiceList knows FormRef.form, Table.dataFormRef,"
                    + " Wizard.afterFinish, DataFormElement.entityProviderRef, DataFormElement.entityRendererRef and"
                    + " Table.entityProviderRef, not " + key + " (the other properties: configChoices)");
        };
    }

    // ── forms ──

    private List<ConfigChoice> formRefForms(AppConfig config, DataForm form) {
        Map<String, List<String>> links = form.getEntity() == null ? Map.of() : bindings.linksTo(form.getEntity());
        List<ConfigChoice> out = new ArrayList<>();
        for (DataForm f : sorted(config)) {
            List<String> own = f.getEntity() == null ? null : links.get(f.getEntity());
            if (own == null) continue;
            if (FormChecks.isWizardForm(f)) {
                out.add(new ConfigChoice(f.getCode(), false, WIZARD_NOTE, null));
                continue;
            }
            List<String> chain = FormChecks.embedChain(config.getDataForms(), f.getCode(), form.getCode());
            if (chain != null) {
                out.add(new ConfigChoice(f.getCode(), false, form.getCode() + " would show itself: "
                        + String.join(" → ", chain), null));
                continue;
            }
            List<String> parts = new ArrayList<>();
            parts.add("link " + String.join(" or ", own));
            List<String> left = FormChecks.leftOutWhenEmbedded(f);
            if (left.size() == 1) parts.add("its " + left.get(0) + " is left out");
            else if (!left.isEmpty()) parts.add("its " + String.join(", ", left) + " are left out");
            out.add(new ConfigChoice(f.getCode(), true, String.join(" · ", parts), null));
        }
        return offeredFirst(out);
    }

    private List<ConfigChoice> rowForms(AppConfig config, DataForm form, DataFormElement table) {
        Set<String> entities = new LinkedHashSet<>();
        String row = rowEntity(config, form, table);
        if (row != null) entities.add(row);
        else if (form.getEntity() != null) entities.addAll(bindings.linksTo(form.getEntity()).keySet());
        List<ConfigChoice> out = new ArrayList<>();
        for (DataForm f : sorted(config)) {
            if (f.getEntity() == null || !entities.contains(f.getEntity())) continue;
            out.add(FormChecks.isWizardForm(f) ? new ConfigChoice(f.getCode(), false, WIZARD_NOTE, null)
                    : new ConfigChoice(f.getCode(), true, null, null));
        }
        return offeredFirst(out);
    }

    private List<ConfigChoice> afterFinishForms(AppConfig config, DataForm form) {
        List<ConfigChoice> out = new ArrayList<>();
        for (DataForm f : sorted(config)) {
            if (form.getEntity() != null && form.getEntity().equals(f.getEntity()) && !FormChecks.isWizardForm(f)) {
                out.add(new ConfigChoice(f.getCode(), true, null, null));
            }
        }
        return out;
    }

    /**
     * The entity of a table's rows: its row form's, else its list's, else the
     * entity whose link named by the table's parent reference leads here.
     */
    private String rowEntity(AppConfig config, DataForm form, DataFormElement table) {
        if (table == null) return null;
        DataForm rows = table.getDataFormRef() == null ? null : config.getDataForms().get(table.getDataFormRef());
        if (rows != null && rows.getEntity() != null) return rows.getEntity();
        EntityProvider p = table.getEntityProviderRef() == null ? null
                : config.getEntityProviders().get(table.getEntityProviderRef());
        if (p != null && p.getEntityType() != null) return p.getEntityType();
        if (form.getEntity() == null || table.getParentReference() == null) return null;
        for (Map.Entry<String, List<String>> e : bindings.linksTo(form.getEntity()).entrySet()) {
            if (e.getValue().contains(table.getParentReference())) return e.getKey();
        }
        return null;
    }

    private static List<DataForm> sorted(AppConfig config) {
        List<DataForm> forms = new ArrayList<>(config.getDataForms().values());
        forms.sort(Comparator.comparing(DataForm::getCode, String.CASE_INSENSITIVE_ORDER));
        return forms;
    }

    private static List<ConfigChoice> offeredFirst(List<ConfigChoice> choices) {
        List<ConfigChoice> out = new ArrayList<>(choices);
        out.sort(Comparator.comparing(c -> !c.offered()));
        return out;
    }

    // ── lists and renderers (FD87 D) ──

    private List<ConfigChoice> lists(AppConfig config, DataForm form, DataFormElement piece, String field,
                                     String entity) {
        List<ConfigChoice> out = new ArrayList<>();
        if (entity == null) return out;
        List<EntityProvider> providers = new ArrayList<>(config.getEntityProviders().values());
        providers.sort(Comparator.comparing(EntityProvider::getCode, String.CASE_INSENSITIVE_ORDER));
        for (EntityProvider p : providers) {
            if (!entity.equals(p.getEntityType())) continue;
            List<String> hint = new ArrayList<>();
            hint.add(filterHint(config, p));
            hint.addAll(usedBy(config, form, piece, field, p.getCode(), true));
            out.add(new ConfigChoice(p.getCode(), true, null, String.join(" · ", hint)));
        }
        return out;
    }

    private List<ConfigChoice> renderers(AppConfig config, DataForm form, DataFormElement piece, String field,
                                         String entity) {
        List<ConfigChoice> out = new ArrayList<>();
        if (entity == null) return out;
        List<EntityRenderer> renderers = new ArrayList<>(config.getEntityRenderers().values());
        renderers.sort(Comparator.comparing(EntityRenderer::getCode, String.CASE_INSENSITIVE_ORDER));
        for (EntityRenderer r : renderers) {
            if (!entity.equals(r.getEntityType())) continue;
            List<String> used = usedBy(config, form, piece, field, r.getCode(), false);
            out.add(new ConfigChoice(r.getCode(), true, null, used.isEmpty() ? null : String.join(" · ", used)));
        }
        return out;
    }

    /**
     * What a list's filter depends on: "no filter", "Java filter", "reads
     * eventForm" (an expression of the filter reads the edited record,
     * {@code editor.…}: the forms whose selects use the list), else "filter
     * &lt;code&gt;" (a plain filter on the entity's own fields).
     */
    private static String filterHint(AppConfig config, EntityProvider p) {
        if (p.getFilterInjectableRef() != null && !p.getFilterInjectableRef().isBlank()) return "Java filter";
        if (p.getFilter() == null) return "no filter";
        for (FilterNode n : p.getFilterNodes()) {
            Expression x = n.getExpressionRef() == null ? null : config.getExpressions().get(n.getExpressionRef());
            if (x != null && x.getExpression() != null && x.getExpression().contains("editor.")) {
                Set<String> forms = new LinkedHashSet<>();
                for (DataForm f : sorted(config)) {
                    for (DataFormElement e : f.getElements().values()) {
                        if (p.getCode().equals(e.getEntityProviderRef())) forms.add(f.getCode());
                    }
                }
                return forms.isEmpty() ? "reads the edited record" : "reads " + String.join(", ", forms);
            }
        }
        return "filter " + p.getFilter().getCode();
    }

    /**
     * "used by partOf in contactForm": the other Inputs (or Tables) on the same
     * field of the same entity that use the list or renderer {@code code}.
     */
    private static List<String> usedBy(AppConfig config, DataForm form, DataFormElement piece, String field,
                                       String code, boolean list) {
        List<String> out = new ArrayList<>();
        if (field == null) return out;
        for (DataForm f : sorted(config)) {
            if (!Objects.equals(f.getEntity(), form.getEntity())) continue;
            for (DataFormElement e : f.getElements().values()) {
                if (piece != null && Objects.equals(e.getId(), piece.getId())) continue;
                if (!code.equals(list ? e.getEntityProviderRef() : e.getEntityRendererRef())) continue;
                if (!field.equals(fieldOf(e))) continue;
                out.add("used by " + e.getCode() + " in " + f.getCode());
            }
        }
        return out;
    }

    private static String fieldOf(DataFormElement e) {
        return e.getType() == DataFormElementType.GRID ? e.getParentReference() : e.getDataBinding();
    }
}

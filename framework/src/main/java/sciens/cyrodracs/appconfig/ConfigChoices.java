package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The codes a property that names another configuration object may take
 * (formDesigner.md DS3.6, D2-19, R9; phase D2a): the query
 * {@code configChoices(refersTo, ownerId)} behind the designer's choice of
 * codes (a Table's row form and list, a FormRef's form, a column's renderer,
 * a rule's expression). In D2 every code of that kind, sorted; D4 adds its
 * filters here (forms of entities that link to the owner, lists without a
 * Java filter), so {@code ownerId} (the row the property belongs to) is
 * taken now and not read yet.
 */
public final class ConfigChoices {

    private ConfigChoices() {}

    /**
     * @param refersTo {@link ConfigProperty#FORM}, {@link ConfigProperty#PROVIDER},
     *                 {@link ConfigProperty#RENDERER} or {@link ConfigProperty#EXPRESSION}
     *                 (the descriptors' {@code refersTo})
     * @throws IllegalArgumentException for another word
     */
    public static List<String> of(AppConfig config, String refersTo, Long ownerId) {
        Collection<String> codes;
        if (refersTo == null) throw new IllegalArgumentException("configChoices needs refersTo");
        switch (refersTo) {
            case ConfigProperty.FORM -> codes = config == null ? List.of() : config.getDataForms().keySet();
            case ConfigProperty.PROVIDER -> codes = config == null ? List.of() : config.getEntityProviders().keySet();
            case ConfigProperty.RENDERER -> codes = config == null ? List.of() : config.getEntityRenderers().keySet();
            case ConfigProperty.EXPRESSION -> codes = config == null ? List.of() : config.getExpressions().keySet();
            default -> throw new IllegalArgumentException("refersTo is form, provider, renderer or expression, not '"
                    + refersTo + "'");
        }
        List<String> out = new ArrayList<>(codes);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }
}

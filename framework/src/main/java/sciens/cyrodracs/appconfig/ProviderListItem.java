package sciens.cyrodracs.appconfig;

/**
 * One item of a list asked by name (`widgetLibrary.md` WG5.2, the generic
 * list query {@code providerList}): a record of an entity provider
 * ({@code id}, its renderer's text as {@code label}) or an entry of a
 * built-in {@code cy:} list ({@code code} and {@code label}, no id).
 * Items may gain fields for later built-in lists (a GraphQL type grows
 * without breaking its callers).
 */
public class ProviderListItem {

    private Long id;
    private String code;
    private String label;

    public ProviderListItem() {}

    public ProviderListItem(Long id, String code, String label) {
        this.id = id;
        this.code = code;
        this.label = label;
    }

    public static ProviderListItem record(Long id, String label) {
        return new ProviderListItem(id, null, label);
    }

    public static ProviderListItem entry(String code, String label) {
        return new ProviderListItem(null, code, label);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    @Override
    public String toString() {
        return (id != null ? id + " " : "") + (code != null ? code + " " : "") + label;
    }
}

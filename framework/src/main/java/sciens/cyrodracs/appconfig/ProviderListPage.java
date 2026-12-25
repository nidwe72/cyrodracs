package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * One page of a list asked by name (`widgetLibrary.md` WG5.2): the items
 * of page {@code page} (zero-based) with at most {@code size} items (the
 * size the server used, after its cap), and how many items match the
 * search in all ({@code totalCount}). {@code formFiltered}: the provider
 * filters by expression (an injectable filter or a condition whose value
 * comes from an expression); without a form those parts are left out (the
 * list-view rule), so the list may hold more than a form's select shows.
 */
public class ProviderListPage {

    private List<ProviderListItem> items;
    private long totalCount;
    private int page;
    private int size;
    private boolean formFiltered;

    public ProviderListPage() {}

    public ProviderListPage(List<ProviderListItem> items, long totalCount, int page, int size,
                            boolean formFiltered) {
        this.items = items;
        this.totalCount = totalCount;
        this.page = page;
        this.size = size;
        this.formFiltered = formFiltered;
    }

    public List<ProviderListItem> getItems() { return items; }
    public void setItems(List<ProviderListItem> items) { this.items = items; }

    public long getTotalCount() { return totalCount; }
    public void setTotalCount(long totalCount) { this.totalCount = totalCount; }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }

    public int getSize() { return size; }
    public void setSize(int size) { this.size = size; }

    public boolean isFormFiltered() { return formFiltered; }
    public void setFormFiltered(boolean formFiltered) { this.formFiltered = formFiltered; }
}

package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * One page of a reference field's candidates and how many match in all
 * (`filteredEntitySelect.md` F9): the first matches of a search, with
 * "N more, type to narrow".
 */
public class EntitySelectCandidates {

    private List<EntityOption> items;
    private long totalCount;

    public EntitySelectCandidates() {}

    public EntitySelectCandidates(List<EntityOption> items, long totalCount) {
        this.items = items;
        this.totalCount = totalCount;
    }

    public List<EntityOption> getItems() { return items; }
    public void setItems(List<EntityOption> items) { this.items = items; }

    public long getTotalCount() { return totalCount; }
    public void setTotalCount(long totalCount) { this.totalCount = totalCount; }
}

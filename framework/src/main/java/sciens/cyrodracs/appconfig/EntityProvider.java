package sciens.cyrodracs.appconfig;

import java.util.ArrayList;
import java.util.List;

public class EntityProvider implements Coded {

    private Long id;
    private String code;
    private String entityType;
    private Long entityTypeNodeId;
    private FilterNode filter;
    private String filterInjectableRef;
    private Long filterInjectableRefNodeId;
    private List<SortField> sortFields = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }

    public Long getEntityTypeNodeId() { return entityTypeNodeId; }
    public void setEntityTypeNodeId(Long entityTypeNodeId) { this.entityTypeNodeId = entityTypeNodeId; }

    /**
     * The top filter node with its conditions nested. Kept for web apps on
     * library 0.3.0 (deprecated in `graphql.md`); the library reads
     * {@link #getFilterNodes()} since 0.4.0.
     */
    public FilterNode getFilter() { return filter; }
    public void setFilter(FilterNode filter) { this.filter = filter; }

    /**
     * The filter's nodes at every depth as one flat list, a group before its
     * conditions ({@code parentId} names the group; B3, `appConfig.md` AC1);
     * empty without a filter.
     */
    public List<FilterNode> getFilterNodes() {
        List<FilterNode> result = new ArrayList<>();
        if (filter != null) addWithChildren(filter, result);
        return result;
    }

    private static void addWithChildren(FilterNode node, List<FilterNode> out) {
        out.add(node);
        for (FilterNode child : node.getChildren()) addWithChildren(child, out);
    }

    public String getFilterInjectableRef() { return filterInjectableRef; }
    public void setFilterInjectableRef(String filterInjectableRef) { this.filterInjectableRef = filterInjectableRef; }

    public Long getFilterInjectableRefNodeId() { return filterInjectableRefNodeId; }
    public void setFilterInjectableRefNodeId(Long filterInjectableRefNodeId) { this.filterInjectableRefNodeId = filterInjectableRefNodeId; }

    public List<SortField> getSortFields() { return sortFields; }
    public void setSortFields(List<SortField> sortFields) { this.sortFields = sortFields; }
}

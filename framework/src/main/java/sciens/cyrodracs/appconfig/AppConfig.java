package sciens.cyrodracs.appconfig;

import java.util.LinkedHashMap;
import java.util.Map;

public class AppConfig implements Coded {

    private Long id;
    private String code;
    private Map<String, DataForm> dataForms = new LinkedHashMap<>();
    private Map<String, EntityProvider> entityProviders = new LinkedHashMap<>();
    private Map<String, EntityRenderer> entityRenderers = new LinkedHashMap<>();
    private Map<String, ViewNode> viewTree = new LinkedHashMap<>();
    private Map<String, Expression> expressions = new LinkedHashMap<>();
    /** Version of the live configuration (AppConfigStore#getVersion). */
    private String version;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public Map<String, DataForm> getDataForms() { return dataForms; }
    public void setDataForms(Map<String, DataForm> dataForms) { this.dataForms = dataForms; }

    public Map<String, EntityProvider> getEntityProviders() { return entityProviders; }
    public void setEntityProviders(Map<String, EntityProvider> entityProviders) { this.entityProviders = entityProviders; }

    public Map<String, EntityRenderer> getEntityRenderers() { return entityRenderers; }
    public void setEntityRenderers(Map<String, EntityRenderer> entityRenderers) { this.entityRenderers = entityRenderers; }

    /**
     * The top-level view nodes, each with its children nested. GraphQL
     * clients can only ask for a fixed number of levels of it; kept for web
     * apps on library 0.3.0 (deprecated in `graphql.md`), the library reads
     * {@link #getViewNodes()} since 0.4.0.
     */
    public Map<String, ViewNode> getViewTree() { return viewTree; }
    public void setViewTree(Map<String, ViewNode> viewTree) { this.viewTree = viewTree; }

    /**
     * Every view node of the tree, at every depth, as one flat list: a node
     * before its children, siblings in their order ({@code parentId} names
     * the parent; B3, `appConfig.md` AC1). A client builds the tree from it.
     */
    public java.util.List<ViewNode> getViewNodes() {
        java.util.List<ViewNode> result = new java.util.ArrayList<>();
        for (ViewNode root : viewTree.values()) addWithChildren(root, result);
        return result;
    }

    private static void addWithChildren(ViewNode node, java.util.List<ViewNode> out) {
        out.add(node);
        for (ViewNode child : node.getChildren()) addWithChildren(child, out);
    }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public Map<String, Expression> getExpressions() { return expressions; }
    public void setExpressions(Map<String, Expression> expressions) { this.expressions = expressions; }
}

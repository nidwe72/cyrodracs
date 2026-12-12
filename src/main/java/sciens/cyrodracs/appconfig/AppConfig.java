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

    public Map<String, ViewNode> getViewTree() { return viewTree; }
    public void setViewTree(Map<String, ViewNode> viewTree) { this.viewTree = viewTree; }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public Map<String, Expression> getExpressions() { return expressions; }
    public void setExpressions(Map<String, Expression> expressions) { this.expressions = expressions; }
}

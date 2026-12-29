package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * Pre-fills a field of a table's row form for a new row (`gridElement.md`
 * G9.6, kept for later: no source does anything yet). No database stores one.
 *
 * <p>Since phase 3-1 an annotated kind of the form tree (renderables.md
 * RN15.2, RN15.7) with its old codes and its legacy place under
 * {@code DataFormElement}; in a form tree it belongs to the
 * {@code Table} (the GRID element it is used on); test-only like the other form kinds
 * ({@code MetamodelConfiguration.STEP_3_KINDS}): the form loader
 * ({@code sciens.cyrodracs.form.FormLoader}) reads it, the production
 * descriptors do not describe it until V0073.
 */
@ConfigKind(value = "ContextBinding", legacyParent = "DataFormElement", fieldName = "contextBindings", collection = true)
public class ContextBinding implements Coded {

    private Long id;
    private String code;
    @ConfigProperty
    private String target;
    private Long targetNodeId;
    @ConfigProperty
    private String source;
    private Long sourceNodeId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }

    public Long getTargetNodeId() { return targetNodeId; }
    public void setTargetNodeId(Long targetNodeId) { this.targetNodeId = targetNodeId; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Long getSourceNodeId() { return sourceNodeId; }
    public void setSourceNodeId(Long sourceNodeId) { this.sourceNodeId = sourceNodeId; }
}

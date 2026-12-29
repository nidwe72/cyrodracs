package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * Decides per record whether a form element may be edited: a BOOLEAN_VALUE expression (F1).
 *
 * <p>Since phase 3-1 an annotated kind of the form tree (renderables.md
 * RN15.2, RN15.7) with its old codes and its legacy place under
 * {@code DataFormElement}; a production kind with the other form kinds
 * since V0073 (phase 3-2, {@code MetamodelConfiguration.STEP_3_KINDS}): the
 * form loader ({@code sciens.cyrodracs.form.FormLoader}) reads it.
 */
@ConfigKind(value = "EditabilityRule", legacyParent = "DataFormElement", fieldName = "editabilityRule")
public class EditabilityRule implements Coded {

    private Long id;
    private String code;
    @ConfigProperty(typeCode = "EditabilityExpressionRef", refersTo = ConfigProperty.EXPRESSION)
    private String expressionRef;
    private Long expressionRefNodeId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getExpressionRef() { return expressionRef; }
    public void setExpressionRef(String expressionRef) { this.expressionRef = expressionRef; }

    public Long getExpressionRefNodeId() { return expressionRefNodeId; }
    public void setExpressionRefNodeId(Long expressionRefNodeId) { this.expressionRefNodeId = expressionRefNodeId; }
}

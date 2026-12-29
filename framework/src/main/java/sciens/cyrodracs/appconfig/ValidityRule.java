package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * Decides whether the value of a form element is fine: a BOOLEAN_VALUE
 * expression on the whole record, true = valid (FC1, `validity.md` VR1).
 * A false result gives the expression's message
 * ({@code ValidityMessage.getMessage()}) or a standard text, and the
 * record is not saved.
 *
 * <p>Since phase 3-1 an annotated kind of the form tree (renderables.md
 * RN15.2, RN15.7) with its old codes and its legacy place under
 * {@code DataFormElement}; a production kind with the other form kinds
 * since V0073 (phase 3-2, {@code MetamodelConfiguration.STEP_3_KINDS}): the
 * form loader ({@code sciens.cyrodracs.form.FormLoader}) reads it.
 */
@ConfigKind(value = "ValidityRule", legacyParent = "DataFormElement", fieldName = "validityRule")
public class ValidityRule implements Coded {

    private Long id;
    private String code;
    @ConfigProperty(typeCode = "ValidityExpressionRef", refersTo = ConfigProperty.EXPRESSION)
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

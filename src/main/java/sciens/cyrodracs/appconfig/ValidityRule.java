package sciens.cyrodracs.appconfig;

/**
 * Decides whether the value of a form element is fine: a BOOLEAN_VALUE
 * expression on the whole record, true = valid (FC1, `validity.md` VR1).
 * A false result gives the expression's message
 * ({@code ValidityMessage.getMessage()}) or a standard text, and the
 * record is not saved.
 */
public class ValidityRule implements Coded {

    private Long id;
    private String code;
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

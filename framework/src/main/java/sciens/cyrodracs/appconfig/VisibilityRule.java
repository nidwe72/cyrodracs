package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.graphql.GraphQLInternal;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.PathValues;

/**
 * Shows a form element or a renderer piece only sometimes (renderables.md
 * RN3.1, parley P58 A). Two ways, exactly one per node:
 * <ul>
 *   <li><b>expression form</b> ({@link #getExpressionRef()}, type code
 *       {@code VisibilityExpressionRef}): the code of a central BOOLEAN_VALUE
 *       expression; today's form rules;</li>
 *   <li><b>path form</b> ({@link #getPath()} plus {@link #getNegate()}): shown
 *       when the record's value at the path is set (RN3.2), or not set with
 *       negate. Evaluated by {@link #pathHolds(Object)}.</li>
 * </ul>
 *
 * <p>An annotated kind of the metamodel (metamodel.md MM2) with its old codes.
 * Its type row keeps its legacy place under {@code DataFormElement} until step
 * 3 (P68 A, P69 A), while renderer pieces allow it as their child
 * {@code visibilityRule}. In the production registry since phase 1a-0 (type
 * rows of the path form: V0069). Form elements are still read by the
 * hand-written {@code AppConfigTreeBuilder}; forms evaluate the expression
 * form only, and the checker refuses the path form on a form element until
 * step 3 ({@code VISIBILITY_PATH_ON_FORM}, renderables.md RN3.4, P7 A). The
 * path form is not part of the GraphQL type yet.
 */
@ConfigKind(value = "VisibilityRule", legacyParent = "DataFormElement", fieldName = "visibilityRule")
public class VisibilityRule implements Coded {

    /** Which of the two ways a rule uses (RN3.1); {@link #NONE} and {@link #BOTH} are checker issues. */
    public enum Way { NONE, EXPRESSION, PATH, BOTH }

    private Long id;
    private String code;
    @ConfigProperty(typeCode = "VisibilityExpressionRef", refersTo = ConfigProperty.EXPRESSION)
    private String expressionRef;
    private Long expressionRefNodeId;
    @GraphQLInternal
    @ConfigProperty
    private String path;
    private Long pathNodeId;
    @GraphQLInternal
    @ConfigProperty(defaultValue = "false")
    private Boolean negate;
    private Long negateNodeId;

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

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public Long getPathNodeId() { return pathNodeId; }
    public void setPathNodeId(Long pathNodeId) { this.pathNodeId = pathNodeId; }

    public Boolean getNegate() { return negate; }
    public void setNegate(Boolean negate) { this.negate = negate; }

    public Long getNegateNodeId() { return negateNodeId; }
    public void setNegateNodeId(Long negateNodeId) { this.negateNodeId = negateNodeId; }

    /** The way this rule uses (RN3.1: exactly one per node). */
    public Way way() {
        boolean expression = expressionRef != null;
        boolean byPath = path != null;
        if (expression && byPath) return Way.BOTH;
        if (expression) return Way.EXPRESSION;
        return byPath ? Way.PATH : Way.NONE;
    }

    /**
     * The path form on a record (RN3.2): the value at the path is set (a text,
     * number or other value not NULL, a yes/no true, a list with items), turned
     * round by negate. The one implementation on the server; the browser never
     * copies it.
     *
     * @throws IllegalStateException    when the rule has no path
     * @throws IllegalArgumentException when a part of the path is not a property of the record
     */
    public boolean pathHolds(Object record) {
        if (path == null) throw new IllegalStateException("Visibility rule '" + code + "' has no path");
        boolean set = PathValues.isSet(PathValues.valueAt(record, path));
        return Boolean.TRUE.equals(negate) != set;
    }
}

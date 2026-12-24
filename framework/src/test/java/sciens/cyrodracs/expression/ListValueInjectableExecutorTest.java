package sciens.cyrodracs.expression;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A LIST_VALUE expression gives its list as it is, for the operator IN of a filter (bug fix FB8). */
class ListValueInjectableExecutorTest {

    private final InjectableExecutor executor = new InjectableExecutor();

    @BeforeEach
    void readOnlyTransaction() { ReadOnlyTx.begin(); }

    @AfterEach
    void endTransaction() { ReadOnlyTx.end(); }

    @Test
    void theListComesBackUnjoinedSoAValueMayHoldAComma() {
        List<String> result = executor.executeList(listSnippet("withComma",
                "List v = new ArrayList(); v.add(\"Berger, Linz\"); v.add(Long.valueOf(2)); setResult(v);"), context());
        assertEquals(List.of("Berger, Linz", "2"), result);
    }

    @Test
    void noResultAndNullAreAnEmptyList() {
        assertEquals(List.of(), executor.executeList(listSnippet("noResult", "int x = 1;"), context()));
        assertEquals(List.of(), executor.executeList(listSnippet("nullResult", "setResult(null);"), context()));
    }

    @Test
    void aNonListExpressionIsRefused() {
        Expression expr = listSnippet("scalar", "setResult(\"1\");");
        expr.setBaseClass(InjectableBaseClass.SCALAR_VALUE);
        assertThrows(IllegalStateException.class, () -> executor.executeList(expr, context()));
    }

    @Test
    void isListValueOnlyForInjectableListExpressions() {
        assertTrue(ExpressionResolver.isListValue(listSnippet("l", "setResult(null);")));
        Expression path = new Expression();
        path.setType(ExpressionType.CONTEXT_PATH);
        path.setBaseClass(InjectableBaseClass.LIST_VALUE);
        assertFalse(ExpressionResolver.isListValue(path));
        Expression scalar = listSnippet("s", "setResult(\"1\");");
        scalar.setBaseClass(InjectableBaseClass.SCALAR_VALUE);
        assertFalse(ExpressionResolver.isListValue(scalar));
    }

    private Expression listSnippet(String code, String body) {
        Expression expr = new Expression();
        expr.setCode(code);
        expr.setType(ExpressionType.INJECTABLE_SNIPPET);
        expr.setBaseClass(InjectableBaseClass.LIST_VALUE);
        expr.setExpression(body);
        return expr;
    }

    private ExpressionContext context() {
        ExpressionContext ctx = new ExpressionContext();
        ctx.put("formState", Map.of());
        return ctx;
    }
}

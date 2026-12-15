package sciens.cyrodracs.expression;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BooleanInjectableExecutorTest {

    private final InjectableExecutor executor = new InjectableExecutor();

    /** Expressions only run in a read-only transaction; simulated here. */
    @BeforeEach
    void readOnlyTransaction() { ReadOnlyTx.begin(); }

    @AfterEach
    void endTransaction() { ReadOnlyTx.end(); }

    @Test
    void snippetReturnsTrue() {
        Expression expr = booleanSnippet("alwaysTrue", "setResult(true);");
        ExpressionContext ctx = emptyContext();

        Boolean result = executor.executeBoolean(expr, ctx);

        assertTrue(result);
    }

    @Test
    void snippetReturnsFalse() {
        Expression expr = booleanSnippet("alwaysFalse", "setResult(false);");
        ExpressionContext ctx = emptyContext();

        Boolean result = executor.executeBoolean(expr, ctx);

        assertFalse(result);
    }

    @Test
    void snippetReadsFormState() {
        Expression expr = booleanSnippet("checkProducer",
                "String val = getInjectionContext().getFormValue(\"producer\");\n"
              + "setResult(val != null && !val.isEmpty());");

        ExpressionContext withProducer = contextWithFormState(Map.of("producer", "5"));
        assertTrue(executor.executeBoolean(expr, withProducer));

        ExpressionContext withoutProducer = contextWithFormState(Map.of());
        assertFalse(executor.executeBoolean(expr, withoutProducer));
    }

    @Test
    void throwsWhenNotBooleanInjectable() {
        Expression expr = new Expression();
        expr.setCode("notBoolean");
        expr.setType(ExpressionType.INJECTABLE_SNIPPET);
        expr.setBaseClass(InjectableBaseClass.SCALAR_VALUE);
        expr.setExpression("setResult(\"hello\");");

        ExpressionContext ctx = emptyContext();

        assertThrows(IllegalStateException.class,
                () -> executor.executeBoolean(expr, ctx));
    }

    private Expression booleanSnippet(String code, String body) {
        Expression expr = new Expression();
        expr.setCode(code);
        expr.setType(ExpressionType.INJECTABLE_SNIPPET);
        expr.setBaseClass(InjectableBaseClass.BOOLEAN_VALUE);
        expr.setExpression(body);
        return expr;
    }

    private ExpressionContext emptyContext() {
        return contextWithFormState(Map.of());
    }

    private ExpressionContext contextWithFormState(Map<String, String> formState) {
        ExpressionContext ctx = new ExpressionContext();
        ctx.put("formState", formState);
        return ctx;
    }

    // ── Validity (FC1, validity.md VR2) ──────────────────────────────

    @Test
    void aSnippetHasNoMessageOfItsOwn() {
        ValidityOutcome outcome = executor.executeValidity(booleanSnippet("vrSnippet", "setResult(false);"),
                emptyContext());
        assertEquals(Boolean.FALSE, outcome.valid());
        assertNull(outcome.message(), "null = the standard text");
    }

    @Test
    void aClassBodyGivesItsMessage() {
        Expression expr = new Expression();
        expr.setCode("vrClass");
        expr.setType(ExpressionType.INJECTABLE_CLASS);
        expr.setBaseClass(InjectableBaseClass.BOOLEAN_VALUE);
        expr.setExpression("@Override public void execute() { setResult(false); }"
                + " @Override public String getMessage() { return \"Too early.\"; }");
        ValidityOutcome outcome = executor.executeValidity(expr, emptyContext());
        assertEquals(new ValidityOutcome(false, "Too early."), outcome);
    }

    @Test
    void noResultIsNull() {
        assertNull(executor.executeValidity(booleanSnippet("vrNoResult", "int x = 1;"), emptyContext()).valid());
    }
}

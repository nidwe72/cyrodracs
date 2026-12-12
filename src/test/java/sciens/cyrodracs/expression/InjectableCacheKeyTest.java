package sciens.cyrodracs.expression;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Bug-fix plan B1: a changed expression is compiled again without a restart. */
class InjectableCacheKeyTest {

    private static Expression snippet(String body) {
        Expression e = new Expression();
        e.setCode("isNew");
        e.setType(ExpressionType.INJECTABLE_SNIPPET);
        e.setBaseClass(InjectableBaseClass.BOOLEAN_VALUE);
        e.setExpression(body);
        return e;
    }

    @Test
    void keyChangesWithTheBody() {
        assertNotEquals(InjectableExecutor.cacheKey(snippet("setResult(true);")),
                InjectableExecutor.cacheKey(snippet("setResult(false);")));
        assertEquals(InjectableExecutor.cacheKey(snippet("setResult(true);")),
                InjectableExecutor.cacheKey(snippet("setResult(true);")));
    }

    @Test
    void changedBodyGivesTheNewResult() {
        ReadOnlyTx.begin();
        try {
            changedBody();
        } finally {
            ReadOnlyTx.end();
        }
    }

    private void changedBody() {
        InjectableExecutor executor = new InjectableExecutor();
        assertEquals(Boolean.TRUE, executor.executeBoolean(snippet("setResult(true);"), new ExpressionContext()));
        assertEquals(Boolean.FALSE, executor.executeBoolean(snippet("setResult(false);"), new ExpressionContext()));
    }
}

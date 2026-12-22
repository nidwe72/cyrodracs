package sciens.cyrodracs.expression;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.InjectableBaseClass;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The runner's contract (bug-fix plan B4): read-only transactions only, time limit, bounded threads. */
class ExpressionContractTest {

    private final InjectableExecutor executor = new InjectableExecutor();

    @AfterEach
    void endTransaction() { ReadOnlyTx.end(); }

    @Test
    void refusesToRunOutsideAReadOnlyTransaction() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> executor.executeBoolean(snippet("plain", "setResult(true);"), context()));
        assertTrue(e.getMessage().contains("'plain'") && e.getMessage().contains("read-only"), e.getMessage());
    }

    @Test
    void refusesToRunInAWriteTransaction() {
        org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThrows(IllegalStateException.class,
                () -> executor.executeBoolean(snippet("inWrite", "setResult(true);"), context()));
    }

    @Test
    void aSlowExpressionIsStoppedAndNamed() {
        ReadOnlyTx.begin();
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> executor.executeBoolean(snippet("slow", busyFor(400)), context()));
        assertTrue(e.getMessage().contains("'slow'") && e.getMessage().contains("ms"), e.getMessage());
    }

    @Test
    void whenAllThreadsAreBusyTheNextExpressionFailsAtOnce() {
        ReadOnlyTx.begin();
        // Busy loops that ignore interrupts keep their threads after the time limit
        List<RuntimeException> timeouts = new ArrayList<>();
        for (int i = 0; i < InjectableExecutor.POOL_SIZE; i++) {
            timeouts.add(assertThrows(RuntimeException.class,
                    () -> executor.executeBoolean(snippet("loop", busyFor(1500)), context())));
        }
        long start = System.currentTimeMillis();
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> executor.executeBoolean(snippet("next", "setResult(true);"), context()));
        assertTrue(e.getMessage().contains("busy") && e.getMessage().contains("'next'"), e.getMessage());
        assertTrue(System.currentTimeMillis() - start < InjectableExecutor.TIMEOUT_MS, "fails without waiting");
    }

    private static String busyFor(long ms) {
        return "long end = System.currentTimeMillis() + " + ms + "L;\n"
             + "while (System.currentTimeMillis() < end) { }\n"
             + "setResult(true);";
    }

    private static Expression snippet(String code, String body) {
        Expression expr = new Expression();
        expr.setCode(code);
        expr.setType(ExpressionType.INJECTABLE_SNIPPET);
        expr.setBaseClass(InjectableBaseClass.BOOLEAN_VALUE);
        expr.setExpression(body);
        return expr;
    }

    private static ExpressionContext context() {
        ExpressionContext ctx = new ExpressionContext();
        ctx.put("formState", Map.of());
        return ctx;
    }
}

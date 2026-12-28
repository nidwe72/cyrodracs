package sciens.cyrodracs.renderer;

/**
 * The time budget of one render call (renderables.md RN6.4, parley P26 A,
 * P39 A; phase 1b-5): a page of a list, or one select, title or breadcrumb.
 * Java pieces and expression rules of the call run while it lasts; once it
 * has run out, the remaining ones give error pieces at once ("page budget
 * used up"); compiling an expression is left out of it. A caller that sees its request dropped (e.g. a closed
 * connection) calls {@link #cancel()}: the rest of the budget is cancelled.
 * Used by one request thread.
 */
public final class RenderBudget {

    private final long budgetMs;
    private long deadline;
    private volatile boolean cancelled;
    private boolean exhaustionLogged;

    /** A budget of this many milliseconds from now. */
    public RenderBudget(long budgetMs) {
        this.budgetMs = budgetMs;
        this.deadline = System.nanoTime() + budgetMs * 1_000_000L;
    }

    /** The whole budget in milliseconds. */
    public long budgetMs() { return budgetMs; }

    /** Milliseconds left; 0 when used up or cancelled. */
    public long remainingMs() {
        if (cancelled) return 0;
        long left = (deadline - System.nanoTime()) / 1_000_000L;
        return Math.max(0, left);
    }

    /**
     * Leaves time out of the budget: compiling an expression (once, in the
     * request thread, then cached) does not count against the page's Java
     * pieces (decided while building 1b-5).
     */
    void exclude(long nanos) {
        if (nanos > 0) deadline += nanos;
    }

    /** Cancels the rest of the budget (the request was dropped). */
    public void cancel() { cancelled = true; }

    public boolean isCancelled() { return cancelled; }

    /** True the first time it is asked: the pool logs its exhaustion once per call. */
    boolean firstExhaustion() {
        if (exhaustionLogged) return false;
        exhaustionLogged = true;
        return true;
    }
}

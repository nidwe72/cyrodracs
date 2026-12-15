package sciens.cyrodracs.expression;

public abstract class BooleanInjectable implements IInjectable, ValidityMessage {

    private InjectionContext injectionContext;
    private Boolean result;

    public abstract void execute();

    final void setInjectionContext(InjectionContext ctx) {
        this.injectionContext = ctx;
    }

    protected InjectionContext getInjectionContext() {
        return injectionContext;
    }

    protected void setResult(boolean value) {
        this.result = value;
    }

    public final Boolean getResult() { return result; }

    /** No message of its own: the standard text (FC1, `validity.md` VR2). */
    @Override
    public String getMessage() { return null; }
}

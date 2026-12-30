package sciens.cyrodracs.appconfig.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.expression.ExpressionContext;
import sciens.cyrodracs.expression.ExpressionResolver;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Is a form element shown for a record (`validity.md` VR5; renderables.md
 * RN3.4, RN10; phase 3-6)? Taken out of {@link DataFormPersistenceService}
 * in phase D2a (formDesigner.md DS4.19, DS4.20; behaviour unchanged), so the
 * save, the question "stored records a step would hurt"
 * ({@code StepHurtService}) and the writer of two pieces on one value read
 * one rule.
 */
@Component
public class VisibilityEvaluator {

    private static final Logger log = LoggerFactory.getLogger(VisibilityEvaluator.class);

    private ExpressionResolver expressionResolver;

    public VisibilityEvaluator() {}

    /** For a caller without Spring (a service built by hand). */
    public VisibilityEvaluator(ExpressionResolver expressionResolver) {
        this.expressionResolver = expressionResolver;
    }

    @Autowired(required = false)
    public void setExpressionResolver(ExpressionResolver expressionResolver) {
        this.expressionResolver = expressionResolver;
    }

    /**
     * The element's own rule, in the expression or the path form, and the
     * rules of the containers around it (a hidden container hides everything
     * inside it): false when one says hidden, null when one cannot decide
     * (the save is blocked), else true. A rule with no way or both ways is
     * not evaluated (the checker reports it).
     */
    public Boolean visible(DataForm form, DataFormElement element, Object record, ExpressionContext ctx) {
        List<VisibilityRule> rules = new ArrayList<>(element.getContainerRules());
        if (element.getVisibilityRule() != null) rules.add(element.getVisibilityRule());
        return allHold(rules, record, ctx, form.getCode(), element.getCode());
    }

    /** {@link #visible} for a list of rules: false when one is false, null when one cannot decide, else true. */
    public Boolean allHold(List<VisibilityRule> rules, Object record, ExpressionContext ctx, String formCode,
                           String elementCode) {
        boolean undecided = false;
        for (VisibilityRule rule : rules) {
            if (!evaluable(rule)) continue;
            Boolean holds = holds(rule, record, ctx, formCode, elementCode);
            if (Boolean.FALSE.equals(holds)) return false;
            if (holds == null) undecided = true;
        }
        return undecided ? null : true;
    }

    /** A rule with exactly one way (an expression or a path); others are not evaluated. */
    public static boolean evaluable(VisibilityRule rule) {
        return (rule.getExpressionRef() != null) != (rule.getPath() != null);
    }

    /**
     * Does {@code rule} say "shown" for {@code record}? Null when it cannot
     * decide (a failing expression, no expression resolver) or has no single way.
     */
    public Boolean holds(VisibilityRule rule, Object record, ExpressionContext ctx, String formCode, String elementCode) {
        if (rule.getExpressionRef() != null && rule.getPath() == null) {
            return run(formCode, elementCode, () -> expressionResolver.resolveBoolean(rule.getExpressionRef(), ctx));
        }
        if (rule.getPath() != null && rule.getExpressionRef() == null) {
            return run(formCode, elementCode, () -> rule.pathHolds(record));
        }
        return null;
    }

    /** Runs a rule; a failure counts as "no answer" (null), logged with its cause. */
    private <T> T run(String formCode, String elementCode, Supplier<T> rule) {
        if (expressionResolver == null) return null;
        try {
            return rule.get();
        } catch (RuntimeException e) {
            log.warn("Form '{}', element '{}': visibility rule could not be checked: {}", formCode, elementCode,
                    e.getMessage());
            return null;
        }
    }
}

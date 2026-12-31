package sciens.cyrodracs.appconfig.service;

import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * A piece's visibility rule on the configuration <b>rows</b>
 * (formDesigner.md DS4.3; phase D3a, item a0): wrap, unwrap and the rule
 * tidy-up work on rows, not on the built model
 * ({@code StepHurtService.same} compares built {@code VisibilityRule}s).
 * A rule row ({@code VisibilityRule}) holds a {@code VisibilityExpressionRef}
 * (by expression) or a {@code VisibilityRulePath} (path form, RN3.4), and a
 * {@code VisibilityRuleNegate} ("not").
 */
public final class RuleRows {

    static final String RULE = "VisibilityRule";
    static final String EXPRESSION = "VisibilityExpressionRef";
    static final String PATH = "VisibilityRulePath";
    static final String NEGATE = "VisibilityRuleNegate";

    private RuleRows() {}

    /** A rule by its content: an expression or a path, and "not". */
    public record RuleKey(String expression, String path, boolean not) {
        /** The path's first field: the trigger of a path-form rule (null for a rule by expression). */
        public String pathField() {
            if (path == null) return null;
            int dot = path.indexOf('.');
            return dot < 0 ? path : path.substring(0, dot);
        }
    }

    /** The rule row of {@code piece} (the newest when several exist), or null. */
    public static AppConfigObjectEntity ruleRow(AppConfigObjectRepository repo, AppConfigObjectEntity piece) {
        return newest(repo, piece, RULE);
    }

    /** The rule of {@code piece}, or null when it has none (or an empty rule row). */
    public static RuleKey of(AppConfigObjectRepository repo, AppConfigObjectEntity piece) {
        AppConfigObjectEntity rule = ruleRow(repo, piece);
        if (rule == null) return null;
        String expression = code(newest(repo, rule, EXPRESSION));
        String path = code(newest(repo, rule, PATH));
        if (expression == null && path == null) return null;
        String negate = code(newest(repo, rule, NEGATE));
        return new RuleKey(expression, path, "true".equalsIgnoreCase(negate));
    }

    /** The same rule (D2-7): same expression or path and the same "not"; never for a missing rule. */
    public static boolean same(RuleKey a, RuleKey b) {
        return a != null && b != null && Objects.equals(a.expression(), b.expression())
                && Objects.equals(a.path(), b.path()) && a.not() == b.not();
    }

    /** The rule in the admin's words: "isOrganisation", "not newsletter". */
    public static String name(RuleKey r) {
        if (r == null) return null;
        String what = r.expression() != null ? r.expression() : r.path();
        return (r.not() ? "not " : "") + what;
    }

    /**
     * Writes {@code rule} onto {@code piece}: a row {@code <piece>_visibility}
     * (the demo's convention) with its value rows. The piece must have no rule row.
     */
    public static void write(AppConfigObjectRepository repo, AppConfigTypeRepository types,
                             AppConfigObjectEntity piece, RuleKey rule) {
        AppConfigObjectEntity row = row(types, RULE, piece.getCode() + "_visibility", piece);
        repo.save(row);
        if (rule.expression() != null) repo.save(row(types, EXPRESSION, rule.expression(), row));
        if (rule.path() != null) repo.save(row(types, PATH, rule.path(), row));
        if (rule.not()) repo.save(row(types, NEGATE, "true", row));
    }

    private static AppConfigObjectEntity row(AppConfigTypeRepository types, String type, String code,
                                             AppConfigObjectEntity parent) {
        AppConfigObjectEntity r = new AppConfigObjectEntity();
        r.setType(types.findByCode(type).orElseThrow(() -> new IllegalStateException("Unknown type code: " + type)));
        r.setCode(code);
        r.setParentObject(parent);
        return r;
    }

    private static AppConfigObjectEntity newest(AppConfigObjectRepository repo, AppConfigObjectEntity parent,
                                                String type) {
        List<AppConfigObjectEntity> rows = repo.findByParentObject(parent).stream()
                .filter(c -> c.getType() != null && type.equals(c.getType().getCode()))
                .sorted(Comparator.comparing(AppConfigObjectEntity::getId)).toList();
        return rows.isEmpty() ? null : rows.get(rows.size() - 1);
    }

    private static String code(AppConfigObjectEntity row) {
        return row == null || row.getCode() == null || row.getCode().isBlank() ? null : row.getCode();
    }
}

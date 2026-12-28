package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.renderer.format.Format;

import java.text.DecimalFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The checker's rules for a loaded renderer tree (renderables.md RN2.3,
 * RN2.7) that the descriptors cannot express. Which kinds may hang where is
 * the registry's part (allowed children, metamodel.md MM4): a block below an
 * {@link OptionalGroup} or an {@code EntityRenderer} below a renderer is
 * reported by the loader ({@code UNKNOWN_CHILD}).
 *
 * <ul>
 *   <li>{@code GROUP_WITHOUT_VALUE}: an optional group without any value piece
 *       (parley P35 A), unless it has its own visibility rule;</li>
 *   <li>{@code INVALID_PATTERN}: a pattern that its format cannot read, on a
 *       Field, a Range or a Text placeholder (RN2.7: rejected on save);</li>
 *   <li>{@code UNKNOWN_FORMAT}: a Text placeholder naming no format (also in
 *       a display leaf's words);</li>
 *   <li>display leaves (RN2.2, phase 1b-1): {@code DISPLAY_NO_WORD} (neither
 *       words nor a path: never drawn), {@code DISPLAY_TWO_WORDS} (both; the
 *       path wins);</li>
 *   <li>codes and boxes (RN5, RN14.2, phase 1b-2): {@code DUPLICATE_CODE} (a
 *       code of a piece, layout or hints node taken twice in one renderer;
 *       visibility rules are not counted), {@code HELPER_CODE} (a layout node
 *       not coded {@code <owner>_layout}, a hints node not
 *       {@code <child>_hints}), {@code EMPTY_BOX}, {@code HINT_ON_INLINE}
 *       (hints on a word piece, ignored, RN2.9), {@code IGNORED_HINT} and
 *       {@code IGNORED_SETTING} (alignment baseline under or on a
 *       VBoxLayout);</li>
 *   <li>visibility rules (RN3.1, parley P58 A): {@code VISIBILITY_NO_WAY} (a
 *       rule with neither a path nor an expression), {@code VISIBILITY_TWO_WAYS}
 *       (both), {@code VISIBILITY_EXPRESSION_LATER} (the expression form on a
 *       renderer piece, which comes with step 1b; step 1a has the path form
 *       only, RN11).</li>
 * </ul>
 *
 * Every issue is a warning on the piece's row and names the renderer and the
 * piece by their codes. Called by {@code ConfigIntegrityChecker} for every
 * renderer since phase 1a-0.
 */
public final class RendererChecks {

    private RendererChecks() {}

    /** The issues of one renderer's tree. */
    public static List<ConfigIssue> check(EntityRenderer renderer) {
        List<ConfigIssue> issues = new ArrayList<>();
        Map<String, String> codes = new HashMap<>();
        checkLayout(renderer, renderer.getCode(), renderer.getLayout(), codes, issues);
        if (renderer.getChildren() != null) {
            renderer.getChildren().forEach(p -> checkPiece(renderer, p, renderer.layoutOrDefault(), codes, issues));
        }
        return issues;
    }

    /** A layout node: its code ({@code <owner>_layout}, unique) and settings it ignores. */
    private static void checkLayout(EntityRenderer renderer, String owner, ILayout layout, Map<String, String> codes,
                                    List<ConfigIssue> issues) {
        if (layout == null) return;
        Long id = layout instanceof BoxLayout b ? b.getId() : null;
        String what = "Renderer '" + renderer.getCode() + "', layout '" + layout.getCode() + "' of '" + owner + "'";
        helperCode(renderer, id, what, layout.getCode(), owner + "_layout", codes, issues);
        if (layout instanceof VBoxLayout v && v.getAlignment() == Alignment.baseline) {
            issues.add(ConfigIssue.warning("IGNORED_SETTING", id, what
                    + ": alignment baseline means something only in an HBoxLayout; a VBoxLayout ignores it"));
        }
    }

    private static void helperCode(EntityRenderer renderer, Long id, String what, String code, String expected,
                                   Map<String, String> codes, List<ConfigIssue> issues) {
        if (!expected.equals(code)) {
            issues.add(ConfigIssue.warning("HELPER_CODE", id, what + ": its code should be '" + expected
                    + "' (the owner's code, RN14.2)"));
        }
        unique(renderer, id, what, code, codes, issues);
    }

    /** RN5: a code is unique within its renderer (pieces, layout and hint nodes; not visibility rules). */
    private static void unique(EntityRenderer renderer, Long id, String what, String code, Map<String, String> codes,
                               List<ConfigIssue> issues) {
        if (code == null) return;
        String other = codes.putIfAbsent(code, what);
        if (other != null) {
            issues.add(ConfigIssue.warning("DUPLICATE_CODE", id, what + ": the code '" + code
                    + "' is taken in renderer '" + renderer.getCode() + "' (" + other + ")"));
        }
    }

    private static void checkPiece(EntityRenderer renderer, IPiece piece, ILayout parentLayout,
                                   Map<String, String> codes, List<ConfigIssue> issues) {
        unique(renderer, idOf(piece), where(renderer, piece), piece.getCode(), codes, issues);
        checkRule(renderer, piece, issues);
        checkHints(renderer, piece, parentLayout, codes, issues);
        if (piece instanceof DisplayPiece d) {
            boolean words = d.getWords() != null;
            boolean path = d.getPath() != null;
            if (!words && !path) {
                issues.add(ConfigIssue.warning("DISPLAY_NO_WORD", idOf(piece), where(renderer, piece)
                        + ": it has neither words nor a path, so it is never drawn"));
            } else if (words && path) {
                issues.add(ConfigIssue.warning("DISPLAY_TWO_WORDS", idOf(piece), where(renderer, piece)
                        + ": it has words and a path; a display leaf uses exactly one of them (the path wins)"));
            }
            if (path) checkPattern(renderer, piece, d.getFormat(), d.getPattern(), "its pattern", issues);
            if (words) checkPlaceholders(renderer, piece, Text.parse(d.getWords()), issues);
        } else if (piece instanceof FormattedPiece f) {
            checkPattern(renderer, piece, f.getFormat(), f.getPattern(), "its pattern", issues);
        } else if (piece instanceof Text text) {
            checkPlaceholders(renderer, piece, text.parts(), issues);
        } else if (piece instanceof OptionalGroup group) {
            if (!group.hasValuePiece() && !hasOwnRule(group)) {
                issues.add(ConfigIssue.warning("GROUP_WITHOUT_VALUE", idOf(piece), where(renderer, piece)
                        + ": the optional group holds no value piece (Field, Range, Text with placeholders)"
                        + " and has no visibility rule, so it would never disappear"));
            }
            if (group.getChildren() != null) {
                group.getChildren().forEach(c -> checkPiece(renderer, c, parentLayout, codes, issues));
            }
        } else if (piece instanceof Box box) {
            checkLayout(renderer, box.getCode(), box.getLayout(), codes, issues);
            if (box.getChildren() == null || box.getChildren().isEmpty()) {
                issues.add(ConfigIssue.warning("EMPTY_BOX", idOf(piece), where(renderer, piece)
                        + ": the box has no children, so it is never drawn"));
            } else {
                box.getChildren().forEach(c -> checkPiece(renderer, c, box.layoutOrDefault(), codes, issues));
            }
        }
    }

    /** Hints (RN4, RN14.2): code {@code <child>_hints}, not on inline pieces, nothing the parent's layout ignores. */
    private static void checkHints(EntityRenderer renderer, IPiece piece, ILayout parentLayout,
                                   Map<String, String> codes, List<ConfigIssue> issues) {
        if (!(piece instanceof AbstractPiece a) || a.getHints() == null) return;
        ILayoutHints hints = a.getHints();
        Long id = hints instanceof LayoutHints h ? h.getId() : null;
        String what = where(renderer, piece) + ": its hints '" + hints.getCode() + "'";
        helperCode(renderer, id, what, hints.getCode(), piece.getCode() + "_hints", codes, issues);
        if (piece instanceof IInlinePiece) {
            issues.add(ConfigIssue.warning("HINT_ON_INLINE", id, what
                    + " are ignored: layouts and hints act on blocks only, a word piece is part of a text run (RN2.9)"));
        } else if (hints.getAlignment() == Alignment.baseline && parentLayout instanceof VBoxLayout) {
            issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                    + ": alignment baseline is ignored by the parent's VBoxLayout"));
        }
    }

    private static void checkPlaceholders(EntityRenderer renderer, IPiece piece, List<Text.Part> parts,
                                          List<ConfigIssue> issues) {
        for (Text.Part part : parts) {
            if (!(part instanceof Text.Placeholder p)) continue;
            Format format = p.format();
            if (format == null) {
                issues.add(ConfigIssue.warning("UNKNOWN_FORMAT", idOf(piece), where(renderer, piece)
                        + ": the placeholder {" + p.path() + ":" + p.formatName() + "} names no format"));
            } else {
                checkPattern(renderer, piece, format, p.pattern(), "the pattern of {" + p.path() + "}", issues);
            }
        }
    }

    /** The piece has its own visibility rule: then the rule decides, not the group's value pieces (RN2.3). */
    static boolean hasOwnRule(IPiece piece) {
        return piece instanceof AbstractPiece a && a.getVisibilityRule() != null;
    }

    private static void checkRule(EntityRenderer renderer, IPiece piece, List<ConfigIssue> issues) {
        if (!(piece instanceof AbstractPiece a) || a.getVisibilityRule() == null) return;
        VisibilityRule rule = a.getVisibilityRule();
        String where = where(renderer, piece) + ": the visibility rule '" + rule.getCode() + "'";
        switch (rule.way()) {
            case NONE -> issues.add(ConfigIssue.warning("VISIBILITY_NO_WAY", rule.getId(),
                    where + " has neither a path nor an expression"));
            case BOTH -> issues.add(ConfigIssue.warning("VISIBILITY_TWO_WAYS", rule.getId(),
                    where + " has a path and an expression; a rule uses exactly one of them"));
            case EXPRESSION -> issues.add(ConfigIssue.warning("VISIBILITY_EXPRESSION_LATER", rule.getId(),
                    where + " refers to the expression '" + rule.getExpressionRef()
                    + "'; renderer pieces take only the path form until step 1b"));
            case PATH -> { }
        }
    }

    private static void checkPattern(EntityRenderer renderer, IPiece piece, Format format, String pattern,
                                     String what, List<ConfigIssue> issues) {
        if (pattern == null || format == null) return;
        try {
            if (format.takesNumberPattern()) {
                new DecimalFormat(pattern);
            } else if (format.takesDateTimePattern()) {
                DateTimeFormatter.ofPattern(pattern);
            }
        } catch (IllegalArgumentException e) {
            issues.add(ConfigIssue.warning("INVALID_PATTERN", idOf(piece), where(renderer, piece) + ": " + what
                    + " '" + pattern + "' is not a valid " + format.name() + " pattern (" + e.getMessage() + ")"));
        }
    }

    private static Long idOf(IPiece piece) {
        return piece instanceof AbstractPiece a ? a.getId() : null;
    }

    private static String where(EntityRenderer renderer, IPiece piece) {
        return "Renderer '" + renderer.getCode() + "', " + piece.getClass().getSimpleName() + " '" + piece.getCode() + "'";
    }
}

package sciens.cyrodracs.renderer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The result of a render call (renderables.md RN1.1, RN8): the filled tree.
 * A filled node carries its kind, its code, its own values (layout values,
 * a display leaf's tone) and its children in order. A
 * child is either a <b>text run</b>, a plain {@code String} (neighbouring
 * inline pieces joined into one text, RN2.9), or a filled block node (from
 * step 1b: Badge, Box …).
 *
 * <p>JSON ({@link #toJson()}, the web app draws it from phase 1a-4):
 * <pre>
 * {"v": 1, "kind": "EntityRenderer", "code": "eventCaption",
 *  "children": ["Jazz Nights · 2026"]}
 * </pre>
 * {@code v} only on the root (the stable format's version, P6 A); a text
 * run is a JSON string (no spans until links are built, P54 A); a block is
 * an object of the same shape without {@code v}; values sit beside
 * {@code kind} and {@code code}. Within version 1 changes only add.
 */
public final class Filled {

    /** The spacer kinds (RN2.3): they give nothing in plain text and do not make a tree "more than text" (RN8). */
    public static final java.util.Set<String> SPACER_KINDS = java.util.Set.of("Stretch", "Spacing");

    /**
     * The kind of the framework's error piece (renderables.md RN2.8, RN6.4,
     * RN12; phase 1b-3): a small marker {@code "⚠ <code>"} in place of a piece
     * that could not be drawn (a Ref cycle, a missing renderer); it gives
     * {@code "?"} in the plain string (RN7.2). A block; not a configured kind.
     */
    public static final String ERROR_KIND = "Error";
    /** What an error piece gives in the plain string (RN7.2). */
    public static final String ERROR_PLAIN = "?";

    /**
     * The record a node was drawn for when it came from a Ref (renderables.md
     * RN8: pieces from a Ref or an Each keep the record's entity type and id,
     * so links and hover cards stay possible later). Server side only: not
     * part of the JSON until links are built (P54 A, P6 A).
     */
    public record Origin(String entityType, Object id) {}

    /**
     * The transport kind of a text run with roles (renderables.md RN8, RN14.7,
     * parley P84 A; phase R2B): {@code {"kind": "run", "spans": [{"text":
     * "Chess open", "role": "title"}, {"text": " · "}]}}; a span without
     * {@code role} is body. Not a configured kind (lower case); it has no
     * {@code children}. Its plain string joins the spans without a separator.
     */
    public static final String RUN_KIND = "run";

    /** The version of the JSON shape (RN8, P6 A). */
    public static final int VERSION = 1;
    /** The visible separator between a text run and a block in the plain string (RN7.2). */
    public static final String PLAIN_SEPARATOR = " \u00b7 ";

    private final String kind;
    private final String code;
    private final Map<String, Object> values;
    private final List<Object> children;
    private final boolean inPlain;
    private final Origin origin;
    /** The node's own plain string when its children do not give it by the layout rule (an Each, RN7.2), else null. */
    private final String plainText;

    /**
     * @param values   the node's own values (kept in order; may be empty)
     * @param children text runs ({@code String}) and blocks ({@code Filled}); empty runs are dropped
     */
    public Filled(String kind, String code, Map<String, Object> values, List<?> children) {
        this(kind, code, values, children, true);
    }

    /**
     * @param inPlain false: the node is drawn but gives nothing in the plain
     *                string (a display leaf set to "left out", RN2.2, RN7.2);
     *                not part of the JSON (the browser draws, the server flattens)
     */
    public Filled(String kind, String code, Map<String, Object> values, List<?> children, boolean inPlain) {
        this(kind, code, values, children, inPlain, null, null);
    }

    private Filled(String kind, String code, Map<String, Object> values, List<?> children, boolean inPlain,
                   Origin origin, String plainText) {
        this.inPlain = inPlain;
        this.origin = origin;
        this.plainText = plainText;
        this.kind = Objects.requireNonNull(kind);
        this.code = code;
        this.values = values == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(values));
        List<Object> kept = new ArrayList<>();
        if (children != null) {
            for (Object c : children) {
                if (c instanceof String s) {
                    if (!s.isEmpty()) kept.add(s);
                } else if (c instanceof Filled f) {
                    kept.add(f);
                } else {
                    throw new IllegalArgumentException("A filled child is a text run or a Filled node, not " + c);
                }
            }
        }
        this.children = Collections.unmodifiableList(kept);
    }

    public String getKind() { return kind; }
    public String getCode() { return code; }
    public Map<String, Object> getValues() { return values; }
    public List<Object> getChildren() { return children; }

    /** The record this node was drawn for when it came from a Ref (RN8), else null. */
    public Origin getOrigin() { return origin; }

    /** This node with the record it was drawn for (a Ref's splice, RN8); a node that has one keeps it (the innermost Ref wins). */
    public Filled withOrigin(Origin origin) {
        if (this.origin != null || origin == null) return this;
        return new Filled(kind, code, values, children, inPlain, origin, plainText);
    }

    /** This node with one more value (or a value replaced), e.g. a Separator's {@code direction} from its container (phase R2A). */
    public Filled withValue(String key, Object value) {
        Map<String, Object> next = new LinkedHashMap<>(values);
        next.put(key, value);
        return new Filled(kind, code, next, children, inPlain, origin, plainText);
    }

    /**
     * A node whose plain string is given instead of flattened from its
     * children (renderables.md RN7.2; phase 1b-4): an Each joins its items
     * with its separator ({@code ", "}) and ends with the more words, which the
     * layout rule ({@code " · "} between children) cannot know. Server side
     * only, like {@link #isInPlain()}.
     */
    public static Filled withOwnPlain(String kind, String code, Map<String, Object> values, List<?> children,
                                      String plain) {
        return new Filled(kind, code, values, children, true, null, plain == null ? "" : plain);
    }

    /**
     * A text run with roles (RN8, P84 A; phase R2B): the spans as
     * {@code {"text": …, "role": …}} maps (no role: body), in order; its plain
     * string is the spans' text joined.
     */
    public static Filled run(List<Map<String, Object>> spans) {
        StringBuilder plain = new StringBuilder();
        for (Map<String, Object> span : spans) plain.append(span.get("text"));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("spans", List.copyOf(spans));
        return new Filled(RUN_KIND, null, values, List.of(), true, null, plain.toString());
    }

    /** This node with other children (text runs and nodes), everything else kept (an Image's alt text filled in below it, phase R2B). */
    public Filled withChildren(List<?> children) {
        return new Filled(kind, code, values, children, inPlain, origin, plainText);
    }

    /** True for a run node with spans. */
    public boolean isRun() { return RUN_KIND.equals(kind); }

    /** This node drawn but left out of the plain string (an icon a Java piece returned is decorative, duck 15). */
    public Filled leftOutOfPlain() {
        return new Filled(kind, code, values, children, false, origin, plainText);
    }

    /** An error piece (RN2.8): the marker {@code "⚠ <code>"}, the message for the tooltip, {@code "?"} in plain text. */
    public static Filled error(String code, String message) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("message", message);
        return new Filled(ERROR_KIND, code, values, List.of("\u26a0 " + (code == null ? "" : code)));
    }

    /** True for an error piece. */
    public boolean isError() { return ERROR_KIND.equals(kind); }

    /**
     * True when the node holds one text run at most and no block but spacers
     * (Stretch, Spacing): then only the plain string travels (RN8, R16 B),
     * and the browser draws it.
     */
    public boolean isOnlyText() {
        return children.stream().filter(c -> c instanceof String).count() <= 1
                && children.stream().allMatch(c -> c instanceof String || isSpacer(c));
    }

    /** True for a filled Stretch or Spacing (RN2.3). */
    public static boolean isSpacer(Object child) {
        return child instanceof Filled f && SPACER_KINDS.contains(f.kind);
    }

    /** False when the node gives nothing in the plain string (RN7.2: a display leaf "left out"). */
    public boolean isInPlain() { return inPlain; }

    /**
     * The plain string (RN7.2), flattened from this tree (P55 A): every
     * layout joins its children in tree order with the visible separator
     * {@code " · "}, so a block stands after it and the run after a block
     * too ({@code Jazz · free · 2026}, renderables.md RN14.11, fixed in
     * phase 1b-1). The separator is not added after a part that already ends
     * with it nor before one that starts with it, and parts that give nothing
     * (a block left out of plain text, an empty block) leave no trace. An
     * empty tree gives an empty string.
     */
    public String plain() {
        if (!inPlain) return "";
        if (isError()) return ERROR_PLAIN;
        if (plainText != null) return plainText;
        StringBuilder out = new StringBuilder();
        for (Object c : children) {
            String part = c instanceof Filled f ? f.plain() : (String) c;
            if (part.isEmpty()) continue;
            if (out.length() > 0 && !endsWith(out, PLAIN_SEPARATOR) && !part.startsWith(PLAIN_SEPARATOR)) {
                out.append(PLAIN_SEPARATOR);
            }
            out.append(part);
        }
        return out.toString();
    }

    private static boolean endsWith(StringBuilder out, String suffix) {
        int from = out.length() - suffix.length();
        return from >= 0 && out.indexOf(suffix, from) == from;
    }

    /** The JSON shape of the root (with {@code "v": 1}), as maps, lists and strings for the GraphQL scalar {@code JSON}. */
    public Map<String, Object> toJson() {
        return json(true);
    }

    private Map<String, Object> json(boolean root) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (root) out.put("v", VERSION);
        out.put("kind", kind);
        if (code != null) out.put("code", code);
        out.putAll(values);
        List<Object> list = new ArrayList<>();
        for (Object c : children) list.add(c instanceof Filled f ? f.json(false) : c);
        if (!isRun()) out.put("children", list); // a run node carries spans, no children (RN8)
        return out;
    }

    @Override
    public String toString() {
        return toJson().toString();
    }
}

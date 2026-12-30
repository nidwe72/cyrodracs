package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.InjectableBaseClass;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.renderer.format.Format;

import java.text.DecimalFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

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
 *   <li>Refs (RN2.4, RN2.9, RN12; phase 1b-3), checked over all renderers by
 *       {@link #checkRefs}: {@code REF_UNKNOWN_RENDERER} (the named renderer
 *       does not exist), {@code REF_UNKNOWN_PATH} (the path is not a property
 *       of the renderer's entity type), {@code REF_WRONG_TYPE} (the target
 *       renderer's entity type is not the path's type), {@code REF_ROOT_LAYOUT}
 *       (the target root has a layout node: it has no effect inside a Ref,
 *       P36 A), {@code REF_BLOCK_IN_GROUP} (a Ref in an optional group whose
 *       target gives a block, P56 A) and {@code REF_CYCLE} (renderers that
 *       reach themselves through Refs; the runtime guard still holds, and a
 *       data chain such as {@code partOf → partOf} may be meant). Hints on a
 *       Ref are {@code IGNORED_HINT} until grid cells and form rows exist
 *       (P88 A, R2A/R2B), never {@code HINT_ON_INLINE};</li>
 *   <li>Each and reverse paths (RN2.4, RN3.2, RN12; phase 1b-4): in
 *       {@link #check}: {@code EACH_BAD_MAX} (a maximum below 1),
 *       {@code HELPER_CODE} of the empty slot ({@code <each>_empty}),
 *       {@code EMPTY_BOX} for an empty slot without children,
 *       {@code REVERSE_PATH_IN_VALUE} (a Field, Range, display leaf or Text
 *       placeholder on a reverse path: it gives a list, which only an Each and
 *       a visibility rule take); over all renderers by {@link #checkEaches}:
 *       {@code EACH_UNKNOWN_RENDERER}, {@code EACH_UNKNOWN_PATH} (neither a
 *       property of the entity nor a reverse path to an existing entity and
 *       field), {@code EACH_NOT_A_LIST} (a forward path to a single value),
 *       {@code REVERSE_PATH_WRONG_PARENT} (the reverse path's field does not
 *       point at the renderer's entity), {@code EACH_WRONG_TYPE} (the item
 *       renderer draws another entity than the list holds),
 *       {@code EACH_ROOT_LAYOUT} (the item renderer's root layout has no
 *       effect), {@code EACH_BLOCK_AS_TEXT} (show as text, but the item
 *       renderer gives a block: only its words are used) and, for rules on
 *       reverse paths, {@code REVERSE_PATH_UNKNOWN} and
 *       {@code REVERSE_PATH_WRONG_PARENT}. {@code REF_CYCLE} follows Each
 *       too (RN12: the limit covers Each);</li>
 *   <li>visibility rules (RN3.1, parley P58 A): {@code VISIBILITY_NO_WAY} (a
 *       rule with neither a path nor an expression), {@code VISIBILITY_TWO_WAYS}
 *       (both); since phase 1b-5 the expression form takes effect on
 *       renderer pieces ({@code VISIBILITY_EXPRESSION_LATER} is gone), and
 *       {@link #checkExpressions} checks its expression;</li>
 *   <li>Java pieces and expression rules over all renderers by
 *       {@link #checkExpressions} (phase 1b-5): {@code INJECTABLE_NO_EXPRESSION},
 *       {@code INJECTABLE_UNKNOWN_EXPRESSION}, {@code INJECTABLE_WRONG_KIND},
 *       {@code RULE_UNKNOWN_EXPRESSION}, {@code RULE_WRONG_KIND}; hints on an
 *       Injectable are {@code IGNORED_HINT} like a Ref's;</li>
 *   <li>step 2 (RN14.1–RN14.3, phase R2A): {@code GRID_SPAN_TOO_WIDE} (a
 *       column span wider than the grid), {@code GRID_NO_COLUMNS},
 *       {@code GRID_BAD_WEIGHTS}, {@code IGNORED_HINT} for a hint the parent's
 *       layout ignores (a column span under a box layout, a stretch or
 *       baseline in a grid); in a grid hints on word pieces and Refs place
 *       their cell (no {@code HINT_ON_INLINE}); {@code TONE_NOT_DRAWN} (a
 *       Group's tone with frame line or none), {@code COLLAPSIBLE_WITHOUT_TITLE},
 *       {@code ALERT_WITHOUT_CONTENT}, {@code HELPER_CODE} and
 *       {@code DUPLICATE_CODE} of slots ({@code <owner>_title},
 *       {@code <owner>_content}) and their layouts, {@code EMPTY_BOX} for a
 *       stored slot without children. A child in a slot its kind does not have
 *       (a GroupTitle under an Alert) is the loader's {@code UNKNOWN_CHILD}:
 *       each slot is a kind of its own (P85 A).</li>
 *   <li>step 2 (RN14.3, RN14.8, phase R2B): {@code UNKNOWN_ICON} (an Icon
 *       without a name or with a name outside {@link IconNames}; the loader
 *       reports stored rows the same way); under a FormLayout every child is
 *       a row (word pieces, Refs and Injectables included: no
 *       {@code HINT_ON_INLINE}, no Ref {@code IGNORED_HINT}), and
 *       {@code IGNORED_HINT} names a column span, stretch or alignment there,
 *       a label beside {@code spanBothColumns}, and a label or
 *       {@code spanBothColumns} under any other layout; over all renderers
 *       {@link #checkRefs} adds {@code REF_TARGET_LABELS} (labels on the
 *       pieces of a Ref's target are ignored inside the Ref's one row, P88 A);
 *       {@link #orphanedLabelKeys} finds translation keys of row labels that
 *       no label has any more (RN9; called once T1 brings the translation
 *       table).</li>
 *   <li>phase 3-0 (RN15.3, P109 A), in {@link #notDrawnYet}:
 *       {@code NOT_DRAWN_YET} on every stored node (piece, layout, hints or
 *       slot) of a kind that a place using renderers (a list cell, a select)
 *       does not draw yet ({@code MetamodelConfiguration.NOT_DRAWN_IN_CELL},
 *       {@code NOT_DRAWN_IN_SELECT}); the sets shrink with the phases that
 *       draw the kinds.</li>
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

    /**
     * The Ref checks over all renderers of the configuration (RN2.4, RN2.9,
     * RN12; phase 1b-3): unknown target renderers, paths and types, the
     * target root's layout, blocks in optional groups and renderer cycles.
     *
     * @param renderers every renderer, in a stable order
     * @param classOf   the entity class of an entity type code, or null when unknown
     */
    public static List<ConfigIssue> checkRefs(Collection<EntityRenderer> renderers,
                                              Function<String, Class<?>> classOf) {
        Map<String, EntityRenderer> byCode = new LinkedHashMap<>();
        for (EntityRenderer r : renderers) {
            if (r.getCode() != null) byCode.putIfAbsent(r.getCode(), r);
        }
        List<ConfigIssue> issues = new ArrayList<>();
        for (EntityRenderer r : renderers) {
            for (RefPlace place : refs(r.getChildren(), false, new ArrayList<>())) {
                checkRef(r, place, byCode, classOf, issues);
            }
        }
        cycles(renderers, byCode, issues);
        return issues;
    }

    /** A Ref and whether it stands inside an optional group. */
    private record RefPlace(Ref ref, boolean inGroup) {}

    private static List<RefPlace> refs(List<? extends IPiece> pieces, boolean inGroup, List<RefPlace> out) {
        if (pieces == null) return out;
        for (IPiece p : pieces) {
            if (p instanceof Ref ref) out.add(new RefPlace(ref, inGroup));
            else if (p instanceof OptionalGroup g) refs(g.getChildren(), true, out);
            else if (p instanceof Box b) refs(b.getChildren(), inGroup, out);
            else if (p instanceof Each e && e.getEmpty() != null) refs(e.getEmpty().getChildren(), inGroup, out);
            else if (p instanceof IComposite c) c.slots().forEach(slot -> refs(slot.getChildren(), inGroup, out));
        }
        return out;
    }

    private static void checkRef(EntityRenderer renderer, RefPlace place, Map<String, EntityRenderer> byCode,
                                 Function<String, Class<?>> classOf, List<ConfigIssue> issues) {
        Ref ref = place.ref();
        String where = where(renderer, ref);
        EntityRenderer target = ref.getRenderer() == null ? null : byCode.get(ref.getRenderer());
        if (target == null) {
            issues.add(ConfigIssue.warning("REF_UNKNOWN_RENDERER", ref.getId(), where + ": the renderer '"
                    + ref.getRenderer() + "' does not exist"));
            return;
        }
        Class<?> own = classOf(classOf, renderer.getEntityType());
        if (own != null && ref.getPath() != null) {
            Class<?> pathType = PathValues.typeAt(own, ref.getPath());
            Class<?> targetType = classOf(classOf, target.getEntityType());
            if (pathType == null) {
                issues.add(ConfigIssue.warning("REF_UNKNOWN_PATH", ref.getId(), where + ": the path '" + ref.getPath()
                        + "' is not a property of " + own.getSimpleName()));
            } else if (targetType != null && !targetType.isAssignableFrom(pathType)) {
                issues.add(ConfigIssue.warning("REF_WRONG_TYPE", ref.getId(), where + ": the path '" + ref.getPath()
                        + "' leads to " + pathType.getSimpleName() + ", but the renderer '" + target.getCode()
                        + "' draws " + target.getEntityType()));
            }
        }
        if (target.getChildren() != null) {
            List<String> labelled = new ArrayList<>();
            for (IPiece p : target.getChildren()) {
                if (p instanceof AbstractPiece a && a.getHints() != null && a.getHints().getLabel() != null) {
                    labelled.add(p.getCode());
                }
            }
            if (!labelled.isEmpty()) {
                issues.add(ConfigIssue.warning("REF_TARGET_LABELS", ref.getId(), where + ": the pieces " + labelled
                        + " of the renderer '" + target.getCode() + "' have labels; inside a Ref they are ignored:"
                        + " a Ref is one row with the Ref's own label (P88 A)"));
            }
        }
        if (target.getLayout() != null) {
            issues.add(ConfigIssue.warning("REF_ROOT_LAYOUT", ref.getId(), where + ": the renderer '"
                    + target.getCode() + "' has its own layout '" + target.getLayout().getCode()
                    + "'; inside a Ref only its children are placed, its root layout has no effect"));
        }
        if (place.inGroup() && givesBlock(target, byCode, new HashSet<>())) {
            issues.add(ConfigIssue.warning("REF_BLOCK_IN_GROUP", ref.getId(), where + ": it stands in an optional"
                    + " group, but the renderer '" + target.getCode() + "' gives a block; an optional group holds"
                    + " inline pieces only"));
        }
    }

    private static Class<?> classOf(Function<String, Class<?>> classOf, String entityType) {
        if (classOf == null || entityType == null) return null;
        try {
            return classOf.apply(entityType);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** True when a renderer's children (through its own Refs) hold a block. */
    private static boolean givesBlock(EntityRenderer renderer, Map<String, EntityRenderer> byCode, Set<String> seen) {
        if (!seen.add(renderer.getCode())) return false;
        return givesBlock(renderer.getChildren(), byCode, seen);
    }

    private static boolean givesBlock(List<? extends IPiece> pieces, Map<String, EntityRenderer> byCode,
                                      Set<String> seen) {
        if (pieces == null) return false;
        for (IPiece p : pieces) {
            if (p instanceof IBlockPiece) return true;
            if (p instanceof OptionalGroup g && givesBlock(g.getChildren(), byCode, seen)) return true;
            if (p instanceof Ref r && r.getRenderer() != null && byCode.containsKey(r.getRenderer())
                    && givesBlock(byCode.get(r.getRenderer()), byCode, seen)) return true;
        }
        return false;
    }

    /** RN12: renderers that reach themselves through Refs; one issue per cycle, on the Ref that closes it. */
    private static void cycles(Collection<EntityRenderer> renderers, Map<String, EntityRenderer> byCode,
                               List<ConfigIssue> issues) {
        Map<String, Integer> state = new HashMap<>(); // 1 on the current path, 2 done
        for (EntityRenderer r : renderers) {
            if (r.getCode() != null && !state.containsKey(r.getCode())) {
                visit(r, byCode, state, new ArrayList<>(), issues);
            }
        }
    }

    private static void visit(EntityRenderer renderer, Map<String, EntityRenderer> byCode, Map<String, Integer> state,
                              List<String> path, List<ConfigIssue> issues) {
        state.put(renderer.getCode(), 1);
        path.add(renderer.getCode());
        List<IPiece> links = new ArrayList<>();
        for (RefPlace place : refs(renderer.getChildren(), false, new ArrayList<>())) links.add(place.ref());
        links.addAll(eaches(renderer.getChildren(), new ArrayList<>()));
        for (IPiece link : links) {
            String code = link instanceof Ref r ? r.getRenderer() : ((Each) link).getRenderer();
            EntityRenderer target = code == null ? null : byCode.get(code);
            if (target == null) continue;
            Integer s = state.get(target.getCode());
            if (s == null) {
                visit(target, byCode, state, path, issues);
            } else if (s == 1) {
                List<String> chain = new ArrayList<>(path.subList(path.indexOf(target.getCode()), path.size()));
                chain.add(target.getCode());
                issues.add(ConfigIssue.warning("REF_CYCLE", ((AbstractPiece) link).getId(), where(renderer, link)
                        + ": the renderers reach themselves through Refs and Each (" + String.join(" \u2192 ", chain)
                        + "); at render time the cycle guard stops the chain with an error piece (depth limit "
                        + RenderService.MAX_REF_DEPTH + ", a renderer and record met again)"));
            }
        }
        path.remove(path.size() - 1);
        state.put(renderer.getCode(), 2);
    }

    /** Every Each of a renderer's tree (also inside boxes and empty slots). */
    private static List<Each> eaches(List<? extends IPiece> pieces, List<Each> out) {
        if (pieces == null) return out;
        for (IPiece p : pieces) {
            if (p instanceof Each e) {
                out.add(e);
                if (e.getEmpty() != null) eaches(e.getEmpty().getChildren(), out);
            } else if (p instanceof Box b) {
                eaches(b.getChildren(), out);
            } else if (p instanceof IComposite c) {
                c.slots().forEach(slot -> eaches(slot.getChildren(), out));
            }
        }
        return out;
    }

    /** Every piece of a renderer's tree, in tree order (into groups, boxes and empty slots). */
    private static List<IPiece> allPieces(List<? extends IPiece> pieces, List<IPiece> out) {
        if (pieces == null) return out;
        for (IPiece p : pieces) {
            out.add(p);
            if (p instanceof OptionalGroup g) allPieces(g.getChildren(), out);
            else if (p instanceof Box b) allPieces(b.getChildren(), out);
            else if (p instanceof Each e && e.getEmpty() != null) allPieces(e.getEmpty().getChildren(), out);
            else if (p instanceof IComposite c) c.slots().forEach(slot -> allPieces(slot.getChildren(), out));
        }
        return out;
    }

    /**
     * The Each and reverse-path checks over all renderers (RN2.4, RN3.2;
     * phase 1b-4): item renderers, list paths and reverse paths, the items'
     * type, the item root's layout, blocks shown as text, and rules on
     * reverse paths. A reverse path's type is an entity class name
     * ({@code Contact2Tag}), looked up as its entity type
     * ({@code CONTACT_2_TAG}, {@link EntityTypeRegistry#nameFor}).
     *
     * @param renderers every renderer, in a stable order
     * @param classOf   the entity class of an entity type code, or null when unknown; null: no type checks
     */
    public static List<ConfigIssue> checkEaches(Collection<EntityRenderer> renderers,
                                                Function<String, Class<?>> classOf) {
        Map<String, EntityRenderer> byCode = new LinkedHashMap<>();
        for (EntityRenderer r : renderers) {
            if (r.getCode() != null) byCode.putIfAbsent(r.getCode(), r);
        }
        List<ConfigIssue> issues = new ArrayList<>();
        for (EntityRenderer r : renderers) {
            Class<?> own = classOf(classOf, r.getEntityType());
            for (IPiece p : allPieces(r.getChildren(), new ArrayList<>())) {
                if (p instanceof AbstractPiece a && a.getVisibilityRule() != null && own != null) {
                    ReversePath reverse = ReversePath.parse(a.getVisibilityRule().getPath());
                    if (reverse != null) {
                        reverseChild(r, p, reverse, own, classOf, "REVERSE_PATH_UNKNOWN",
                                "the visibility rule's reverse path", issues);
                    }
                }
                if (p instanceof Each each) checkEach(r, each, own, byCode, classOf, issues);
            }
        }
        return issues;
    }

    private static void checkEach(EntityRenderer renderer, Each each, Class<?> own, Map<String, EntityRenderer> byCode,
                                  Function<String, Class<?>> classOf, List<ConfigIssue> issues) {
        String where = where(renderer, each);
        EntityRenderer target = each.getRenderer() == null ? null : byCode.get(each.getRenderer());
        if (target == null) {
            issues.add(ConfigIssue.warning("EACH_UNKNOWN_RENDERER", each.getId(), where + ": the item renderer '"
                    + each.getRenderer() + "' does not exist"));
        }
        // the columns of a table (phase 3-8): their renderers exist; columns without show as table are unused
        for (sciens.cyrodracs.appconfig.TableColumn col : each.getColumns()) {
            if (col.getEntityRendererRef() != null && !byCode.containsKey(col.getEntityRendererRef())) {
                issues.add(ConfigIssue.warning("EACH_UNKNOWN_RENDERER", col.getId(), where + ", column '"
                        + col.getCode() + "': the renderer '" + col.getEntityRendererRef() + "' does not exist"));
            }
        }
        if (!each.getColumns().isEmpty() && each.showAsOrDefault() != EachShowAs.table) {
            issues.add(ConfigIssue.warning("EACH_COLUMNS_UNUSED", each.getId(), where + ": it has "
                    + each.getColumns().size() + " column(s), but shows its items as " + each.showAsOrDefault()
                    + "; columns are drawn only with show as table"));
        }
        Class<?> itemType = null;
        if (own != null && each.getPath() != null) {
            ReversePath reverse = ReversePath.parse(each.getPath());
            if (reverse != null) {
                itemType = reverseChild(renderer, each, reverse, own, classOf, "EACH_UNKNOWN_PATH", "the path",
                        issues);
            } else {
                Class<?> type = PathValues.typeAt(own, each.getPath());
                if (type == null) {
                    issues.add(ConfigIssue.warning("EACH_UNKNOWN_PATH", each.getId(), where + ": the path '"
                            + each.getPath() + "' is neither a property of " + own.getSimpleName()
                            + " nor a reverse path (Type.field)"));
                } else if (!Collection.class.isAssignableFrom(type) && !type.isArray()) {
                    issues.add(ConfigIssue.warning("EACH_NOT_A_LIST", each.getId(), where + ": the path '"
                            + each.getPath() + "' leads to one " + type.getSimpleName()
                            + ", not a list; an Each takes a list path or a reverse path (Type.field)"));
                } else {
                    itemType = PathValues.elementTypeAt(own, each.getPath());
                }
            }
        }
        if (target == null) return;
        Class<?> targetType = classOf(classOf, target.getEntityType());
        if (itemType != null && targetType != null && !targetType.isAssignableFrom(itemType)) {
            issues.add(ConfigIssue.warning("EACH_WRONG_TYPE", each.getId(), where + ": the list holds "
                    + itemType.getSimpleName() + ", but the item renderer '" + target.getCode() + "' draws "
                    + target.getEntityType()));
        }
        if (target.getLayout() != null) {
            issues.add(ConfigIssue.warning("EACH_ROOT_LAYOUT", each.getId(), where + ": the item renderer '"
                    + target.getCode() + "' has its own layout '" + target.getLayout().getCode()
                    + "'; inside an Each only its children are placed per item, its root layout has no effect"));
        }
        if (each.showAsOrDefault() == EachShowAs.text && givesBlock(target, byCode, new HashSet<>())) {
            issues.add(ConfigIssue.warning("EACH_BLOCK_AS_TEXT", each.getId(), where + ": it shows its items as"
                    + " text, but the item renderer '" + target.getCode() + "' gives a block; only its words are"
                    + " used (show as chips draws it)"));
        }
    }

    /**
     * The child class of a reverse path on a renderer of class {@code own}, or
     * null with an issue: the entity or field is unknown ({@code unknownCode}),
     * or the field does not point at {@code own} ({@code REVERSE_PATH_WRONG_PARENT}).
     */
    private static Class<?> reverseChild(EntityRenderer renderer, IPiece piece, ReversePath reverse, Class<?> own,
                                         Function<String, Class<?>> classOf, String unknownCode, String what,
                                         List<ConfigIssue> issues) {
        String where = where(renderer, piece);
        Long id = piece instanceof AbstractPiece a ? a.getId() : null;
        if (unknownCode.startsWith("REVERSE") && piece instanceof AbstractPiece a) id = a.getVisibilityRule().getId();
        Class<?> child = classOf(classOf, EntityTypeRegistry.nameFor(reverse.type()));
        if (child == null) {
            issues.add(ConfigIssue.warning(unknownCode, id, where + ": " + what + " '" + reverse
                    + "' names the entity " + reverse.type() + ", which does not exist"));
            return null;
        }
        Class<?> link = PathValues.typeAt(child, reverse.field());
        if (link == null) {
            issues.add(ConfigIssue.warning(unknownCode, id, where + ": " + what + " '" + reverse + "': "
                    + reverse.field() + " is not a property of " + child.getSimpleName()));
            return null;
        }
        if (!link.isAssignableFrom(own)) {
            issues.add(ConfigIssue.warning("REVERSE_PATH_WRONG_PARENT", id, where + ": " + what + " '" + reverse
                    + "': " + child.getSimpleName() + "." + reverse.field() + " points at " + link.getSimpleName()
                    + ", not at " + own.getSimpleName() + " (the renderer's entity)"));
            return null;
        }
        return child;
    }

    /** A layout node: its code ({@code <owner>_layout}, unique) and settings it ignores. */
    private static void checkLayout(EntityRenderer renderer, String owner, ILayout layout, Map<String, String> codes,
                                    List<ConfigIssue> issues) {
        if (layout == null) return;
        Long id = layout instanceof BoxLayout b ? b.getId() : layout instanceof GridLayout g ? g.getId()
                : layout instanceof FormLayout f ? f.getId() : null;
        String what = "Renderer '" + renderer.getCode() + "', layout '" + layout.getCode() + "' of '" + owner + "'";
        helperCode(renderer, id, what, layout.getCode(), owner + "_layout", codes, issues);
        if (layout instanceof VBoxLayout v && v.getAlignment() == Alignment.baseline) {
            issues.add(ConfigIssue.warning("IGNORED_SETTING", id, what
                    + ": alignment baseline means something only in an HBoxLayout; a VBoxLayout ignores it"));
        }
        if (layout instanceof GridLayout grid) {
            if (grid.getColumns() == null || grid.getColumns() < 1) {
                issues.add(ConfigIssue.warning("GRID_NO_COLUMNS", id, what + ": the grid needs at least 1 column"
                        + " (it has " + grid.getColumns() + "); it is placed with 1"));
            } else if (grid.getColumnWeights() != null && !grid.getColumnWeights().isEmpty()
                    && grid.weightsOrEmpty().isEmpty()) {
                issues.add(ConfigIssue.warning("GRID_BAD_WEIGHTS", id, what + ": the column weights "
                        + grid.getColumnWeights() + " are not one positive number per column (" + grid.getColumns()
                        + "); the columns get equal widths"));
            }
        }
    }

    /**
     * A slot of a Group or Alert (RN14.2; phase R2A): its code
     * ({@code <owner>_title}, {@code <owner>_content}, unique), its layout
     * ({@code <slot>_layout}), an empty slot ({@code EMPTY_BOX}) and its
     * pieces under the slot's layout.
     */
    private static void checkSlot(EntityRenderer renderer, IPiece owner, Slot slot, Map<String, String> codes,
                                  List<ConfigIssue> issues) {
        if (slot == null) return;
        String what = where(renderer, owner) + ": its slot " + slot.kind() + " '" + slot.getCode() + "'";
        helperCode(renderer, slot.getId(), what, slot.getCode(), owner.getCode() + "_" + slot.suffix(), codes, issues);
        checkLayout(renderer, slot.getCode(), slot.getLayout(), codes, issues);
        if (slot.getChildren() == null || slot.getChildren().isEmpty()) {
            issues.add(ConfigIssue.warning("EMPTY_BOX", slot.getId(), what
                    + " has no children, so it is never drawn (an empty slot is not stored)"));
        } else {
            slot.getChildren().forEach(c -> checkPiece(renderer, c, slot.layoutOrDefault(), codes, issues));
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
        reverseInValue(renderer, piece, issues);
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
                // inside an optional group the pieces join a run: not cells of a grid around it
                ILayout inRun = parentLayout instanceof GridLayout ? null : parentLayout;
                group.getChildren().forEach(c -> checkPiece(renderer, c, inRun, codes, issues));
            }
        } else if (piece instanceof Each each) {
            checkLayout(renderer, each.getCode(), each.getLayout(), codes, issues);
            if (each.getMax() != null && each.getMax() < 1) {
                issues.add(ConfigIssue.warning("EACH_BAD_MAX", idOf(piece), where(renderer, piece)
                        + ": the maximum " + each.getMax() + " is below 1; all items are drawn"));
            }
            EachEmpty empty = each.getEmpty();
            if (empty != null) {
                String what = where(renderer, piece) + ": its empty slot '" + empty.getCode() + "'";
                helperCode(renderer, empty.getId(), what, empty.getCode(), each.getCode() + "_empty", codes, issues);
                checkLayout(renderer, empty.getCode(), empty.getLayout(), codes, issues);
                if (empty.getChildren() == null || empty.getChildren().isEmpty()) {
                    issues.add(ConfigIssue.warning("EMPTY_BOX", empty.getId(), what
                            + " has no children, so an empty list draws nothing"));
                } else {
                    empty.getChildren().forEach(c -> checkPiece(renderer, c, empty.layoutOrDefault(), codes, issues));
                }
            }
        } else if (piece instanceof Group group) {
            if (group.getTone() != null && group.frameOrDefault() != GroupFrame.card) {
                issues.add(ConfigIssue.warning("TONE_NOT_DRAWN", idOf(piece), where(renderer, piece) + ": the tone "
                        + group.getTone() + " is not drawn with frame " + group.frameOrDefault()
                        + "; only frame card has the tone strip"));
            }
            if (group.collapsibleOrDefault() != GroupCollapsible.no
                    && (group.getTitle() == null || group.getTitle().getChildren() == null
                    || group.getTitle().getChildren().isEmpty())) {
                issues.add(ConfigIssue.warning("COLLAPSIBLE_WITHOUT_TITLE", idOf(piece), where(renderer, piece)
                        + ": it is collapsible (" + group.collapsibleOrDefault() + ") but has no title to fold it by"));
            }
            checkSlot(renderer, piece, group.getTitle(), codes, issues);
            checkSlot(renderer, piece, group.getContent(), codes, issues);
        } else if (piece instanceof Alert alert) {
            if (alert.getContent() == null) {
                issues.add(ConfigIssue.warning("ALERT_WITHOUT_CONTENT", idOf(piece), where(renderer, piece)
                        + ": it has no content slot, so it is never drawn (an Alert hides when its content is empty)"));
            }
            checkSlot(renderer, piece, alert.getTitle(), codes, issues);
            checkSlot(renderer, piece, alert.getContent(), codes, issues);
        } else if (piece instanceof Icon icon) {
            if (!IconNames.isKnown(icon.getIcon())) {
                issues.add(ConfigIssue.warning("UNKNOWN_ICON", idOf(piece), where(renderer, piece) + ": "
                        + (icon.getIcon() == null ? "it names no icon" : "'" + icon.getIcon()
                        + "' is not a name of the framework's icon list") + "; an error piece is drawn"));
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

    /**
     * The expressions of renderer pieces over all renderers (RN3.1, RN6;
     * phase 1b-5): a Java piece ({@link Injectable}) must name a known
     * expression with the base class RENDERER ({@code INJECTABLE_NO_EXPRESSION},
     * {@code INJECTABLE_UNKNOWN_EXPRESSION}, {@code INJECTABLE_WRONG_KIND});
     * an expression rule on a piece a known BOOLEAN_VALUE expression
     * ({@code RULE_UNKNOWN_EXPRESSION}, {@code RULE_WRONG_KIND}). What a Java
     * piece returns cannot be checked here (RN6.5): a block it returns in an
     * optional group gives an error piece at render time.
     *
     * @param expressions the configuration's expressions by code
     */
    public static List<ConfigIssue> checkExpressions(Collection<EntityRenderer> renderers,
                                                     Map<String, Expression> expressions) {
        List<ConfigIssue> issues = new ArrayList<>();
        Map<String, Expression> byCode = expressions == null ? Map.of() : expressions;
        for (EntityRenderer r : renderers) {
            for (IPiece piece : allPieces(r.getChildren(), new ArrayList<>())) {
                if (piece instanceof AbstractPiece a && a.getVisibilityRule() != null
                        && a.getVisibilityRule().way() == VisibilityRule.Way.EXPRESSION) {
                    VisibilityRule rule = a.getVisibilityRule();
                    String what = where(r, piece) + ": the visibility rule '" + rule.getCode() + "'";
                    Expression expr = byCode.get(rule.getExpressionRef());
                    if (expr == null) {
                        issues.add(ConfigIssue.warning("RULE_UNKNOWN_EXPRESSION", rule.getId(), what
                                + " refers to the expression '" + rule.getExpressionRef() + "', which does not exist;"
                                + " the piece shows an error marker"));
                    } else if (expr.getBaseClass() != InjectableBaseClass.BOOLEAN_VALUE) {
                        issues.add(ConfigIssue.warning("RULE_WRONG_KIND", rule.getId(), what + " refers to the"
                                + " expression '" + rule.getExpressionRef() + "' with the base class "
                                + expr.getBaseClass() + "; a rule needs a BOOLEAN_VALUE expression"));
                    }
                }
                if (piece instanceof Injectable injectable) {
                    String what = where(r, piece);
                    if (injectable.getExpressionRef() == null) {
                        issues.add(ConfigIssue.warning("INJECTABLE_NO_EXPRESSION", idOf(piece), what
                                + ": the Java piece names no expression, so it shows an error marker"));
                        continue;
                    }
                    Expression expr = byCode.get(injectable.getExpressionRef());
                    if (expr == null) {
                        issues.add(ConfigIssue.warning("INJECTABLE_UNKNOWN_EXPRESSION", idOf(piece), what
                                + ": the expression '" + injectable.getExpressionRef() + "' does not exist;"
                                + " the piece shows an error marker"));
                    } else if (expr.getBaseClass() != InjectableBaseClass.RENDERER) {
                        issues.add(ConfigIssue.warning("INJECTABLE_WRONG_KIND", idOf(piece), what
                                + ": the expression '" + injectable.getExpressionRef() + "' has the base class "
                                + expr.getBaseClass() + "; a Java piece needs a RENDERER expression"));
                    }
                }
            }
        }
        return issues;
    }

    /** A reverse path gives a list: only an Each and a visibility rule take one (RN2.4; counts and sums come with I4). */
    private static void reverseInValue(EntityRenderer renderer, IPiece piece, List<ConfigIssue> issues) {
        List<String> paths = new ArrayList<>();
        if (piece instanceof DisplayPiece d) {
            paths.add(d.getPath());
            if (d.getWords() != null) Text.parse(d.getWords()).forEach(p -> {
                if (p instanceof Text.Placeholder ph) paths.add(ph.path());
            });
        } else if (piece instanceof Range r) {
            paths.add(r.getPath());
            paths.add(r.getToPath());
        } else if (piece instanceof FormattedPiece f) {
            paths.add(f.getPath());
        } else if (piece instanceof Text t) {
            t.parts().forEach(p -> {
                if (p instanceof Text.Placeholder ph) paths.add(ph.path());
            });
        }
        for (String path : paths) {
            if (ReversePath.isReverse(path)) {
                issues.add(ConfigIssue.warning("REVERSE_PATH_IN_VALUE", idOf(piece), where(renderer, piece)
                        + ": the path '" + path + "' is a reverse path, which gives a list; only an Each and a"
                        + " visibility rule take one"));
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
        if (parentLayout instanceof GridLayout grid) {
            // a grid: every child is a cell, word pieces and Refs included (RN14.3, P88 A; phase R2A)
            Integer span = hints.getColumnSpan();
            if (piece instanceof Separator) {
                if (span != null && span != 1) {
                    issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                            + ": a Separator spans the whole grid row; its column span is ignored"));
                }
            } else if (span != null && grid.getColumns() != null && span > grid.getColumns()) {
                issues.add(ConfigIssue.warning("GRID_SPAN_TOO_WIDE", id, what + ": the column span " + span
                        + " is wider than the grid's " + grid.getColumns() + " columns; it takes the whole row"));
            }
            if (hints.getStretch() != null && hints.getStretch() > 0) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                        + ": stretch is ignored by the parent's GridLayout (columns share the width by their weights)"));
            }
            if (hints.getAlignment() == Alignment.baseline) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                        + ": alignment baseline is ignored by the parent's GridLayout"));
            }
            if (hints.getLabel() != null || Boolean.TRUE.equals(hints.getSpanBothColumns())) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                        + ": label and spanBothColumns are ignored by the parent's GridLayout (FormLayout hints)"));
            }
            return;
        }
        if (parentLayout instanceof FormLayout) {
            // a form: every child is a row, word pieces, Refs and Injectables included (RN14.3, P88 A; phase R2B)
            if (hints.getColumnSpan() != null && hints.getColumnSpan() != 1) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what + ": the column span "
                        + hints.getColumnSpan() + " is ignored by the parent's FormLayout (use spanBothColumns)"));
            }
            if (hints.getStretch() != null && hints.getStretch() > 0) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what + ": stretch is ignored by the parent's FormLayout"));
            }
            if (hints.getAlignment() != null) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what + ": alignment is ignored by the parent's"
                        + " FormLayout (a row's value starts after the label column)"));
            }
            if (Boolean.TRUE.equals(hints.getSpanBothColumns()) && hints.getLabel() != null) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what + ": the label '" + hints.getLabel()
                        + "' is ignored: a child with spanBothColumns takes the whole row without a label"));
            }
            return;
        }
        if (hints.getLabel() != null) {
            issues.add(ConfigIssue.warning("IGNORED_HINT", id, what + ": the label '" + hints.getLabel()
                    + "' is ignored: the parent's layout is not a FormLayout"));
        }
        if (Boolean.TRUE.equals(hints.getSpanBothColumns())) {
            issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                    + ": spanBothColumns is ignored: the parent's layout is not a FormLayout"));
        }
        if (hints.getColumnSpan() != null && hints.getColumnSpan() != 1) {
            issues.add(ConfigIssue.warning("IGNORED_HINT", id, what + ": the column span "
                    + hints.getColumnSpan() + " is ignored: the parent's layout is not a GridLayout"));
        }
        if (piece instanceof ISplicedPiece) {
            // P88 A: under a GridLayout or a FormLayout (above) a Ref's hints place its one cell or row
            if (hints.getLabel() == null && !Boolean.TRUE.equals(hints.getSpanBothColumns())) {
                issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                        + " are ignored: " + (piece instanceof Injectable ? "an Injectable" : "a Ref")
                        + " is spliced into a box layout; its hints"
                        + " take effect in grid cells and"
                        + " form rows (step 2)"));
            }
        } else if (piece instanceof IInlinePiece) {
            issues.add(ConfigIssue.warning("HINT_ON_INLINE", id, what
                    + " are ignored: layouts and hints act on blocks only, a word piece is part of a text run (RN2.9)"));
        } else if (hints.getAlignment() == Alignment.baseline && parentLayout instanceof VBoxLayout) {
            issues.add(ConfigIssue.warning("IGNORED_HINT", id, what
                    + ": alignment baseline is ignored by the parent's VBoxLayout"));
        }
    }

    /**
     * The translation key of a row label (RN9, RN14.2): built from the
     * renderer's code and the child's code, never from positions:
     * {@code app.renderer.contactCard.website.label}.
     */
    public static String labelKey(String renderer, String piece) {
        return "app.renderer." + renderer + "." + piece + ".label";
    }

    /**
     * The orphaned label keys (RN9, RN14.2; phase R2B): every key of the form
     * {@code app.renderer.<renderer>.<piece>.label} among {@code keys} for
     * which no piece of that renderer has a label hint, as the warning
     * {@code ORPHAN_LABEL_KEY}. Pure: the translation table comes with T1,
     * which calls it with its keys (until then nothing calls it in production).
     */
    public static List<ConfigIssue> orphanedLabelKeys(Collection<EntityRenderer> renderers, Collection<String> keys) {
        Set<String> live = new HashSet<>();
        for (EntityRenderer r : renderers) {
            for (IPiece p : allPieces(r.getChildren(), new ArrayList<>())) {
                if (p instanceof AbstractPiece a && a.getHints() != null && a.getHints().getLabel() != null) {
                    live.add(labelKey(r.getCode(), p.getCode()));
                }
            }
        }
        List<ConfigIssue> issues = new ArrayList<>();
        for (String key : keys) {
            if (key == null || !key.startsWith("app.renderer.") || !key.endsWith(".label")) continue;
            if (!live.contains(key)) {
                issues.add(ConfigIssue.warning("ORPHAN_LABEL_KEY", null, "The translation key '" + key
                        + "' belongs to no row label (the renderer, the piece or its label is gone)"));
            }
        }
        return issues;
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
            case EXPRESSION, PATH -> { } // expression rules take effect since phase 1b-5 (checkExpressions)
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

    /**
     * {@code NOT_DRAWN_YET} (renderables.md RN15.3, P109 A; phase 3-0): one
     * warning per stored node of the renderer whose kind a list cell or a
     * select does not draw yet. The nodes are found through the configured
     * child fields ({@link ConfigChild}, {@link ConfigChildren}), so every
     * piece, layout, hints and slot node counts; visibility rules are drawn.
     */
    public static List<ConfigIssue> notDrawnYet(EntityRenderer renderer) {
        List<ConfigIssue> issues = new ArrayList<>();
        List<Object> nodes = new ArrayList<>();
        childNodes(renderer, nodes);
        for (Object node : nodes) {
            List<String> places = new ArrayList<>();
            if (MetamodelConfiguration.NOT_DRAWN_IN_CELL.contains(node.getClass())) places.add("a list cell");
            if (MetamodelConfiguration.NOT_DRAWN_IN_SELECT.contains(node.getClass())) places.add("a select");
            if (places.isEmpty()) continue;
            String kind = node.getClass().getAnnotation(ConfigKind.class).value();
            issues.add(ConfigIssue.warning("NOT_DRAWN_YET", nodeId(node), "Renderer '" + renderer.getCode()
                    + "', " + kind + " '" + nodeCode(node) + "': " + String.join(" and ", places)
                    + " do not draw the kind " + kind + " yet; it is stored and checked, but left out where"
                    + " the renderer is used"));
        }
        return issues;
    }

    /**
     * {@code FIELD_OUTSIDE_CONTENT} in a renderer (renderables.md RN15.3; phase
     * 3-6): an Input or a Table stored in a renderer. Since 3-6 both are pieces
     * (a form's Group or Box holds them), so the loader takes them anywhere a
     * piece may stand; a renderer never draws them.
     */
    public static List<ConfigIssue> fieldsInRenderer(EntityRenderer renderer) {
        List<ConfigIssue> issues = new ArrayList<>();
        for (Object node : nodesBelow(renderer)) {
            if (!(node instanceof sciens.cyrodracs.form.IFormPiece field)) continue;
            String kind = node instanceof sciens.cyrodracs.form.Table ? "Table"
                    : node instanceof sciens.cyrodracs.form.Action ? "Action" : "Input";
            issues.add(ConfigIssue.warning("FIELD_OUTSIDE_CONTENT", nodeId(node), "Renderer '" + renderer.getCode()
                    + "', " + kind + " '" + field.getCode() + "': an input field, a table or an action belongs in"
                    + " a form's content slot; a renderer never draws it"));
        }
        return issues;
    }

    /**
     * Every configured child node below {@code owner} (a renderer, a form's
     * slot or any node), depth first, in field order; also for the form
     * checks ({@code sciens.cyrodracs.form.FormChecks}, phase 3-1).
     */
    public static List<Object> nodesBelow(Object owner) {
        List<Object> nodes = new ArrayList<>();
        childNodes(owner, nodes);
        return nodes;
    }

    /** The node's row id ({@code getId()}), or null. */
    public static Long idOfNode(Object node) {
        return nodeId(node);
    }

    /** Every configured child node below {@code owner}, depth first, in field order. */
    private static void childNodes(Object owner, List<Object> out) {
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (!f.isAnnotationPresent(ConfigChild.class) && !f.isAnnotationPresent(ConfigChildren.class)) continue;
                Object value;
                try {
                    f.setAccessible(true);
                    value = f.get(owner);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    continue;
                }
                if (value instanceof List<?> list) {
                    for (Object child : list) {
                        if (child != null) {
                            out.add(child);
                            childNodes(child, out);
                        }
                    }
                } else if (value != null) {
                    out.add(value);
                    childNodes(value, out);
                }
            }
        }
    }

    private static Long nodeId(Object node) {
        try {
            Object id = node.getClass().getMethod("getId").invoke(node);
            return id instanceof Long l ? l : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static String nodeCode(Object node) {
        try {
            return String.valueOf(node.getClass().getMethod("getCode").invoke(node));
        } catch (ReflectiveOperationException e) {
            return "?";
        }
    }

    private static Long idOf(IPiece piece) {
        return piece instanceof AbstractPiece a ? a.getId() : null;
    }

    private static String where(EntityRenderer renderer, IPiece piece) {
        return "Renderer '" + renderer.getCode() + "', " + piece.getClass().getSimpleName() + " '" + piece.getCode() + "'";
    }
}

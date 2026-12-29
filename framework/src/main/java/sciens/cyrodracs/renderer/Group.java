package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * The one titled frame (renderables.md RN2.8, RN14.1, parley P21 A, P30 A,
 * P34 A, P76 A, P87 A; phase R2A): a composite block with the slots
 * {@code title} ({@link GroupTitle}) and {@code content} ({@link GroupContent});
 * {@code actions} and {@code footer} come with step 3.
 *
 * <ul>
 *   <li>{@link #getFrame() frame} card (default), line or none; the
 *       {@link #getTone() tone} (none by default) is a 4 px strip on top, drawn
 *       only with frame card (a tone on line or none: checker
 *       {@code TONE_NOT_DRAWN}); NEUTRAL draws no strip.</li>
 *   <li>{@link #getCollapsible() collapsible} no / open / closed; it needs a
 *       title ({@code COLLAPSIBLE_WITHOUT_TITLE}); collapsed is not hidden.</li>
 *   <li>A Group <b>never hides itself</b> when its content is empty (P87 A):
 *       only its visibility rule hides it.</li>
 *   <li>Context page draws frame, title, strip and folding; in a cell and in
 *       plain text it <b>melts</b> (P77 A, P90 A, RN14.4): only its content is
 *       sent, as part of the line. Its plain string is its content's in every
 *       context (RN7.2).</li>
 * </ul>
 */
@ConfigKind(value = "Group", fieldName = "children", collection = true)
public class Group extends AbstractPiece implements IBlockPiece, IComposite {

    @ConfigProperty(defaultValue = "card")
    private GroupFrame frame;
    /** The strip's tone; none by default (P76 A, duck 13). */
    @ConfigProperty
    private DisplayTone tone;
    @ConfigProperty(defaultValue = "no")
    private GroupCollapsible collapsible;
    /**
     * In a form (phase 3-6, renderables.md RN10): the fields whose change
     * re-evaluates the Group (its rule, its title); a list. Stored only on
     * the containers, Group and Box; a renderer ignores it.
     */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigChild(allowed = GroupTitle.class)
    private GroupTitle title;
    @ConfigChild(allowed = GroupContent.class)
    private GroupContent content;

    public GroupFrame getFrame() { return frame; }
    public void setFrame(GroupFrame frame) { this.frame = frame; }

    public DisplayTone getTone() { return tone; }
    public void setTone(DisplayTone tone) { this.tone = tone; }

    public GroupCollapsible getCollapsible() { return collapsible; }
    public void setCollapsible(GroupCollapsible collapsible) { this.collapsible = collapsible; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public GroupTitle getTitle() { return title; }
    public void setTitle(GroupTitle title) { this.title = title; }

    public GroupContent getContent() { return content; }
    public void setContent(GroupContent content) { this.content = content; }

    /** The frame: card when none is stored. */
    public GroupFrame frameOrDefault() {
        return frame == null ? GroupFrame.card : frame;
    }

    /** Collapsible: no when none is stored. */
    public GroupCollapsible collapsibleOrDefault() {
        return collapsible == null ? GroupCollapsible.no : collapsible;
    }

    @Override
    public List<Slot> slots() {
        List<Slot> out = new ArrayList<>(2);
        if (title != null) out.add(title);
        if (content != null) out.add(content);
        return out;
    }
}

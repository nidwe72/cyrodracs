package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * A message about the record (renderables.md RN2.8, RN14.1, parley P30 A,
 * P45 A, P76 A; phase R2A): a composite block with the slots {@code title}
 * ({@link AlertTitle}) and {@code content} ({@link AlertContent}) and a
 * {@link #getTone() tone} (NEUTRAL by default); {@code actions} come with
 * step 3.
 *
 * <ul>
 *   <li>It <b>hides itself when its content draws nothing</b> (the optional
 *       group rule, RN2.8): every piece of the content hidden or empty, or no
 *       content slot. Then it leaves no trace and no node.</li>
 *   <li>Context page: a box filled in the tone's colour, the tone's icon,
 *       title and content. In a cell: the tone's icon and the content, no
 *       box, no title; in plain text the content only (P77 A, P90 A,
 *       RN14.4).</li>
 * </ul>
 */
@ConfigKind(value = "Alert", fieldName = "children", collection = true)
public class Alert extends AbstractPiece implements IBlockPiece, IComposite {

    @ConfigProperty(defaultValue = "NEUTRAL")
    private DisplayTone tone;
    @ConfigChild(allowed = AlertTitle.class)
    private AlertTitle title;
    @ConfigChild(allowed = AlertContent.class)
    private AlertContent content;

    public DisplayTone getTone() { return tone; }
    public void setTone(DisplayTone tone) { this.tone = tone; }

    public AlertTitle getTitle() { return title; }
    public void setTitle(AlertTitle title) { this.title = title; }

    public AlertContent getContent() { return content; }
    public void setContent(AlertContent content) { this.content = content; }

    /** The tone: NEUTRAL when none is stored. */
    public DisplayTone toneOrNeutral() {
        return tone == null ? DisplayTone.NEUTRAL : tone;
    }

    @Override
    public List<Slot> slots() {
        List<Slot> out = new ArrayList<>(2);
        if (title != null) out.add(title);
        if (content != null) out.add(content);
        return out;
    }
}

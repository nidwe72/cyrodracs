package sciens.cyrodracs.renderer;

/**
 * A word piece with a text role (renderables.md RN14.7, parley P82 A; phase
 * R2B): Text, Field, Range and Literal. The role is a property of a
 * production kind that belongs to step 2: it is described only while the step
 * 2 kinds are registered ({@code @ConfigProperty(requires = GroupTitle.class)}),
 * so production descriptors, type rows and the schema stay unchanged until
 * the V script of step 2.
 */
public interface IRolePiece extends IInlinePiece {

    /** The piece's own role; null: the slot's default (title in a title slot, else body). */
    TextRole getRole();
}

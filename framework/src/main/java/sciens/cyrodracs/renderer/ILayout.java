package sciens.cyrodracs.renderer;

/**
 * A container's layout node (renderables.md RN4, RN5, RN14.2; phase 1b-2): the
 * single child {@code layout} of a Box or the EntityRenderer, holding all the
 * layout's settings in one place. Changing HBox to VBox changes this node; the
 * children stay. A container without a layout node uses its default layout
 * with default settings (no row is stored, duck 14). Its code is the owner's
 * code plus {@code _layout}.
 */
public interface ILayout {

    /** The layout node's code ({@code <owner>_layout}). */
    String getCode();

    /** The settings sent in the Filled JSON as the container's value {@code layout} (RN8), defaults filled in. */
    java.util.Map<String, Object> toJson();
}

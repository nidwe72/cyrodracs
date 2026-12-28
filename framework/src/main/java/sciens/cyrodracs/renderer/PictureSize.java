package sciens.cyrodracs.renderer;

/**
 * The size of an {@link Icon} or {@link Image} (renderables.md RN14.1, RN14.6,
 * parley P80 A; phase R2B), the longer side from the theme: {@code icon} 24 px
 * (inline with text, but still a block), {@code small} 40 px (a list cell; fits
 * the 44 px row), {@code medium} 96 px (a card), {@code large} 240 px (a detail
 * page). In a cell any size is capped at the row height (the browser).
 */
public enum PictureSize {
    icon, small, medium, large
}

package sciens.cyrodracs.renderer;

/**
 * How an {@link Image} fills its square (renderables.md RN14.1, RN14.6; phase
 * R2B): {@code contain} (the whole picture, the default) or {@code cover} (the
 * square filled, the picture cut).
 */
public enum ImageFit {
    contain, cover
}

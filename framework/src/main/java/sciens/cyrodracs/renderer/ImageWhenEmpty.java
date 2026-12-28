package sciens.cyrodracs.renderer;

/**
 * What an {@link Image} does when its source is NULL (renderables.md RN14.6;
 * phase R2B): {@code hide} (the default, as every display leaf: not drawn) or
 * {@code keepSpace} (a neutral grey box of its size, so names in a list stay
 * aligned).
 */
public enum ImageWhenEmpty {
    hide, keepSpace
}

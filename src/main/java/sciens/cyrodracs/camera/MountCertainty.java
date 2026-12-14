package sciens.cyrodracs.camera;

/** How sure the source is that a lens existed for a mount (lenses.md L3.7, source {@code lens_mount.status}). */
public enum MountCertainty {
    /** ok */
    CERTAIN,
    /** teilweise */
    PARTLY,
    /** unklar */
    UNCLEAR
}

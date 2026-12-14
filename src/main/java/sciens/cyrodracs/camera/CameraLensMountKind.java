package sciens.cyrodracs.camera;

/**
 * How a lens attaches to the camera, from not standardized to standardized
 * (lenses.md L3.5; source {@code mount.kind} in brackets).
 */
public enum CameraLensMountKind {
    /** Non-standard thread or flange, often no shutter (fassung). */
    BARREL,
    /** Lens cells screwed into a shutter (verschluss). */
    SHUTTER,
    /** Built in, not interchangeable (fest). */
    FIXED,
    /** Standardized thread: M39, M42, T2 (gewinde). */
    THREAD,
    /** Bayonet: Nikon F, Canon EF (bajonett). */
    BAYONET,
    /** Interchangeable mount adapter such as Adaptall (adaptersystem). */
    ADAPTER_SYSTEM,
    /** Enlarger lens mount (vergroesserer). */
    ENLARGER,
    /** Cine mount (kino). */
    CINE,
    /** Anything else: front-cell systems, projection (sonstige). */
    OTHER
}

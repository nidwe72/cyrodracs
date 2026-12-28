package sciens.cyrodracs.renderer;

/**
 * How an {@link Each} shows its items (renderables.md RN2.4, P28 A; phase
 * 1b-4). The read-only table comes in step 3 with the Table's column records.
 */
public enum EachShowAs {
    /** Every item as its item renderer draws it (chips, a line), placed by the Each's layout. */
    chips,
    /** The items' plain strings joined with the separator into one text run. */
    text
}

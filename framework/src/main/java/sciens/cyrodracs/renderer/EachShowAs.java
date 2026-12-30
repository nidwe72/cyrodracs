package sciens.cyrodracs.renderer;

/**
 * How an {@link Each} shows its items (renderables.md RN2.4, P28 A; phase
 * 1b-4); the read-only table since phase 3-8 (RN2.8, P41 A, RN15.16 "3-8
 * built"), with the Table's column records.
 */
public enum EachShowAs {
    /** Every item as its item renderer draws it (chips, a line), placed by the Each's layout. */
    chips,
    /** The items' plain strings joined with the separator into one text run. */
    text,
    /**
     * A read-only table (phase 3-8): one row per item, one cell per column
     * record ({@link Each#getColumns()}; without columns one cell with the item
     * renderer's drawing), a header row with the columns' headers; no paging,
     * no editing. In a list cell the row that holds it grows (P41 A).
     */
    table
}

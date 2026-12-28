package sciens.cyrodracs.metamodel;

/**
 * One expected row of {@code app_config_type} (metamodel.md MM7): the type
 * code, the code of its parent type (null: none), {@code field_name},
 * {@code is_collection}, {@code is_enum} and {@code java_type}. Plain data;
 * {@link TypeRowView} derives these rows from the descriptors.
 */
public record TypeRow(String code, String parentCode, String fieldName, boolean collection,
                      boolean enumType, String javaType) {

    /**
     * The row as one line {@code code|parent|field_name|is_collection|is_enum|java_type},
     * {@code -} for a missing value and {@code 0}/{@code 1} for the flags: the
     * form the apps' type-row tests read from SQLite
     * ({@code SeederTypesMatchSnapshotTest}).
     */
    public String line() {
        return String.join("|", code, dash(parentCode), dash(fieldName), collection ? "1" : "0",
                enumType ? "1" : "0", dash(javaType));
    }

    /** Readable form for log lines and issues: {@code parent=…, field_name=…, …}. */
    public String describe() {
        return "parent=" + dash(parentCode) + ", field_name=" + dash(fieldName) + ", is_collection="
                + (collection ? 1 : 0) + ", is_enum=" + (enumType ? 1 : 0) + ", java_type=" + dash(javaType);
    }

    private static String dash(String s) {
        return s == null ? "-" : s;
    }
}

package sciens.cyrodracs.appconfig.web;

/**
 * One single-value child of a configuration node, for
 * {@code AppConfigMutationService.setChildValues}: the child row of type
 * {@code typeCode} gets this {@code code} / {@code enumValue}; both null
 * deletes it. A type path {@code "VisibilityRule/VisibilityExpressionRef"}
 * names a child of a single-value child, which is created when needed and
 * deleted with its last child.
 */
public record ChildValue(String typeCode, String code, String enumValue) {

    public boolean isDelete() {
        return (code == null || code.isEmpty()) && (enumValue == null || enumValue.isEmpty());
    }
}

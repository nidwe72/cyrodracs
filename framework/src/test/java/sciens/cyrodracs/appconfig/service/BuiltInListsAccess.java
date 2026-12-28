package sciens.cyrodracs.appconfig.service;

import java.util.List;

/** Test access to the built-in enum lists ({@link BuiltInLists}, package-private). */
public final class BuiltInListsAccess {

    private BuiltInListsAccess() {}

    /** The codes of {@code cy:enumValues:<enumName>}. */
    public static List<String> enumValues(String enumName) {
        return BuiltInLists.entries(BuiltInLists.ENUM_VALUES + enumName, BuiltInLists.CODE_RENDERER).stream()
                .map(i -> i.getCode()).toList();
    }
}

package sciens.cyrodracs.appconfig.web;

import java.util.List;

/**
 * A child inserted together with its parent in one change
 * ({@code AppConfigMutationService.insertNode} with children,
 * formDesigner.md DS4.1, DS6.2; phase D1a): a row of {@code typeCode} with
 * {@code code}, its single values ({@link ChildValue}) and its own children,
 * e.g. a Table's columns ({@code GridTableColumn} with key and header).
 */
public record InsertChild(String typeCode, String code, List<ChildValue> values, List<InsertChild> children) {

    public InsertChild {
        values = values == null ? List.of() : List.copyOf(values);
        children = children == null ? List.of() : List.copyOf(children);
    }
}

package sciens.cyrodracs.metamodel;

import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;

import java.util.List;

/** The rows the {@link ConfigTreeLoader} reads: children by parent and each row's type code. */
public interface ConfigRows {

    /** The child rows of a node, in load order (id order until the {@code position} column, MM4). */
    List<AppConfigObjectEntity> childrenOf(Long parentId);

    /**
     * The row's type code; null or empty when the row has no type. The source
     * reports such a row itself ({@code MISSING_TYPE}); the loader skips it.
     */
    String typeOf(AppConfigObjectEntity row);
}

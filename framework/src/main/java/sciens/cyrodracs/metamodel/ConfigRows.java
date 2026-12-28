package sciens.cyrodracs.metamodel;

import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;

import java.util.List;

/** The rows the {@link ConfigTreeLoader} reads: children by parent and each row's type code. */
public interface ConfigRows {

    /** The child rows of a node, in sibling order (position with NULL last, then id; MM4, P67 A). */
    List<AppConfigObjectEntity> childrenOf(Long parentId);

    /**
     * The row's type code; null or empty when the row has no type. The source
     * reports such a row itself ({@code MISSING_TYPE}); the loader skips it.
     */
    String typeOf(AppConfigObjectEntity row);
}

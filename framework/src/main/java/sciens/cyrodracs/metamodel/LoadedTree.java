package sciens.cyrodracs.metamodel;

import sciens.cyrodracs.appconfig.ConfigIssue;

import java.util.List;

/**
 * The result of {@link ConfigTreeLoader#load}: the object, the row ids of
 * its property values (also below it) and the problems met while loading.
 */
public record LoadedTree<T>(T root, NodeIds nodeIds, List<ConfigIssue> issues) {
}

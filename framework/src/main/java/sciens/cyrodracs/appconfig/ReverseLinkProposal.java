package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * A reverse link to an entity, a candidate for a table in its form
 * (formDesigner.md DS3.6, DS4.1, DS6.2; phase D1a): the entity
 * {@code entityType} has the many-to-one link {@code linkField} to it, e.g.
 * {@code addresses (Address.contact)}.
 *
 * <ul>
 *   <li>{@code suggestedCode}: the table's code ({@code addresses}; with a
 *       second link from the same entity {@code employmentsByOrganisation});</li>
 *   <li>{@code forms}: the forms of {@code entityType}, the row form to pick;
 *       {@code suggestedForm} the only one, else the fixed rule's pick (phase D2a);</li>
 *   <li>{@code suggestedColumns}: a few plain fields of {@code entityType} (its
 *       first four, in declaration order) for the table's columns;</li>
 *   <li>{@code bound}: the asked form has a table on this link already;</li>
 *   <li>{@code suggestedByRule} (phase D2a, FD45 A): the entity has two or
 *       more forms, so {@code suggestedForm} is the fixed rule's pick (the
 *       form used most as row form, else the first by code): the properties
 *       say "chosen for you".</li>
 * </ul>
 */
public record ReverseLinkProposal(String suggestedCode, String entityType, String entityLabel, String linkField,
                                  List<String> forms, String suggestedForm, List<String> suggestedColumns,
                                  boolean bound, boolean suggestedByRule) {}

package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * What changing a Table to inline forms (a FormRef) or back would do
 * (formDesigner.md DS4.17; FD42 A, FD43 A, D2-13; phase D2a, item a8): the
 * answer of the query {@code configKindChange(id, kind)}, the same code path
 * as the mutation {@code changeConfigNodeKind}, without a write. The
 * designer greys the menu entry with {@code reason} and names
 * {@code removes} and {@code warnings} in the confirmation.
 *
 * @param allowed  false: the change is refused, {@code reason} says why
 * @param reason   the refusal in the admin's words, null when allowed
 * @param removes  what goes, in the admin's words ("6 columns (type, street, …)",
 *                 "list allAddresses", "at most 3")
 * @param warnings what the change does not refuse but the admin should know
 *                 ("addressForm's Table employees is not drawn in inline forms")
 */
public record KindChange(boolean allowed, String reason, List<String> removes, List<String> warnings) {}

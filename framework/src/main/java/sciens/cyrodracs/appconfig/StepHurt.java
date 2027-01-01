package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * The answer of the query {@code recordsAStepWouldHurt} (formDesigner.md
 * DS4.19, FD48 A, FD49 A, FD60 A, FD66 A; phase D2a, item a6): the
 * visibility rules a step would newly put on fields, and the stored records
 * that would lose a value at their next save, "in this database" (advice,
 * not proof). Empty ({@code rules} empty, count 0) when the step adds no
 * rule a field does not have already.
 *
 * @param rules        the new rules, by expression code or path ("not path" with negate)
 * @param fields       the fields they hide (Input codes, or the bindings of a piece being added)
 * @param count        the records that would lose a value, at most {@link #CAP}
 * @param capped       more records than {@link #CAP}
 * @param exampleId    the first such record by id, or null
 * @param exampleLabel its label (the entity's first renderer, else "#id"), or null
 * @param exampleCount the limit mode (FD60 A; phase D4a, K5): the example's number of child records
 *                     ("Austrian Chess Federation (2 phones)"); null in the visibility mode
 */
public record StepHurt(List<String> rules, List<String> fields, int count, boolean capped, Long exampleId,
                       String exampleLabel, Integer exampleCount) {

    /** The visibility mode's answer (no child count). */
    public StepHurt(List<String> rules, List<String> fields, int count, boolean capped, Long exampleId,
                    String exampleLabel) {
        this(rules, fields, count, capped, exampleId, exampleLabel, null);
    }

    /** The most records counted (the question's mock-up: "more than 500"). */
    public static final int CAP = 500;

    public static final StepHurt NONE = new StepHurt(List.of(), List.of(), 0, false, null, null, null);
}

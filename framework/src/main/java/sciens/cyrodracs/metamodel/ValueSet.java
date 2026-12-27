package sciens.cyrodracs.metamodel;

/**
 * The allowed values of a text property with {@link ConfigProperty#valueSet()},
 * e.g. the app's entity type names. A value outside the set is reported and
 * left unset, like an unknown enum value.
 */
public interface ValueSet {

    boolean contains(String value);

    /** Code of the issue for a value outside the set, e.g. {@code UNKNOWN_ENTITY_TYPE}. */
    String issueCode();

    /** Ends "'X' is not …", e.g. {@code an entity type of demo.model}. */
    String describe();
}

package sciens.cyrodracs.metamodel;

/** A broken kind description (metamodel.md MM3): the message names the class and field. */
public class MetamodelException extends RuntimeException {
    public MetamodelException(String message) {
        super(message);
    }
}

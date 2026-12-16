package es.um.uschema.api;

/**
 * Runtime exception thrown when a U-Schema model file or directory cannot be loaded.
 */
public class USchemaLoadException extends RuntimeException {

    /** Creates a load exception with the given detail message. */
    public USchemaLoadException(String message) {
        super(message);
    }

    /** Creates a load exception with the given detail message and cause. */
    public USchemaLoadException(String message, Throwable cause) {
        super(message, cause);
    }
}

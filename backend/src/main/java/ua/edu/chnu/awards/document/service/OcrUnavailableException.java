package ua.edu.chnu.awards.document.service;

import java.io.Serial;

/**
 * The engine could not read the file now (unreachable, busy, out of time); the event stays in the registry and the
 * reading is retried.
 */
public class OcrUnavailableException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what happened
     * @param cause   the cause, may be null
     */
    public OcrUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}

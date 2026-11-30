package ua.edu.chnu.awards.document.service;

import java.io.Serial;

/**
 * The engine refused the file (413, 415, 422 or another answer that a retry would not change); the document is
 * marked failed at once.
 */
public class OcrRejectedException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String code;

    /**
     * Creates the exception.
     *
     * @param code    the engine's error code, e.g. {@code unreadable}
     * @param message what happened
     */
    public OcrRejectedException(String code, String message) {
        this(code, message, null);
    }

    /**
     * Creates the exception with its cause.
     *
     * @param code    the engine's error code
     * @param message what happened
     * @param cause   the cause
     */
    public OcrRejectedException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /**
     * Returns the engine's error code.
     *
     * @return the code
     */
    public String getCode() {
        return code;
    }
}

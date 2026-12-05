package ua.edu.chnu.awards.ocr;

import java.io.Serial;

/**
 * A request the engine refuses or cannot finish, with the HTTP status and a stable code for the client.
 */
public final class ReadFailure extends Exception {

    public static final int PAYLOAD_TOO_LARGE = 413;
    public static final int UNSUPPORTED_MEDIA_TYPE = 415;
    public static final int UNPROCESSABLE = 422;
    public static final int SERVICE_UNAVAILABLE = 503;
    public static final int TIMEOUT = 504;

    @Serial
    private static final long serialVersionUID = 1L;

    private final int status;
    private final String code;

    /**
     * Creates a failure.
     *
     * @param status the HTTP status
     * @param code the stable error code
     * @param message a short explanation for the log and the client
     */
    public ReadFailure(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /**
     * Creates a failure caused by another exception.
     *
     * @param status the HTTP status
     * @param code the stable error code
     * @param message a short explanation for the log and the client
     * @param cause the cause
     */
    public ReadFailure(int status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    /**
     * Creates the answer for an input over the size limit.
     *
     * @param limit the limit in bytes
     * @return the failure
     */
    public static ReadFailure tooLarge(long limit) {
        return new ReadFailure(PAYLOAD_TOO_LARGE, "too-large", "The input is over " + limit + " bytes");
    }

    /**
     * Creates the answer for an input that cannot be read.
     *
     * @param message what was wrong
     * @return the failure
     */
    public static ReadFailure unreadable(String message) {
        return new ReadFailure(UNPROCESSABLE, "unreadable", message);
    }

    /**
     * Creates the answer for an input that cannot be read, keeping the cause.
     *
     * @param message what was wrong
     * @param cause the cause
     * @return the failure
     */
    public static ReadFailure unreadable(String message, Throwable cause) {
        return new ReadFailure(UNPROCESSABLE, "unreadable", message, cause);
    }

    /**
     * Creates the answer for a job stopped at the time limit.
     *
     * @return the failure
     */
    public static ReadFailure timeout() {
        return new ReadFailure(TIMEOUT, "timeout", "The job was stopped at the time limit");
    }

    /**
     * Returns the HTTP status.
     *
     * @return the status
     */
    public int status() {
        return status;
    }

    /**
     * Returns the stable error code.
     *
     * @return the code
     */
    public String code() {
        return code;
    }
}

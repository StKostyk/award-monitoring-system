package ua.edu.chnu.awards.document.service;

/**
 * Reads the text of a certificate. The adapter of the Tesseract container is {@link HttpOcrEngine}; another engine
 * would be another adapter.
 */
public interface OcrEngine {

    /**
     * Reads a file.
     *
     * @param content  the file
     * @param mimeType its media type: PNG, JPEG, WEBP or PDF
     * @return the reading
     * @throws OcrUnavailableException when the engine cannot be reached, is busy or ran out of time; worth a retry
     * @throws OcrRejectedException    when the engine refused the file; a retry would fail again
     */
    OcrReading read(byte[] content, String mimeType);

    /**
     * Whether the engine answers its health check.
     *
     * @return true when it is ready
     */
    boolean isReady();
}

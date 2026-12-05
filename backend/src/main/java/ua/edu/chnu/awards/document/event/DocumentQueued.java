package ua.edu.chnu.awards.document.event;

/**
 * A certificate or diploma was stored and waits to be read by the OCR engine; recorded in the event registry, so
 * the reading is retried until it completes.
 *
 * @param documentId the document
 */
public record DocumentQueued(long documentId) {
}

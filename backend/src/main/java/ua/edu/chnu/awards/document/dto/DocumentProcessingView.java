package ua.edu.chnu.awards.document.dto;

import java.time.Instant;

import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;

/**
 * Where the reading of a document stands.
 *
 * @param status      the reading status
 * @param processedAt when the reading finished, null before
 */
public record DocumentProcessingView(DocumentProcessingStatus status, Instant processedAt) {

    /**
     * The reading state of a document.
     *
     * @param document the document
     * @return the view
     */
    public static DocumentProcessingView of(Document document) {
        return new DocumentProcessingView(document.getProcessingStatus(), document.getProcessedAt());
    }
}

package ua.edu.chnu.awards.document.service;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.document.config.OcrProperties;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.document.event.DocumentQueued;
import ua.edu.chnu.awards.document.event.ObjectStored;

import lombok.RequiredArgsConstructor;

/**
 * The events of an upload: the stored object, cleaned up if the row is rolled back, and the reading by the OCR
 * engine of certificates and diplomas while reading is enabled.
 */
@Component
@RequiredArgsConstructor
public class UploadEvents {

    private static final Set<DocumentType> READ_TYPES = EnumSet.of(DocumentType.CERTIFICATE, DocumentType.DIPLOMA);

    private final ApplicationEventPublisher events;
    private final OcrProperties properties;

    /**
     * Records that an object was written for a row not committed yet; it is removed if the transaction rolls back.
     *
     * @param key the object key
     */
    public void objectStored(String key) {
        events.publishEvent(new ObjectStored(key));
    }

    /**
     * The status a new document starts with.
     *
     * @param type what the document is
     * @return {@link DocumentProcessingStatus#PENDING} when it will be read, otherwise
     *     {@link DocumentProcessingStatus#SKIPPED}
     */
    public DocumentProcessingStatus initialStatus(DocumentType type) {
        return properties.enabled() && READ_TYPES.contains(type)
            ? DocumentProcessingStatus.PENDING : DocumentProcessingStatus.SKIPPED;
    }

    /**
     * Records the event that has a pending document read after the commit; call inside the upload transaction.
     *
     * @param document the saved document
     */
    public void queue(Document document) {
        if (document.getProcessingStatus() == DocumentProcessingStatus.PENDING) {
            events.publishEvent(new DocumentQueued(document.getId()));
        }
    }
}

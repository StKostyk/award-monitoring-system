package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.document.config.OcrProperties;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * The short transactions around one reading: the start of an attempt and its outcome. The engine is called
 * between them, outside any transaction.
 */
@Component
@RequiredArgsConstructor
public class ReadingRecorder {

    /** Key of the attempt count in {@code parsed_metadata}. */
    public static final String ATTEMPTS = "attempts";

    private static final int CONFIDENCE_SCALE = 4;

    private final DocumentRepository documents;
    private final OcrProperties properties;
    private final Clock clock;

    /**
     * Starts an attempt when the document still exists and its reading is due.
     *
     * @param documentId the document
     * @return the attempt, empty when there is nothing to read
     */
    @Transactional
    public Optional<Attempt> begin(long documentId) {
        return documents.findById(documentId)
            .filter(document -> document.getProcessingStatus().isDue())
            .map(document -> {
                int attempt = attempts(document) + 1;
                document.startReading(Map.of(ATTEMPTS, attempt));
                return new Attempt(documentId, document.getStorageKey(), document.getMimeType(), attempt);
            });
    }

    /**
     * Stores a reading: {@code COMPLETED} at or above the threshold, {@code MANUAL_REVIEW} below it.
     *
     * @param attempt the attempt
     * @param reading what the engine read
     * @return the status stored, empty when the document is gone or no longer being read
     */
    @Transactional
    public Optional<DocumentProcessingStatus> succeed(Attempt attempt, OcrReading reading) {
        return reading(attempt.documentId()).map(document -> {
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("engine", reading.engine());
            metadata.put("source", reading.source());
            metadata.put(ATTEMPTS, attempt.number());
            metadata.put("pages", reading.pages());
            metadata.put("millis", reading.millis());
            metadata.put("text", truncate(reading.text()));
            metadata.put("fields", Map.of());
            BigDecimal confidence = BigDecimal.valueOf(reading.confidence()).max(BigDecimal.ZERO)
                .min(BigDecimal.ONE).setScale(CONFIDENCE_SCALE, RoundingMode.HALF_UP);
            DocumentProcessingStatus status = confidence.compareTo(properties.threshold()) >= 0
                ? DocumentProcessingStatus.COMPLETED : DocumentProcessingStatus.MANUAL_REVIEW;
            document.finishReading(status, confidence, metadata, Instant.now(clock));
            return status;
        });
    }

    /**
     * Marks the reading failed.
     *
     * @param attempt the attempt
     * @param error   the engine's error code or {@code unavailable}
     * @return true when the document was marked
     */
    @Transactional
    public boolean fail(Attempt attempt, String error) {
        return reading(attempt.documentId()).map(document -> {
            document.finishReading(DocumentProcessingStatus.FAILED, null,
                Map.of(ATTEMPTS, attempt.number(), "error", error), Instant.now(clock));
            return true;
        }).orElse(false);
    }

    private Optional<Document> reading(long documentId) {
        return documents.findById(documentId)
            .filter(document -> document.getProcessingStatus() == DocumentProcessingStatus.PROCESSING);
    }

    private String truncate(String text) {
        return text.length() > properties.maxTextLength() ? text.substring(0, properties.maxTextLength()) : text;
    }

    private static int attempts(Document document) {
        return document.getParsedMetadata().get(ATTEMPTS) instanceof Number number ? number.intValue() : 0;
    }

    /**
     * One reading attempt of a document.
     *
     * @param documentId the document
     * @param storageKey where its content is
     * @param mimeType   its media type
     * @param number     the attempt, from 1
     */
    public record Attempt(long documentId, String storageKey, String mimeType, int number) {
    }
}

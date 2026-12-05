package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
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

    private static final int CONFIDENCE_SCALE = DocumentReadingUtils.CONFIDENCE_SCALE;

    private final DocumentRepository documents;
    private final OcrProperties properties;
    private final FieldExtractor extractor;
    private final DocumentCheck check;
    private final FieldReviewStore reviews;
    private final Clock clock;
    private final FieldModel model;
    private final RiskThresholds thresholds;

    /**
     * Starts an attempt when the document still exists and its reading is due; the reviewer marks of the previous
     * reading are removed.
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
                reviews.clear(documentId);
                return new Attempt(documentId, document.getStorageKey(), document.getMimeType(), attempt);
            });
    }

    /**
     * Stores a reading with the fields extracted from it: {@code COMPLETED} when the weakest of title, issuer and
     * date reaches the threshold in force, {@code MANUAL_REVIEW} otherwise (AC-3.4); while the field model is on, the
     * weakest is the lowest calibrated probability, a missing field counting 0, and the threshold the one the document
     * check uses (AC-4.2). The issuer names learned from the
     * corrections apply for the owner of the award (AC-5.3).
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
            Map<String, FieldExtractor.Field> fields = extractor.extract(reading.lines(), reading.kind(),
                document.getAward().getOwner().getId());
            Map<String, Object> numbers = ReadingFeaturesUtils.document(reading);
            Map<String, Map<String, Object>> stored = new LinkedHashMap<>();
            fields.forEach((key, field) -> stored.put(key, stored(key, field, numbers)));
            metadata.put("fields", stored);
            BigDecimal confidence = model.active() ? lowestProbability(fields, numbers)
                : DocumentReadingUtils.unit(FieldExtractor.score(fields));
            DocumentProcessingStatus status = confidence.compareTo(thresholds.inForce()) >= 0
                ? DocumentProcessingStatus.COMPLETED : DocumentProcessingStatus.MANUAL_REVIEW;
            document.finishReading(status, confidence, metadata, Instant.now(clock));
            check.refresh(document.getAward());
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
            check.refresh(document.getAward());
            return true;
        }).orElse(false);
    }

    private BigDecimal lowestProbability(Map<String, FieldExtractor.Field> fields, Map<String, Object> numbers) {
        BigDecimal lowest = BigDecimal.ONE.setScale(CONFIDENCE_SCALE);
        for (String key : DocumentCheck.FIELDS) {
            FieldExtractor.Field field = fields.get(key);
            lowest = lowest.min(field == null ? BigDecimal.ZERO.setScale(CONFIDENCE_SCALE)
                : model.probability(key, BigDecimal.valueOf(field.confidence()),
                    ReadingFeaturesUtils.field(key, field, numbers)));
        }
        return lowest;
    }

    private static Map<String, Object> stored(String key, FieldExtractor.Field field, Map<String, Object> numbers) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("value", field.value());
        stored.put("confidence", field.confidence());
        if (field.recognised() != null) {
            stored.put(CorrectionRecorder.RECOGNISED, field.recognised());
        }
        Map<String, Object> features = ReadingFeaturesUtils.field(key, field, numbers);
        if (!features.isEmpty()) {
            stored.put(ReadingFeaturesUtils.FEATURES, features);
        }
        return stored;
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

package ua.edu.chnu.awards.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import ua.edu.chnu.awards.document.config.OcrProperties;
import ua.edu.chnu.awards.document.event.DocumentQueued;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Reads a queued certificate after the upload commits (Feature 3.2, ADR-025). The event is recorded in the
 * registry: an attempt that ends with the engine unreachable, busy or out of time throws, so the registry delivers
 * the event again at the retry interval, until {@code app.ocr.max-attempts} marks the document failed. Redelivered
 * events of documents already read, deleted or erased change nothing. A storage failure counts as an unavailable
 * engine; an attempt beyond the limit, left by failures of another kind, marks the document failed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentProcessing {

    private final ReadingRecorder recorder;
    private final ObjectStorage storage;
    private final OcrEngine engine;
    private final OcrProperties properties;

    /**
     * Reads the document of the event.
     *
     * @param event the committed upload
     * @throws OcrUnavailableException when the engine could not read it now and attempts are left, to have the
     *                                 event delivered again
     */
    @Async
    @TransactionalEventListener
    public void onDocumentQueued(DocumentQueued event) {
        Optional<ReadingRecorder.Attempt> started = recorder.begin(event.documentId());
        if (started.isEmpty()) {
            return;
        }
        ReadingRecorder.Attempt attempt = started.get();
        if (attempt.number() > properties.maxAttempts()) {
            log.warn("Document {} not read after {} attempts that ended in errors", attempt.documentId(),
                attempt.number() - 1);
            recorder.fail(attempt, "error");
            return;
        }
        try {
            Optional<byte[]> content = content(attempt.storageKey());
            if (content.isEmpty()) {
                log.error("Object of document {} is missing from the storage; reading failed", attempt.documentId());
                recorder.fail(attempt, "content-missing");
                return;
            }
            OcrReading reading = engine.read(content.get(), attempt.mimeType());
            recorder.succeed(attempt, reading).ifPresent(status ->
                log.info("Document {} read: {} in {} ms, attempt {}", attempt.documentId(), status,
                    reading.millis(), attempt.number()));
        } catch (OcrRejectedException e) {
            log.warn("Document {} refused by the engine: {}", attempt.documentId(), e.getCode());
            recorder.fail(attempt, e.getCode());
        } catch (OcrUnavailableException e) {
            if (attempt.number() >= properties.maxAttempts()) {
                log.warn("Document {} not read after {} attempts: {}", attempt.documentId(), attempt.number(),
                    e.getMessage());
                recorder.fail(attempt, "unavailable");
                return;
            }
            log.info("Document {} attempt {} of {}: {}; retried later", attempt.documentId(), attempt.number(),
                properties.maxAttempts(), e.getMessage());
            throw e;
        }
    }

    private Optional<byte[]> content(String key) {
        Optional<InputStream> stream;
        try {
            stream = storage.get(key);
        } catch (StorageUnavailableException e) {
            throw new OcrUnavailableException("The document storage could not be reached", e);
        }
        if (stream.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = stream.get()) {
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new OcrUnavailableException("The document could not be read from the storage", e);
        }
    }
}

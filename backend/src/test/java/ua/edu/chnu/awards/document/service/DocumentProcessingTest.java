package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.event.DocumentQueued;

class DocumentProcessingTest {

    private static final long DOCUMENT_ID = 7L;
    private static final String KEY = "awards/5/key";
    private static final byte[] CONTENT = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);

    private final ReadingRecorder recorder = mock(ReadingRecorder.class);
    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final OcrEngine engine = mock(OcrEngine.class);
    private final DocumentProcessing processing = new DocumentProcessing(recorder, storage, engine,
        OcrPropertiesHelper.reading(true));

    @Test
    void ac2_2_aDueDocumentIsReadFromTheStorageAndItsReadingStored() {
        ReadingRecorder.Attempt attempt = attempt(1);
        OcrReading reading = reading();
        when(engine.read(CONTENT, "application/pdf")).thenReturn(reading);
        when(recorder.succeed(attempt, reading)).thenReturn(Optional.of(DocumentProcessingStatus.COMPLETED));

        processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID));

        verify(recorder).succeed(attempt, reading);
        verify(recorder, never()).fail(any(), any());
    }

    @Test
    void ac2_5_ac2_6_aDocumentReadAlreadyOrGoneChangesNothingAndCallsNoEngine() {
        when(recorder.begin(DOCUMENT_ID)).thenReturn(Optional.empty());

        processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID));

        verifyNoInteractions(storage, engine);
    }

    @Test
    void ac2_4_aRefusalFailsTheDocumentAtOnce() {
        ReadingRecorder.Attempt attempt = attempt(1);
        when(engine.read(any(), any())).thenThrow(new OcrRejectedException("unreadable", "422"));

        processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID));

        verify(recorder).fail(attempt, "unreadable");
    }

    @Test
    void ac2_4_anUnavailableEngineIsRetriedWhileAttemptsAreLeft() {
        ReadingRecorder.Attempt attempt = attempt(2);
        when(engine.read(any(), any())).thenThrow(new OcrUnavailableException("503 busy", null));

        assertThatThrownBy(() -> processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID)))
            .isInstanceOf(OcrUnavailableException.class);
        verify(recorder, never()).fail(attempt, "unavailable");
    }

    @Test
    void ac2_4_theLastAttemptFailsTheDocumentAndCompletesTheEvent() {
        ReadingRecorder.Attempt attempt = attempt(OcrPropertiesHelper.MAX_ATTEMPTS);
        when(engine.read(any(), any())).thenThrow(new OcrUnavailableException("unreachable", null));

        processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID));

        verify(recorder).fail(attempt, "unavailable");
    }

    @Test
    void anUnreachableStorageIsRetriedLikeAnUnavailableEngine() {
        ReadingRecorder.Attempt attempt = new ReadingRecorder.Attempt(DOCUMENT_ID, KEY, "application/pdf", 1);
        when(recorder.begin(DOCUMENT_ID)).thenReturn(Optional.of(attempt));
        when(storage.get(KEY)).thenThrow(new StorageUnavailableException(new RuntimeException("down")));

        assertThatThrownBy(() -> processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID)))
            .isInstanceOf(OcrUnavailableException.class);
        verifyNoInteractions(engine);
    }

    @Test
    void anAttemptBeyondTheLimitFailsTheDocumentWithoutReadingIt() {
        ReadingRecorder.Attempt attempt = new ReadingRecorder.Attempt(DOCUMENT_ID, KEY, "application/pdf",
            OcrPropertiesHelper.MAX_ATTEMPTS + 1);
        when(recorder.begin(DOCUMENT_ID)).thenReturn(Optional.of(attempt));

        processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID));

        verify(recorder).fail(attempt, "error");
        verifyNoInteractions(storage, engine);
    }

    @Test
    void aMissingObjectFailsTheDocumentWithoutAnEngineCall() {
        ReadingRecorder.Attempt attempt = new ReadingRecorder.Attempt(DOCUMENT_ID, KEY, "application/pdf", 1);
        when(recorder.begin(DOCUMENT_ID)).thenReturn(Optional.of(attempt));
        when(storage.get(KEY)).thenReturn(Optional.empty());

        processing.onDocumentQueued(new DocumentQueued(DOCUMENT_ID));

        verify(recorder).fail(attempt, "content-missing");
        verifyNoInteractions(engine);
    }

    private ReadingRecorder.Attempt attempt(int number) {
        ReadingRecorder.Attempt attempt = new ReadingRecorder.Attempt(DOCUMENT_ID, KEY, "application/pdf", number);
        when(recorder.begin(DOCUMENT_ID)).thenReturn(Optional.of(attempt));
        when(storage.get(KEY)).thenReturn(Optional.of(new ByteArrayInputStream(CONTENT)));
        return attempt;
    }

    private static OcrReading reading() {
        return new OcrReading("OCR", "ПОЧЕСНА ГРАМОТА", 0.86, 1, 6400,
            Map.of("name", "tesseract", "version", "5.3.4", "languages", "ukr+eng"));
    }
}

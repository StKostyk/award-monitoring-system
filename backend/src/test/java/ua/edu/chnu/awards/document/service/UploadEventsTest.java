package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.document.event.DocumentQueued;

class UploadEventsTest {

    private static final long DOCUMENT_ID = 7L;

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final UploadEvents queue = new UploadEvents(events, OcrPropertiesHelper.reading(true));

    @Test
    void ac2_1_certificatesAndDiplomasStartPendingAndAreQueued() {
        assertThat(queue.initialStatus(DocumentType.CERTIFICATE)).isEqualTo(DocumentProcessingStatus.PENDING);
        assertThat(queue.initialStatus(DocumentType.DIPLOMA)).isEqualTo(DocumentProcessingStatus.PENDING);

        queue.queue(document(DocumentProcessingStatus.PENDING));

        verify(events).publishEvent(new DocumentQueued(DOCUMENT_ID));
    }

    @Test
    void ac2_3_otherTypesAndADisabledReaderAreSkippedWithoutAnEvent() {
        UploadEvents disabled = new UploadEvents(events, OcrPropertiesHelper.reading(false));

        assertThat(queue.initialStatus(DocumentType.SUPPORTING_DOCUMENT)).isEqualTo(DocumentProcessingStatus.SKIPPED);
        assertThat(queue.initialStatus(DocumentType.PHOTO)).isEqualTo(DocumentProcessingStatus.SKIPPED);
        assertThat(disabled.initialStatus(DocumentType.CERTIFICATE)).isEqualTo(DocumentProcessingStatus.SKIPPED);
        queue.queue(document(DocumentProcessingStatus.SKIPPED));

        verifyNoInteractions(events);
    }

    private static Document document(DocumentProcessingStatus status) {
        Document document = Document.builder().processingStatus(status).build();
        ReflectionTestUtils.setField(document, "id", DOCUMENT_ID);
        return document;
    }
}

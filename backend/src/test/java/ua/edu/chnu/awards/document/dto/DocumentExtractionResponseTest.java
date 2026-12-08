package ua.edu.chnu.awards.document.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.service.FieldModel;
import ua.edu.chnu.awards.document.service.FieldModelFixture;

class DocumentExtractionResponseTest {

    private static final ThresholdInForce REVIEW_BELOW = found("0.7");

    private static final FieldModel OFF = FieldModel.disabled();

    private static final Instant DONE = Instant.parse("2026-11-30T10:00:00Z");

    @Test
    void ac2_7_aDocumentStillBeingReadHasAStatusAndNothingElse() {
        Document document = document(DocumentProcessingStatus.PROCESSING);
        document.startReading(Map.of("attempts", 1));

        DocumentExtractionResponse extraction = DocumentExtractionResponse.of(document, OFF, REVIEW_BELOW);

        assertThat(extraction.status()).isEqualTo(DocumentProcessingStatus.PROCESSING);
        assertThat(extraction.confidence()).isNull();
        assertThat(extraction.source()).isNull();
        assertThat(extraction.fields()).isEqualTo(new DocumentExtractionResponse.Fields(null, null, null, null));
    }

    @Test
    void aReadDocumentGivesItsSourceConfidenceAndTheFieldsFound() {
        Document document = document(DocumentProcessingStatus.PROCESSING);
        document.finishReading(DocumentProcessingStatus.MANUAL_REVIEW, new BigDecimal("0.6500"), Map.of(
            "source", "TEXT_LAYER", "text", "ПОЧЕСНА ГРАМОТА",
            "fields", Map.of("titleUk", Map.of("value", "Почесна грамота", "confidence", 0.91),
                "awardDate", Map.of("value", "2024-03-15", "confidence", 0.65),
                "awardingOrganization", Map.of("confidence", 0.5))), DONE);

        DocumentExtractionResponse extraction = DocumentExtractionResponse.of(document, OFF, REVIEW_BELOW);

        assertThat(extraction.processedAt()).isEqualTo(DONE);
        assertThat(extraction.source()).isEqualTo("TEXT_LAYER");
        assertThat(extraction.confidence()).isEqualByComparingTo("0.65");
        assertThat(extraction.fields().titleUk().value()).isEqualTo("Почесна грамота");
        assertThat(extraction.fields().titleUk().needsReview()).isFalse();
        assertThat(extraction.fields().awardDate().needsReview()).isTrue();
        assertThat(extraction.fields().awardingOrganization()).isNull();
        assertThat(extraction.fields().descriptionUk()).isNull();
        assertThat(extraction.fields().titleUk().probability()).isNull();
    }

    @Test
    void ac1_ac2_withTheModelOnAFieldIsJudgedByItsProbabilityAgainstTheThresholdInForce() {
        FieldModel model = FieldModelFixture.shipped();
        Document document = document(DocumentProcessingStatus.PROCESSING);
        document.finishReading(DocumentProcessingStatus.MANUAL_REVIEW, new BigDecimal("0.6500"), Map.of(
            "source", "OCR",
            "fields", Map.of("titleUk", Map.of("value", "Почесна грамота", "confidence", 0.91))), DONE);
        BigDecimal probability = model.probability("titleUk", new BigDecimal("0.91"), Map.of());

        DocumentExtractionResponse below = DocumentExtractionResponse.of(document, model, found("0.95"));
        DocumentExtractionResponse reached = DocumentExtractionResponse.of(document, model, found("0.92"));
        DocumentExtractionResponse none = DocumentExtractionResponse.of(document, model,
            new ThresholdInForce(BigDecimal.ONE, false));
        assertThat(none.fields().titleUk().needsReview()).isTrue();

        assertThat(probability).isBetween(new BigDecimal("0.92"), new BigDecimal("0.95"));
        assertThat(below.fields().titleUk().probability()).isEqualByComparingTo(probability);
        assertThat(below.fields().titleUk().confidence()).isEqualByComparingTo("0.91");
        assertThat(below.fields().titleUk().needsReview()).isTrue();
        assertThat(reached.fields().titleUk().needsReview()).isFalse();
    }

    private static ThresholdInForce found(String value) {
        return new ThresholdInForce(new BigDecimal(value), true);
    }

    private static Document document(DocumentProcessingStatus status) {
        Document document = Document.builder().processingStatus(status).build();
        ReflectionTestUtils.setField(document, "id", 7L);
        return document;
    }
}

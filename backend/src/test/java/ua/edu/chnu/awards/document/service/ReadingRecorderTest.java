package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.test.util.ReflectionTestUtils;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.repository.DocumentRepository;
import ua.edu.chnu.awards.organization.service.OrganizationLookup;
import ua.edu.chnu.awards.user.entity.User;

class ReadingRecorderTest {

    private static final long DOCUMENT_ID = 7L;
    private static final int TEXT_LIMIT = 20_000;
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private static final String CERTIFICATE = """
        Міністерство освіти і науки України
        ПОЧЕСНА ГРАМОТА
        за сумлінну працю
        Наказ № 12 від 15.03.2024""";

    private static final long OWNER_ID = 3L;

    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final DocumentCheck check = mock(DocumentCheck.class);
    private final FieldReviewStore reviews = mock(FieldReviewStore.class);
    private final ReadingRecorder recorder = new ReadingRecorder(documents, OcrPropertiesHelper.reading(true),
        new FieldExtractor(new IssuerMatcher(mock(OrganizationLookup.class)), mock(IssuerAliases.class), clock),
        check, reviews, clock, FieldModel.disabled(), OcrPropertiesHelper.thresholds(FieldModel.disabled(), "0.96"));

    @Test
    void ac2_2_ac3_anAttemptMovesTheDocumentToProcessingCountsTheAttemptsAndClearsTheMarks() {
        Document document = document(DocumentProcessingStatus.PENDING);

        ReadingRecorder.Attempt first = recorder.begin(DOCUMENT_ID).orElseThrow();
        ReadingRecorder.Attempt second = recorder.begin(DOCUMENT_ID).orElseThrow();

        verify(reviews, times(2)).clear(DOCUMENT_ID);
        assertThat(first.number()).isEqualTo(1);
        assertThat(second.number()).isEqualTo(2);
        assertThat(second.storageKey()).isEqualTo("awards/5/key");
        assertThat(document.getProcessingStatus()).isEqualTo(DocumentProcessingStatus.PROCESSING);
        assertThat(document.getParsedMetadata()).containsEntry(ReadingRecorder.ATTEMPTS, 2);
    }

    @Test
    void ac2_5_ac2_6_aDocumentReadSkippedOrGoneStartsNoAttempt() {
        document(DocumentProcessingStatus.COMPLETED);
        assertThat(recorder.begin(DOCUMENT_ID)).isEmpty();
        document(DocumentProcessingStatus.SKIPPED);
        assertThat(recorder.begin(DOCUMENT_ID)).isEmpty();
        when(documents.findById(DOCUMENT_ID)).thenReturn(Optional.empty());
        assertThat(recorder.begin(DOCUMENT_ID)).isEmpty();
    }

    @Test
    void ac3_4_aReadingWhoseWeakestFieldReachesTheThresholdCompletesWithItsFields() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        assertThat(recorder.succeed(attempt(2), reading(0.7, CERTIFICATE)))
            .contains(DocumentProcessingStatus.COMPLETED);
        assertThat(document.getConfidenceScore()).isEqualByComparingTo("0.7");
        assertThat(document.getProcessedAt()).isEqualTo(NOW);
        assertThat(document.getParsedMetadata()).containsEntry("source", "OCR").containsEntry("text", CERTIFICATE)
            .containsEntry(ReadingRecorder.ATTEMPTS, 2).containsEntry("pages", 1).containsKey("engine");
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) document.getParsedMetadata().get("fields");
        assertThat(plain(fields.get(FieldExtractor.DATE))).isEqualTo(Map.of("value", "2024-03-15", "confidence", 0.7));
        assertThat(fields).containsKeys(FieldExtractor.TITLE, FieldExtractor.DESCRIPTION, FieldExtractor.ISSUER);

        Document low = document(DocumentProcessingStatus.PROCESSING);
        assertThat(recorder.succeed(attempt(1), reading(0.6999, CERTIFICATE)))
            .contains(DocumentProcessingStatus.MANUAL_REVIEW);
        assertThat(low.getConfidenceScore()).isEqualByComparingTo(new BigDecimal("0.6999"));
    }

    @Test
    void ac4_2_withTheModelOnTheStatusFollowsTheLowestCalibratedProbability() {
        FieldModel model = FieldModelFixture.shipped();
        Document document = document(DocumentProcessingStatus.PROCESSING);

        modelled(model, "0.96").succeed(attempt(1), reading(0.9, CERTIFICATE)).orElseThrow();

        assertThat(document.getConfidenceScore()).isEqualByComparingTo(lowest(model, document))
            .isNotEqualByComparingTo("0.9");
    }

    @Test
    void ac3_theStatusOfANewReadingFollowsTheThresholdInForceLikeTheReviewPane() {
        FieldModel model = FieldModelFixture.shipped();
        Document document = document(DocumentProcessingStatus.PROCESSING);
        modelled(model, "0.96").succeed(attempt(1), reading(0.9, CERTIFICATE)).orElseThrow();
        BigDecimal lowest = lowest(model, document);
        String reached = lowest.toPlainString();
        String missed = lowest.add(new BigDecimal("0.0001")).toPlainString();

        document.startReading(Map.of("attempts", 2));
        DocumentProcessingStatus atThreshold = modelled(model, reached).succeed(attempt(2), reading(0.9, CERTIFICATE))
            .orElseThrow();
        document.startReading(Map.of("attempts", 3));
        DocumentProcessingStatus belowThreshold = modelled(model, missed)
            .succeed(attempt(3), reading(0.9, CERTIFICATE)).orElseThrow();

        assertThat(atThreshold).isEqualTo(DocumentProcessingStatus.COMPLETED);
        assertThat(belowThreshold).isEqualTo(DocumentProcessingStatus.MANUAL_REVIEW);
    }

    private ReadingRecorder modelled(FieldModel model, String threshold) {
        return new ReadingRecorder(documents, OcrPropertiesHelper.reading(true),
            new FieldExtractor(new IssuerMatcher(mock(OrganizationLookup.class)), mock(IssuerAliases.class), clock),
            check, reviews, clock, model, OcrPropertiesHelper.thresholds(model, threshold));
    }

    private static BigDecimal lowest(FieldModel model, Document document) {
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) document.getParsedMetadata().get("fields");
        return DocumentCheck.FIELDS.stream()
            .map(key -> model.probability(key,
                BigDecimal.valueOf(((Number) ((Map<?, ?>) fields.get(key)).get("confidence")).doubleValue()),
                features(fields, key)))
            .min(BigDecimal::compareTo).orElseThrow();
    }

    @Test
    void ac71_anIssuerFromALearnedAliasKeepsTheSuggestionItReplaced() {
        IssuerAliases aliases = mock(IssuerAliases.class);
        when(aliases.lookup(ArgumentMatchers.eq(OWNER_ID), ArgumentMatchers.anyString()))
            .thenReturn(Optional.of(new IssuerAliases.Alias("Шаховий клуб", true)));
        ReadingRecorder learning = new ReadingRecorder(documents, OcrPropertiesHelper.reading(true),
            new FieldExtractor(new IssuerMatcher(mock(OrganizationLookup.class)), aliases, clock), check, reviews,
            clock, FieldModel.disabled(), OcrPropertiesHelper.thresholds(FieldModel.disabled(), "0.96"));
        Document document = document(DocumentProcessingStatus.PROCESSING);

        learning.succeed(attempt(1), reading(0.9, CERTIFICATE));

        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) document.getParsedMetadata().get("fields");
        assertThat(plain(fields.get(FieldExtractor.ISSUER))).isEqualTo(Map.of("value", "Шаховий клуб",
            "confidence", 0.9, CorrectionRecorder.RECOGNISED, "Міністерство освіти і науки України"));
        assertThat(plain(fields.get(FieldExtractor.DATE))).isEqualTo(Map.of("value", "2024-03-15", "confidence", 0.9));
        assertThat(features(fields, FieldExtractor.ISSUER)).containsEntry("rule", "ANCHORED")
            .containsEntry("issuerSimilarity", 1.0);
    }

    @Test
    void ac1_2_eachStoredFieldKeepsItsFeaturesAndTheDocumentNumbersWithoutText() {
        Document document = document(DocumentProcessingStatus.PROCESSING);
        OcrReading reading = new OcrReading("OCR", CERTIFICATE, 0.8, 2, 900, Map.of("name", "tesseract"),
            List.of(new OcrReading.Line("Міністерство освіти і науки України", 0.9),
                new OcrReading.Line("ПОЧЕСНА ГРАМОТА", 0.7),
                new OcrReading.Line("за сумлінну працю", 0.8),
                new OcrReading.Line("Наказ № 12 від 15.03.2024", 0.6, 2)),
            List.of(new OcrReading.PageFeatures(1, 2.5, 0.6), new OcrReading.PageFeatures(2, -4.0, 0.4)), null);

        recorder.succeed(attempt(1), reading);

        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) document.getParsedMetadata().get("fields");
        String title = (String) plain(fields.get(FieldExtractor.TITLE)).get("value");
        long letters = title.codePoints().filter(Character::isLetter).count();
        assertThat(features(fields, FieldExtractor.TITLE)).containsEntry("featuresVersion", 1)
            .containsEntry("lineConfidence", 0.7).containsEntry("rule", "ANCHORED")
            .containsEntry("length", title.length())
            .containsEntry("letterShare", Math.round(letters * 10_000.0 / title.length()) / 10_000.0)
            .containsEntry("source", "OCR").containsEntry("pages", 2)
            .containsEntry("angle", -4.0).containsEntry("grayRange", 0.4).containsEntry("meanConfidence", 0.75)
            .containsEntry("lineCount", 4).doesNotContainKeys("issuerSimilarity", "dateComplete");
        assertThat(features(fields, FieldExtractor.ISSUER)).containsEntry("rule", "ANCHORED")
            .containsEntry("issuerSimilarity", 1.0).containsEntry("lineConfidence", 0.9);
        assertThat(features(fields, FieldExtractor.DATE)).containsEntry("rule", "ANCHORED")
            .containsEntry("dateComplete", true).containsEntry("lineConfidence", 0.6);
        assertThat(features(fields, FieldExtractor.DESCRIPTION)).containsEntry("rule", "ANCHORED");
        fields.keySet().forEach(key -> assertThat(features(fields, key).values())
            .allMatch(value -> value instanceof Number || value instanceof Boolean
                || "OCR".equals(value) || "ANCHORED".equals(value)));
    }

    @Test
    void ac1_2_aTextLayerReadingHasNoAngleOrGrayRange() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        recorder.succeed(attempt(1), OcrReading.of("TEXT_LAYER", CERTIFICATE, 1, 1, 900, Map.of()));

        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) document.getParsedMetadata().get("fields");
        assertThat(features(fields, FieldExtractor.DATE)).containsEntry("source", "TEXT_LAYER")
            .doesNotContainKeys("angle", "grayRange");
    }

    @Test
    void ac1_3_theFeaturesLeaveTheValuesConfidencesAndStatusAsBefore() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        assertThat(recorder.succeed(attempt(1), reading(0.7, CERTIFICATE)))
            .contains(DocumentProcessingStatus.COMPLETED);

        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) document.getParsedMetadata().get("fields");
        assertThat(plain(fields.get(FieldExtractor.TITLE))).isEqualTo(Map.of("value", "Почесна грамота",
            "confidence", 0.7));
        assertThat(plain(fields.get(FieldExtractor.ISSUER))).isEqualTo(Map.of("value",
            "Міністерство освіти і науки України", "confidence", 0.7));
        assertThat(document.getConfidenceScore()).isEqualByComparingTo("0.7");
    }

    @Test
    void ac3_4_aReadingWithoutTheRequiredFieldsScoresZeroAndNeedsReview() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        assertThat(recorder.succeed(attempt(1), reading(0.99, "ПОЧЕСНА ГРАМОТА")))
            .contains(DocumentProcessingStatus.MANUAL_REVIEW);
        assertThat(document.getConfidenceScore()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void theTextIsCutAtTheLimitAndTheConfidenceKeptBetweenZeroAndOne() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        recorder.succeed(attempt(1), reading(1.2, CERTIFICATE + "\n" + "я".repeat(TEXT_LIMIT + 5)));

        assertThat((String) document.getParsedMetadata().get("text")).hasSize(TEXT_LIMIT);
        assertThat(document.getConfidenceScore()).isEqualByComparingTo(BigDecimal.ONE);
    }

    @Test
    void ac2_4_aFailureIsStoredWithTheErrorAndNothingIsStoredForAGoneDocument() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        assertThat(recorder.fail(attempt(3), "unavailable")).isTrue();
        assertThat(document.getProcessingStatus()).isEqualTo(DocumentProcessingStatus.FAILED);
        assertThat(document.getParsedMetadata()).containsEntry("error", "unavailable");
        assertThat(document.getConfidenceScore()).isNull();

        when(documents.findById(DOCUMENT_ID)).thenReturn(Optional.empty());
        assertThat(recorder.fail(attempt(1), "unreadable")).isFalse();
        assertThat(recorder.succeed(attempt(1), reading(0.9, "x"))).isEmpty();
        verify(check, times(1)).refresh(document.getAward());
    }

    @Test
    void ac33_aFinishedReadingChecksItsAwardAgain() {
        Document document = document(DocumentProcessingStatus.PROCESSING);

        recorder.succeed(attempt(1), reading(0.9, CERTIFICATE));

        verify(check).refresh(document.getAward());
    }

    private Document document(DocumentProcessingStatus status) {
        User owner = mock(User.class);
        when(owner.getId()).thenReturn(OWNER_ID);
        Award award = mock(Award.class);
        when(award.getOwner()).thenReturn(owner);
        Document document = Document.builder().storageKey("awards/5/key").mimeType("application/pdf")
            .processingStatus(status).award(award).build();
        ReflectionTestUtils.setField(document, "id", DOCUMENT_ID);
        when(documents.findById(DOCUMENT_ID)).thenReturn(Optional.of(document));
        return document;
    }

    private static ReadingRecorder.Attempt attempt(int number) {
        return new ReadingRecorder.Attempt(DOCUMENT_ID, "awards/5/key", "application/pdf", number);
    }

    private static Map<String, Object> plain(Object field) {
        @SuppressWarnings("unchecked")
        Map<String, Object> stored = new HashMap<>((Map<String, Object>) field);
        stored.remove("features");
        return stored;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> features(Map<String, Object> fields, String key) {
        return (Map<String, Object>) ((Map<String, Object>) fields.get(key)).get("features");
    }

    private static OcrReading reading(double confidence, String text) {
        return OcrReading.of("OCR", text, confidence, 1, 900, Map.of("name", "tesseract"));
    }
}

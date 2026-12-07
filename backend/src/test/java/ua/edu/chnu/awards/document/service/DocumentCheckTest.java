package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardStatus;
import ua.edu.chnu.awards.award.entity.DocumentCheckStatus;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.document.repository.DocumentRepository;
import ua.edu.chnu.awards.document.service.DocumentCheck.FieldResult;
import ua.edu.chnu.awards.organization.service.OrganizationLookup;
import ua.edu.chnu.awards.user.entity.User;

class DocumentCheckTest {

    private static final long AWARD_ID = 5L;
    private static final long OWNER_ID = 3L;
    private static final String TITLE = "Почесна грамота Міністерства освіти і науки України";
    private static final String ISSUER = "Міністерство освіти і науки України";
    private static final String DATE = "2024-03-15";
    private static final double HIGH = 0.92;
    private static final double LOW = 0.55;

    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final IssuerAliases aliases = mock(IssuerAliases.class);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final DocumentCheck check = new DocumentCheck(documents, aliases,
        new IssuerMatcher(mock(OrganizationLookup.class)),
        OcrPropertiesHelper.thresholds(FieldModel.disabled(), "0.99"), jdbc, FieldModel.disabled());
    private final FieldModel shipped = FieldModelFixture.shipped();
    private final DocumentCheck modelled = new DocumentCheck(documents, aliases,
        new IssuerMatcher(mock(OrganizationLookup.class)), OcrPropertiesHelper.thresholds(shipped, "0.70"), jdbc,
        shipped);
    private Award award;

    @BeforeEach
    void setUp() {
        User owner = mock(User.class);
        when(owner.getId()).thenReturn(OWNER_ID);
        award = Award.builder().owner(owner).titleUk(TITLE).awardingOrganization(ISSUER)
            .awardDate(LocalDate.parse(DATE)).status(AwardStatus.PENDING).build();
        ReflectionTestUtils.setField(award, "id", AWARD_ID);
        when(aliases.lookup(anyLong(), anyString())).thenReturn(Optional.empty());
    }

    @Test
    void ac31_matches_when_the_fields_equal_after_nfc_case_spaces_and_quotes() {
        String title = Normalizer.normalize("ПОЧЕСНА  грамота «Міністерства освіти і науки України» ",
            Normalizer.Form.NFD);
        attach(certificate(field(FieldExtractor.TITLE, title, 0.81), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, 0.77)));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.status()).isEqualTo(DocumentCheckStatus.MATCHES);
        assertThat(result.confidence()).isEqualByComparingTo("0.77");
        assertThat(result.fields()).containsOnlyKeys(DocumentCheck.FIELDS)
            .allSatisfy((key, field) -> assertThat(field.result()).isEqualTo(FieldResult.MATCH));
    }

    @Test
    void ac31_an_equal_field_read_below_the_threshold_is_low() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, LOW), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, HIGH)));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.fields().get(FieldExtractor.TITLE).result()).isEqualTo(FieldResult.LOW);
        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
        assertThat(result.confidence()).isEqualByComparingTo("0.55");
    }

    @Test
    void ac31_a_field_read_at_exactly_the_threshold_matches() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, 0.7), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, HIGH)));

        assertThat(check.evaluate(award).status()).isEqualTo(DocumentCheckStatus.MATCHES);
    }

    @Test
    void edge_an_award_without_a_ukrainian_title_differs_from_a_read_ukrainian_title() {
        award.setTitleUk(null);
        award.setTitle("Certificate of Honour of the Ministry of Education and Science of Ukraine");
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, HIGH)));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.fields().get(FieldExtractor.TITLE).result()).isEqualTo(FieldResult.DIFFERS);
        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
    }

    @Test
    void ac31_another_value_differs_and_a_field_no_document_read_is_not_found() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), field(FieldExtractor.DATE, "2024-03-14", 0.88)));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.fields().get(FieldExtractor.DATE))
            .extracting(DocumentCheck.FieldCheck::result, DocumentCheck.FieldCheck::confidence,
                DocumentCheck.FieldCheck::readValue)
            .containsExactly(FieldResult.DIFFERS, new BigDecimal("0.8800"), "2024-03-14");
        assertThat(result.fields().get(FieldExtractor.ISSUER)).isEqualTo(
            new DocumentCheck.FieldCheck(FieldResult.NOT_FOUND, null, null, null, null));
        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
        assertThat(result.confidence()).isEqualByComparingTo("0.88");
    }

    @Test
    void ac31_with_several_documents_the_best_matching_reading_counts() {
        attach(certificate(field(FieldExtractor.TITLE, "Подяка ректора", HIGH), field(FieldExtractor.ISSUER, ISSUER,
                LOW), field(FieldExtractor.DATE, DATE, HIGH)),
            certificate(field(FieldExtractor.TITLE, TITLE, 0.8), field(FieldExtractor.ISSUER, ISSUER, 0.9)),
            document(DocumentType.SUPPORTING_DOCUMENT, DocumentProcessingStatus.PENDING, Map.of()));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.status()).isEqualTo(DocumentCheckStatus.MATCHES);
        assertThat(result.fields().get(FieldExtractor.TITLE).confidence()).isEqualByComparingTo("0.8");
        assertThat(result.fields().get(FieldExtractor.ISSUER).confidence()).isEqualByComparingTo("0.9");
        assertThat(result.confidence()).isEqualByComparingTo("0.8");
    }

    @Test
    void ac31_an_issuer_alias_counts_as_equal() {
        Map<String, Object> learned = Map.of(FieldExtractor.ISSUER, Map.of("value", "МОН України", "confidence", HIGH,
            CorrectionRecorder.RECOGNISED, ISSUER));
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), learned, field(FieldExtractor.DATE, DATE,
            HIGH)));

        assertThat(check.evaluate(award).status()).isEqualTo(DocumentCheckStatus.MATCHES);
    }

    @Test
    void ac31_an_alias_learned_after_the_reading_counts_as_equal() {
        String misread = "Мiнiстерство освiти i науки Украiни";
        when(aliases.lookup(OWNER_ID, SimilarityUtils.normalise(misread)))
            .thenReturn(Optional.of(new IssuerAliases.Alias(ISSUER, true)));
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), field(FieldExtractor.ISSUER, misread, HIGH),
            field(FieldExtractor.DATE, DATE, HIGH)));

        assertThat(check.evaluate(award).fields().get(FieldExtractor.ISSUER).result()).isEqualTo(FieldResult.MATCH);
    }

    @Test
    void ac31_an_own_alias_naming_another_issuer_does_not_hide_the_difference() {
        award.setAwardingOrganization("Гарвардський університет");
        when(aliases.lookup(OWNER_ID, SimilarityUtils.normalise(ISSUER)))
            .thenReturn(Optional.of(new IssuerAliases.Alias("Гарвардський університет", true)));
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, HIGH)));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
        assertThat(result.fields().get(FieldExtractor.ISSUER).result()).isEqualTo(FieldResult.DIFFERS);
    }

    @Test
    void ac31_a_shared_alias_counts_only_when_it_names_a_known_issuer() {
        award.setAwardingOrganization("Невідома установа");
        when(aliases.lookup(OWNER_ID, SimilarityUtils.normalise(ISSUER)))
            .thenReturn(Optional.of(new IssuerAliases.Alias("Невідома установа", false)));
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, HIGH)));

        assertThat(check.evaluate(award).fields().get(FieldExtractor.ISSUER).result())
            .isEqualTo(FieldResult.DIFFERS);
    }

    @Test
    void ac32_pending_while_a_certificate_or_diploma_is_being_read() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH)),
            document(DocumentType.DIPLOMA, DocumentProcessingStatus.PROCESSING, Map.of()));

        assertThat(check.evaluate(award)).isEqualTo(new DocumentCheck.Result(DocumentCheckStatus.PENDING, null,
            Map.of()));
    }

    @Test
    void ac32_check_without_confidence_when_every_certificate_failed() {
        attach(document(DocumentType.CERTIFICATE, DocumentProcessingStatus.FAILED, Map.of("error", "unavailable")),
            document(DocumentType.DIPLOMA, DocumentProcessingStatus.FAILED, Map.of("error", "unreadable")));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
        assertThat(result.confidence()).isNull();
        assertThat(result.fields().values()).extracting(DocumentCheck.FieldCheck::result)
            .containsOnly(FieldResult.NOT_FOUND);
    }

    @Test
    void ac32_no_check_without_a_certificate_or_diploma() {
        attach(document(DocumentType.SUPPORTING_DOCUMENT, DocumentProcessingStatus.COMPLETED, Map.of()),
            document(DocumentType.PHOTO, DocumentProcessingStatus.SKIPPED, Map.of()));

        assertThat(check.evaluate(award)).isEqualTo(new DocumentCheck.Result(null, null, Map.of()));
    }

    @Test
    void ac33_refresh_stores_the_check_of_a_pending_award() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH), field(FieldExtractor.ISSUER, ISSUER, HIGH),
            field(FieldExtractor.DATE, DATE, 0.75)));
        ArgumentCaptor<MapSqlParameterSource> params = ArgumentCaptor.forClass(MapSqlParameterSource.class);

        check.refresh(award);

        verify(jdbc).update(anyString(), params.capture());
        assertThat(params.getValue().getValue("awardId")).isEqualTo(AWARD_ID);
        assertThat(params.getValue().getValue("check")).isEqualTo("MATCHES");
        assertThat((BigDecimal) params.getValue().getValue("confidence")).isEqualByComparingTo("0.75");
    }

    @Test
    void ac4_2_the_check_compares_the_calibrated_probability_with_the_threshold() {
        Map<String, Object> title = Map.of(FieldExtractor.TITLE, Map.of("value", TITLE, "confidence", 0.91,
            ReadingFeaturesUtils.FEATURES, FieldModelFixture.anchoredTitle()));
        attach(certificate(title, field(FieldExtractor.ISSUER, ISSUER, 0.4), field(FieldExtractor.DATE, DATE, HIGH)));

        DocumentCheck.Result result = modelled.evaluate(award);

        assertThat(result.fields().get(FieldExtractor.TITLE))
            .extracting(DocumentCheck.FieldCheck::result, DocumentCheck.FieldCheck::shown)
            .containsExactly(FieldResult.MATCH, FieldModelFixture.ANCHORED_TITLE);
        assertThat(result.fields().get(FieldExtractor.ISSUER))
            .extracting(DocumentCheck.FieldCheck::result, DocumentCheck.FieldCheck::confidence,
                DocumentCheck.FieldCheck::probability)
            .containsExactly(FieldResult.LOW, new BigDecimal("0.4000"), FieldModelFixture.FALLBACK_0_40);
        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
        assertThat(result.confidence()).isEqualByComparingTo(FieldModelFixture.FALLBACK_0_40);
    }

    @Test
    void ac5_1_with_the_model_on_a_field_needs_the_chosen_threshold_and_the_stored_one_is_ignored_when_off() {
        Map<String, Object> title = Map.of(FieldExtractor.TITLE, Map.of("value", TITLE, "confidence", 0.91,
            ReadingFeaturesUtils.FEATURES, FieldModelFixture.anchoredTitle()));
        attach(certificate(title, field(FieldExtractor.ISSUER, ISSUER, 1.0), field(FieldExtractor.DATE, DATE, 1.0)));
        DocumentCheck strict = new DocumentCheck(documents, aliases, new IssuerMatcher(mock(OrganizationLookup.class)),
            OcrPropertiesHelper.thresholds(shipped, "0.99"), jdbc, shipped);

        assertThat(strict.evaluate(award).fields().get(FieldExtractor.TITLE).result()).isEqualTo(FieldResult.LOW);
        assertThat(strict.evaluate(award).status()).isEqualTo(DocumentCheckStatus.CHECK);
        assertThat(check.evaluate(award).status()).isEqualTo(DocumentCheckStatus.MATCHES);
    }

    @Test
    void ac2_without_a_threshold_not_even_probability_one_matches() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, 1.0), field(FieldExtractor.ISSUER, ISSUER, 1.0),
            field(FieldExtractor.DATE, DATE, 1.0)));
        DocumentCheck none = new DocumentCheck(documents, aliases, new IssuerMatcher(mock(OrganizationLookup.class)),
            OcrPropertiesHelper.thresholds(shipped, "1.00"), jdbc, shipped);

        DocumentCheck.Result result = none.evaluate(award);

        assertThat(result.fields().values()).extracting(DocumentCheck.FieldCheck::probability)
            .containsOnly(new BigDecimal("1.0000"));
        assertThat(result.fields().values()).extracting(DocumentCheck.FieldCheck::result)
            .containsOnly(FieldResult.LOW);
        assertThat(result.status()).isEqualTo(DocumentCheckStatus.CHECK);
    }

    @Test
    void ac4_1_a_reading_stored_without_features_gets_the_fallback_calibration() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, 1.0), field(FieldExtractor.ISSUER, ISSUER, 1.0),
            field(FieldExtractor.DATE, DATE, 0.4)));

        DocumentCheck.Result result = modelled.evaluate(award);

        assertThat(result.fields().values()).extracting(DocumentCheck.FieldCheck::probability)
            .containsExactlyInAnyOrder(new BigDecimal("1.0000"), new BigDecimal("1.0000"),
                FieldModelFixture.FALLBACK_0_40);
        assertThat(result.fields().values()).extracting(DocumentCheck.FieldCheck::result)
            .containsExactlyInAnyOrder(FieldResult.MATCH, FieldResult.MATCH, FieldResult.LOW);
        assertThat(result.confidence()).isEqualByComparingTo(FieldModelFixture.FALLBACK_0_40);
    }

    @Test
    void ac4_5_switched_off_the_check_keeps_the_confidence_and_no_probability() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, 1.0), field(FieldExtractor.ISSUER, ISSUER, 1.0),
            field(FieldExtractor.DATE, DATE, HIGH)));

        DocumentCheck.Result result = check.evaluate(award);

        assertThat(result.status()).isEqualTo(DocumentCheckStatus.MATCHES);
        assertThat(result.fields().values()).extracting(DocumentCheck.FieldCheck::probability).containsOnlyNulls();
        assertThat(result.confidence()).isEqualByComparingTo("0.92");
    }

    @Test
    void ac4_3_refresh_stores_the_model_version_it_used() {
        attach(certificate(field(FieldExtractor.TITLE, TITLE, HIGH)));
        ArgumentCaptor<MapSqlParameterSource> params = ArgumentCaptor.forClass(MapSqlParameterSource.class);

        modelled.refresh(award);
        check.refresh(award);

        verify(jdbc, times(2)).update(eq(storeSql()), params.capture());
        assertThat(params.getAllValues()).extracting(param -> param.getValue("model"))
            .containsExactly(shipped.version(), FieldModel.OFF);
    }

    @Test
    void ac33_refresh_leaves_a_draft_alone() {
        award.setStatus(AwardStatus.DRAFT);

        check.refresh(award);

        verifyNoInteractions(jdbc, documents);
    }

    @Test
    void ac33_refresh_stores_null_for_an_award_without_certificates() {
        attach();
        ArgumentCaptor<MapSqlParameterSource> params = ArgumentCaptor.forClass(MapSqlParameterSource.class);

        check.refresh(award);

        verify(jdbc).update(eq(storeSql()), params.capture());
        assertThat(params.getValue().getValue("check")).isNull();
        assertThat(params.getValue().getValue("confidence")).isNull();
    }

    private static String storeSql() {
        return (String) ReflectionTestUtils.getField(DocumentCheck.class, "STORE");
    }

    private void attach(Document... attached) {
        when(documents.findByAwardIdOrderByUploadedAtAscIdAsc(AWARD_ID)).thenReturn(Arrays.asList(attached));
    }

    @SafeVarargs
    private static Document certificate(Map<String, Object>... fields) {
        Map<String, Object> all = new LinkedHashMap<>();
        List.of(fields).forEach(all::putAll);
        return document(DocumentType.CERTIFICATE, DocumentProcessingStatus.COMPLETED, Map.of("fields", all));
    }

    private static Map<String, Object> field(String key, String value, double confidence) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("value", value);
        field.put("confidence", confidence);
        return Map.of(key, field);
    }

    private static Document document(DocumentType type, DocumentProcessingStatus status, Map<String, Object> read) {
        Document document = Document.builder().type(type).processingStatus(DocumentProcessingStatus.PENDING).build();
        if (status == DocumentProcessingStatus.PROCESSING) {
            document.startReading(read);
        } else if (status != DocumentProcessingStatus.PENDING) {
            document.finishReading(status, null, read, null);
        }
        return document;
    }
}

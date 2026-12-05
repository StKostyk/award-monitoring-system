package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.test.util.ReflectionTestUtils;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.repository.DocumentRepository;
import ua.edu.chnu.awards.user.entity.User;

class CorrectionRecorderTest {

    private static final long AWARD_ID = 5L;
    private static final long OWNER_ID = 3L;
    private static final String TITLE = "Почесна грамота Міністерства освіти і науки України";
    private static final String ISSUER = "Спілка любителів шахів";
    private static final String CORRECTED_ISSUER = "Чернівецька обласна державна адміністрація";

    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final IssuerAliases aliases = mock(IssuerAliases.class);
    private final CorrectionRecorder recorder = new CorrectionRecorder(documents, aliases);
    private Award award;

    @BeforeEach
    void setUp() {
        User owner = mock(User.class);
        when(owner.getId()).thenReturn(OWNER_ID);
        award = Award.builder().owner(owner).titleUk(TITLE).awardingOrganization(ISSUER)
            .awardDate(LocalDate.of(2024, 3, 15)).build();
        ReflectionTestUtils.setField(award, "id", AWARD_ID);
    }

    @Test
    void ac51_records_accepted_after_nfc_and_whitespace_normalisation_corrected_and_cleared() {
        String decomposedTitle = Normalizer.normalize("Почесна  грамота Міністерства освіти і науки України ",
            Normalizer.Form.NFD);
        Document read = read(Map.of(
            FieldExtractor.TITLE, decomposedTitle,
            FieldExtractor.DESCRIPTION, "за працю",
            FieldExtractor.ISSUER, ISSUER,
            FieldExtractor.DATE, "2024-03-14"));

        recorder.record(award);

        assertThat(read.getParsedMetadata().get(CorrectionRecorder.OUTCOME)).isEqualTo(Map.of(
            FieldExtractor.TITLE, "ACCEPTED",
            FieldExtractor.DESCRIPTION, "CLEARED",
            FieldExtractor.ISSUER, "ACCEPTED",
            FieldExtractor.DATE, "CORRECTED"));
        assertThat(read.getParsedMetadata()).containsKey("fields");
        verifyNoInteractions(aliases);
    }

    @Test
    void ac52_votes_for_a_corrected_issuer_under_its_normalised_suggestion() {
        award.setAwardingOrganization(CORRECTED_ISSUER);
        Document read = read(Map.of(FieldExtractor.ISSUER, "Спілка  «Любителів» шахів"));

        recorder.record(award);

        assertThat(read.getParsedMetadata().get(CorrectionRecorder.OUTCOME))
            .isEqualTo(Map.of(FieldExtractor.ISSUER, "CORRECTED"));
        verify(aliases).vote(OWNER_ID, "спілка любителів шахів", CORRECTED_ISSUER);
    }

    @Test
    void ac51_records_the_outcome_once_per_document_and_skips_documents_without_a_reading() {
        Document recorded = read(Map.of(FieldExtractor.ISSUER, ISSUER));
        Map<String, Object> earlier = new LinkedHashMap<>(recorded.getParsedMetadata());
        earlier.put(CorrectionRecorder.OUTCOME, Map.of(FieldExtractor.ISSUER, "CORRECTED"));
        recorded.finishReading(DocumentProcessingStatus.COMPLETED, null, earlier, null);
        Document unread = Document.builder().processingStatus(DocumentProcessingStatus.SKIPPED).build();
        when(documents.findByAwardIdOrderByUploadedAtAscIdAsc(AWARD_ID)).thenReturn(List.of(recorded, unread));
        award.setAwardingOrganization(CORRECTED_ISSUER);

        recorder.record(award);

        assertThat(recorded.getParsedMetadata().get(CorrectionRecorder.OUTCOME))
            .isEqualTo(Map.of(FieldExtractor.ISSUER, "CORRECTED"));
        assertThat(unread.getParsedMetadata()).isEmpty();
        verify(aliases, never()).vote(ArgumentMatchers.anyLong(), ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    @Test
    void ac71_a_corrected_alias_votes_under_the_recognised_suggestion() {
        award.setAwardingOrganization(CORRECTED_ISSUER);
        Document read = withFields(Map.of(FieldExtractor.ISSUER, Map.of("value", "Шаховий клуб", "confidence", 0.9,
            CorrectionRecorder.RECOGNISED, "Спілка  «Любителів» шахів")));
        when(documents.findByAwardIdOrderByUploadedAtAscIdAsc(AWARD_ID)).thenReturn(List.of(read));

        recorder.record(award);

        verify(aliases).vote(OWNER_ID, "спілка любителів шахів", CORRECTED_ISSUER);
    }

    @Test
    void ac72_only_the_first_certificate_with_an_issuer_votes() {
        award.setAwardingOrganization(CORRECTED_ISSUER);
        Document titleOnly = withFields(Map.of(FieldExtractor.TITLE, Map.of("value", TITLE, "confidence", 0.9)));
        Document first = withFields(Map.of(FieldExtractor.ISSUER, Map.of("value", ISSUER, "confidence", 0.9)));
        Document second = withFields(Map.of(FieldExtractor.ISSUER, Map.of("value", "Інший орган", "confidence", 0.9)));
        when(documents.findByAwardIdOrderByUploadedAtAscIdAsc(AWARD_ID)).thenReturn(List.of(titleOnly, first, second));

        recorder.record(award);

        assertThat(second.getParsedMetadata().get(CorrectionRecorder.OUTCOME))
            .isEqualTo(Map.of(FieldExtractor.ISSUER, "CORRECTED"));
        verify(aliases).vote(OWNER_ID, "спілка любителів шахів", CORRECTED_ISSUER);
        verify(aliases, never()).vote(ArgumentMatchers.anyLong(), ArgumentMatchers.eq("інший орган"),
            ArgumentMatchers.any());
    }

    @Test
    void ac73_the_vote_value_is_nfc_with_single_spaces() {
        String decomposed = Normalizer.normalize("Київський  університет ", Normalizer.Form.NFD);
        award.setAwardingOrganization(decomposed);
        read(Map.of(FieldExtractor.ISSUER, ISSUER));

        recorder.record(award);

        verify(aliases).vote(OWNER_ID, "спілка любителів шахів", "Київський університет");
    }

    private Document read(Map<String, String> suggestions) {
        Map<String, Object> fields = new LinkedHashMap<>();
        suggestions.forEach((key, value) -> fields.put(key, Map.of("value", value, "confidence", 0.9)));
        Document document = withFields(fields);
        when(documents.findByAwardIdOrderByUploadedAtAscIdAsc(AWARD_ID)).thenReturn(List.of(document));
        return document;
    }

    private static Document withFields(Map<String, Object> fields) {
        Document document = Document.builder().processingStatus(DocumentProcessingStatus.PENDING).build();
        document.finishReading(DocumentProcessingStatus.COMPLETED, null, Map.of("engine", "tesseract",
            "fields", fields), null);
        return document;
    }
}

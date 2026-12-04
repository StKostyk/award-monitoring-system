package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static ua.edu.chnu.awards.support.DocumentTestConstants.PDF;
import static ua.edu.chnu.awards.support.DocumentTestConstants.file;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import ua.edu.chnu.awards.award.dto.AwardForm;
import ua.edu.chnu.awards.award.dto.SubmitRequest;
import ua.edu.chnu.awards.award.service.AwardService;
import ua.edu.chnu.awards.award.service.AwardSubmission;
import ua.edu.chnu.awards.common.event.PublicationRetry;
import ua.edu.chnu.awards.document.dto.DocumentResponse;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.gdpr.dto.PersonalDataFile;
import ua.edu.chnu.awards.gdpr.repository.PersonalDataQueries;
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractIntegrationTest;
import ua.edu.chnu.awards.support.Eventually;
import ua.edu.chnu.awards.support.FakeOcrEngineFixture;
import ua.edu.chnu.awards.support.TestUsers;
import ua.edu.chnu.awards.user.entity.User;
import ua.edu.chnu.awards.user.repository.UserRepository;

class DocumentProcessingIT extends AbstractIntegrationTest {

    private static final String OWNER = "it.ocr.owner@chnu.edu.ua";
    private static final String COLLEAGUE = "it.ocr.colleague@chnu.edu.ua";
    private static final FakeOcrEngineFixture ENGINE = new FakeOcrEngineFixture();
    private static final String STATUS = "select processing_status from documents where document_id = ?";
    private static final String RECOGNISED = "міністерство освіти і науки україни";
    private static final String CORRECTED = "МОН України";
    private static final long MINISTRY_CATEGORY = 13L;

    @Autowired
    private DocumentUpload upload;

    @Autowired
    private DocumentService documentService;

    @Autowired
    private AwardService awardService;

    @Autowired
    private PublicationRetry retry;

    @Autowired
    private HealthEndpoint health;

    @Autowired
    private PersonalDataQueries personalData;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AwardSubmission submission;

    private User owner;
    private long awardId;

    @DynamicPropertySource
    static void engine(DynamicPropertyRegistry registry) {
        registry.add("app.ocr.enabled", () -> "true");
        registry.add("app.ocr.url", () -> ENGINE.url().toString());
    }

    @AfterAll
    static void stopEngine() {
        ENGINE.close();
    }

    @BeforeEach
    void setUp() {
        ENGINE.answer(HttpStatus.OK.value(), FakeOcrEngineFixture.READING);
        ENGINE.healthy(true);
        Organization department = organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow();
        owner = userRepository.save(TestUsers.user(OWNER, department));
        TestUsers.signInAs(owner);
        awardId = awardService.create(new AwardForm("Прочитана грамота", null, null, null, null, null, null, null,
            null, null, null)).id();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        jdbc.update("delete from event_publication where event_type like '%DocumentQueued'");
        jdbc.update("delete from awards where user_id = ?", owner.getId());
        userRepository.findByEmailAddressIgnoreCase(COLLEAGUE).ifPresent(userRepository::delete);
        userRepository.findByEmailAddressIgnoreCase(OWNER).ifPresent(userRepository::delete);
    }

    @Test
    void ac51_ac52_ac53_aCorrectedIssuerIsRecordedAtSubmissionAndSuggestedForTheNextCertificate() {
        DocumentResponse first = upload.upload(awardId, file("g.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> status(first.id()), "COMPLETED");
        long version = Objects.requireNonNull(jdbc.queryForObject("select version from awards where award_id = ?",
            Long.class, awardId));
        var draft = awardService.update(awardId, new AwardForm(null,
            "Почесна грамота Міністерства освіти і науки України", null, null, MINISTRY_CATEGORY,
            " " + CORRECTED, LocalDate.of(2024, 3, 15), null, null, null, version));

        submission.submit(awardId, new SubmitRequest(draft.version(), true));

        assertThat(jdbc.queryForObject("select parsed_metadata -> 'outcome' from documents where document_id = ?",
            String.class, first.id())).isEqualTo("{\"titleUk\": \"ACCEPTED\", \"awardDate\": \"ACCEPTED\", "
            + "\"descriptionUk\": \"CLEARED\", \"awardingOrganization\": \"CORRECTED\"}");
        assertThat(jdbc.queryForList("select value from ocr_alias_votes where user_id = ? and recognised = ?",
            String.class, owner.getId(), RECOGNISED)).containsExactly(CORRECTED);
        User colleague = userRepository.save(TestUsers.user(COLLEAGUE,
            organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow()));
        jdbc.update("insert into ocr_alias_votes (field, recognised, value, user_id)"
            + " values ('AWARDING_ORGANIZATION', ?, ?, ?)", RECOGNISED, CORRECTED, colleague.getId());

        long next = awardService.create(new AwardForm("Друга грамота", null, null, null, null, null, null, null,
            null, null, null)).id();
        DocumentResponse second = upload.upload(next, file("h.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> status(second.id()), "COMPLETED");
        var issuer = documentService.extraction(second.id()).fields().awardingOrganization();
        assertThat(issuer.value()).isEqualTo(CORRECTED);
        assertThat(issuer.confidence().doubleValue()).isEqualTo(0.8612);
        assertThat(personalData.ocrAliasVotes(owner.getId()))
            .extracting("recognised", "value")
            .containsExactly(tuple(RECOGNISED, CORRECTED));
    }

    @Test
    void ac2_1_ac2_2_aCertificateIsReadAfterTheCommitAndItsReadingStored() {
        DocumentResponse stored = upload.upload(awardId, file("грамота.pdf", PDF), DocumentType.CERTIFICATE, null);

        assertThat(stored.processing().status().name()).isIn("PENDING", "PROCESSING", "COMPLETED");
        assertThat(Eventually.equalTo(() -> status(stored.id()), "COMPLETED")).isEqualTo("COMPLETED");
        Map<String, Object> row = jdbc.queryForMap("select confidence_score, processed_at, "
            + "parsed_metadata ->> 'source' as source, parsed_metadata ->> 'text' as text, "
            + "parsed_metadata ->> 'attempts' as attempts from documents where document_id = ?", stored.id());
        assertThat(row.get("confidence_score").toString()).isEqualTo("0.8612");
        assertThat(row.get("processed_at")).isNotNull();
        assertThat(row).containsEntry("source", "OCR").containsEntry("attempts", "1");
        assertThat((String) row.get("text")).startsWith("Міністерство освіти і науки України");
        assertThat(ENGINE.reads()).contains("application/pdf");
        assertThat(Eventually.equalTo(this::incomplete, 0L)).isZero();
        assertThat(documentService.extraction(stored.id()).source()).isEqualTo("OCR");
        var fields = documentService.extraction(stored.id()).fields();
        assertThat(fields.titleUk().value()).isEqualTo("Почесна грамота Міністерства освіти і науки України");
        assertThat(fields.awardingOrganization().value()).isEqualTo("Міністерство освіти і науки України");
        assertThat(fields.awardDate().value()).isEqualTo("2024-03-15");
        assertThat(fields.descriptionUk().value()).isEqualTo("за сумлінну працю");
    }

    @Test
    void ac2_8_theRecognisedTextNeverReachesTheAuditTrail() {
        DocumentResponse stored = upload.upload(awardId, file("a.pdf", PDF), DocumentType.DIPLOMA, null);
        Eventually.equalTo(() -> status(stored.id()), "COMPLETED");

        assertThat(jdbc.queryForObject("select count(*) from audit_logs where entity_type = 'documents' "
                + "and entity_id = ? and (jsonb_exists(new_values, 'parsed_metadata') "
                + "or jsonb_exists(old_values, 'parsed_metadata'))",
            Long.class, stored.id())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where entity_type = 'documents' "
            + "and entity_id = ? and new_values ->> 'processing_status' = 'COMPLETED'", Long.class, stored.id()))
            .isEqualTo(1);
    }

    @Test
    void ac2_8_theExportCarriesTheStatusAndTheReadingOfEachDocument() {
        DocumentResponse stored = upload.upload(awardId, file("f.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> status(stored.id()), "COMPLETED");

        PersonalDataFile.DocumentEntry entry = personalData.documents(owner.getId()).getFirst();

        assertThat(entry.processingStatus()).isEqualTo("COMPLETED");
        assertThat(entry.processedAt()).isNotNull();
        assertThat(entry.parsedMetadata()).contains("ПОЧЕСНА ГРАМОТА").contains("\"fields\"");
    }

    @Test
    void ac2_3_otherDocumentsAreSkippedWithoutAnEvent() {
        DocumentResponse photo = upload.upload(awardId, file("b.pdf", PDF), DocumentType.SUPPORTING_DOCUMENT, null);

        assertThat(status(photo.id())).isEqualTo("SKIPPED");
        assertThat(incomplete()).isZero();
    }

    @Test
    void ac2_4_anUnavailableEngineIsRetriedAndTheLastAttemptFailsTheDocument() {
        ENGINE.answer(HttpStatus.SERVICE_UNAVAILABLE.value(), "{\"code\":\"busy\"}");
        DocumentResponse stored = upload.upload(awardId, file("c.pdf", PDF), DocumentType.CERTIFICATE, null);
        assertThat(Eventually.equalTo(() -> attempts(stored.id()), "1")).isEqualTo("1");
        assertThat(Eventually.equalTo(this::incomplete, 1L)).isEqualTo(1);
        assertThat(status(stored.id())).isEqualTo("PROCESSING");

        age();
        retry.run();
        assertThat(Eventually.equalTo(() -> attempts(stored.id()), "2")).isEqualTo("2");
        age();
        retry.run();

        assertThat(Eventually.equalTo(() -> status(stored.id()), "FAILED")).isEqualTo("FAILED");
        assertThat(attempts(stored.id())).isEqualTo("3");
        assertThat(Eventually.equalTo(this::incomplete, 0L)).isZero();
    }

    @Test
    void ac2_4_aRefusedFileFailsAtOnce() {
        ENGINE.answer(HttpStatus.UNPROCESSABLE_ENTITY.value(), "{\"code\":\"unreadable\"}");

        DocumentResponse stored = upload.upload(awardId, file("d.pdf", PDF), DocumentType.CERTIFICATE, null);

        assertThat(Eventually.equalTo(() -> status(stored.id()), "FAILED")).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select parsed_metadata ->> 'error' from documents where document_id = ?",
            String.class, stored.id())).isEqualTo("unreadable");
        assertThat(Eventually.equalTo(this::incomplete, 0L)).isZero();
    }

    @Test
    void ac2_6_aDocumentDeletedBeforeTheRetryCompletesItsEventWithoutAnEngineCall() {
        ENGINE.answer(HttpStatus.GATEWAY_TIMEOUT.value(), "{\"code\":\"timeout\"}");
        DocumentResponse stored = upload.upload(awardId, file("e.pdf", PDF), DocumentType.CERTIFICATE, null);
        assertThat(Eventually.equalTo(this::incomplete, 1L)).isEqualTo(1);

        documentService.delete(stored.id());
        age();
        int reads = ENGINE.reads().size();
        retry.run();

        assertThat(Eventually.equalTo(this::incomplete, 0L)).isZero();
        assertThat(ENGINE.reads()).hasSize(reads);
    }

    @Test
    void ac2_9_anUnreachableEngineDegradesItsComponentAndTheApplicationStaysUp() {
        assertThat(health.healthForPath("ocr").getStatus()).isEqualTo(Status.UP);

        ENGINE.healthy(false);

        assertThat(health.healthForPath("ocr").getStatus()).isEqualTo(OcrHealthIndicator.DEGRADED);
        assertThat(health.health().getStatus()).isEqualTo(Status.UP);
    }

    private String status(long documentId) {
        return jdbc.queryForObject(STATUS, String.class, documentId);
    }

    private String attempts(long documentId) {
        return jdbc.queryForObject("select parsed_metadata ->> 'attempts' from documents where document_id = ?",
            String.class, documentId);
    }

    private long incomplete() {
        return Objects.requireNonNull(jdbc.queryForObject("select count(*) from event_publication "
            + "where completion_date is null and event_type like '%DocumentQueued'", Long.class));
    }

    private void age() {
        jdbc.update("update event_publication set publication_date = ? where completion_date is null",
            Timestamp.from(Instant.now().minus(Duration.ofMinutes(15))));
    }
}

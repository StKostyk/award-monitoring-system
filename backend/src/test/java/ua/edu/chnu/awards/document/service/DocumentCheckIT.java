package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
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
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractIntegrationTest;
import ua.edu.chnu.awards.support.Eventually;
import ua.edu.chnu.awards.support.FakeOcrEngineFixture;
import ua.edu.chnu.awards.support.TestUsers;
import ua.edu.chnu.awards.user.entity.User;
import ua.edu.chnu.awards.user.repository.UserRepository;

class DocumentCheckIT extends AbstractIntegrationTest {

    private static final String OWNER = "it.check.owner@chnu.edu.ua";
    private static final FakeOcrEngineFixture ENGINE = new FakeOcrEngineFixture();
    private static final String TITLE = "Почесна грамота";
    private static final String ISSUER = "Міністерство освіти і науки України";
    private static final LocalDate DATE = LocalDate.of(2024, 3, 15);
    private static final long MINISTRY_CATEGORY = 13L;
    private static final String CHECK = "select document_check from awards where award_id = ?";

    @Autowired
    private DocumentUpload upload;

    @Autowired
    private AwardService awardService;

    @Autowired
    private AwardSubmission submission;

    @Autowired
    private PublicationRetry retry;

    @Autowired
    private DocumentCheckBackfill backfill;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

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
        Organization department = organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow();
        owner = userRepository.save(TestUsers.user(OWNER, department));
        TestUsers.signInAs(owner);
        awardId = awardService.create(new AwardForm("Checked certificate", null, null, null, null, null, null, null,
            null, null, null)).id();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        Eventually.equalTo(() -> jdbc.queryForObject("select count(*) from event_publication"
            + " where completion_date is null and event_type like '%DocumentQueued'", Long.class), 0L);
        jdbc.update("delete from event_publication where event_type like '%DocumentQueued'");
        jdbc.update("delete from awards where user_id = ?", owner.getId());
        userRepository.findByEmailAddressIgnoreCase(OWNER).ifPresent(userRepository::delete);
    }

    @Test
    void ac33_a_reading_of_a_draft_stores_no_check_and_the_submission_stores_it() {
        DocumentResponse certificate = upload.upload(awardId, file("a.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> status(certificate.id()), "COMPLETED");
        assertThat(check()).isEqualTo(Map.of());

        submit(TITLE);

        assertThat(check()).isEqualTo(Map.of("document_check", "MATCHES", "document_confidence", "0.8612"));
    }

    @Test
    void ac31_ac33_a_title_other_than_the_certificate_needs_a_check() {
        DocumentResponse certificate = upload.upload(awardId, file("b.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> status(certificate.id()), "COMPLETED");

        submit("Подяка ректора університету");

        assertThat(jdbc.queryForObject(CHECK, String.class, awardId)).isEqualTo("CHECK");
    }

    @Test
    void ac33_a_reading_that_finishes_after_the_submission_moves_the_award_from_pending_to_its_result() {
        ENGINE.answer(HttpStatus.SERVICE_UNAVAILABLE.value(), "{\"code\":\"busy\"}");
        DocumentResponse certificate = upload.upload(awardId, file("c.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> attempts(certificate.id()), "1");

        submit(TITLE);
        assertThat(jdbc.queryForObject(CHECK, String.class, awardId)).isEqualTo("PENDING");

        ENGINE.answer(HttpStatus.OK.value(), FakeOcrEngineFixture.READING);
        age();
        retry.run();

        assertThat(Eventually.equalTo(() -> jdbc.queryForObject(CHECK, String.class, awardId), "MATCHES"))
            .isEqualTo("MATCHES");
    }

    @Test
    void ac33_an_award_without_a_certificate_keeps_no_check() {
        upload.upload(awardId, file("d.pdf", PDF), DocumentType.SUPPORTING_DOCUMENT, null);

        submit(TITLE);

        assertThat(check()).isEqualTo(Map.of());
    }

    @Test
    void the_backfill_checks_pending_awards_submitted_before_the_check_existed() {
        DocumentResponse certificate = upload.upload(awardId, file("e.pdf", PDF), DocumentType.CERTIFICATE, null);
        Eventually.equalTo(() -> status(certificate.id()), "COMPLETED");
        submit(TITLE);
        jdbc.update("update awards set document_check = null, document_confidence = null where award_id = ?",
            awardId);

        assertThat(backfill.backfill()).isPositive();

        assertThat(jdbc.queryForObject(CHECK, String.class, awardId)).isEqualTo("MATCHES");
        assertThat(backfill.backfill()).isZero();
    }

    private void submit(String titleUk) {
        long version = Objects.requireNonNull(jdbc.queryForObject("select version from awards where award_id = ?",
            Long.class, awardId));
        var draft = awardService.update(awardId, new AwardForm(null, titleUk, null, null, MINISTRY_CATEGORY, ISSUER,
            DATE, null, null, null, version));
        submission.submit(awardId, new SubmitRequest(draft.version(), true));
    }

    private Map<String, Object> check() {
        return jdbc.queryForList("select document_check, document_confidence::text as document_confidence "
                + "from awards where award_id = ? and document_check is not null", awardId).stream()
            .findFirst().orElse(Map.of());
    }

    private String status(long documentId) {
        return jdbc.queryForObject("select processing_status from documents where document_id = ?", String.class,
            documentId);
    }

    private String attempts(long documentId) {
        return jdbc.queryForObject("select parsed_metadata ->> 'attempts' from documents where document_id = ?",
            String.class, documentId);
    }

    private void age() {
        jdbc.update("update event_publication set publication_date = ? where completion_date is null",
            Timestamp.from(Instant.now().minus(Duration.ofMinutes(15))));
    }
}

package ua.edu.chnu.awards.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.edu.chnu.awards.authz.RoleType;
import ua.edu.chnu.awards.document.service.DocumentCheckBackfill;
import ua.edu.chnu.awards.document.service.FieldModel;
import ua.edu.chnu.awards.document.service.FieldModelFixture;
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractFunctionalTest;
import ua.edu.chnu.awards.support.AwardApi;
import ua.edu.chnu.awards.support.DocumentCheckHelper;
import ua.edu.chnu.awards.user.repository.UserRepository;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestPropertySource(properties = "app.ocr.model-enabled=true")
class DocumentCheckReviewFT extends AbstractFunctionalTest {

    private static final String SECRETARY = "ft.mark.secretary@chnu.edu.ua";
    private static final String EMPLOYEE = "ft.mark.employee@chnu.edu.ua";
    private static final String OUTSIDER = "ft.mark.outsider@chnu.edu.ua";
    private static final List<String> ACCOUNTS = List.of(SECRETARY, EMPLOYEE, OUTSIDER);
    private static final long FACULTY_ID = 10L;
    private static final long OTHER_FACULTY_ID = 9L;
    private static final long FINAL_AT_SECRETARY_CATEGORY = 21L;
    private static final String TITLE = "Грамота за сумлінну працю";
    private static final String ISSUER = "Чернівецька обласна державна адміністрація";
    private static final String TYPE = "type";
    private static final String PROBLEM = "urn:awards:problem:";
    private static final String FIELDS = "fields";
    private static final String FLAGS = "/field-flags";
    private static final String FEATURES_VERSION = "featuresVersion";
    private static final String READING = """
        {"text": "Нагороджується Петренко Анастасію Іванівну", "fields": {
          "titleUk": {"value": "%s", "confidence": 0.93, "features": {"featuresVersion": 1,
            "rule": "ANCHORED", "lineConfidence": 0.93, "length": 15, "letterShare": 0.9333}},
          "awardingOrganization": {"value": "Чернівецька міська рада", "confidence": 0.81},
          "awardDate": {"value": "%s", "confidence": 0.5}}}
        """;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DocumentCheckBackfill backfill;

    @Autowired
    private FieldModel model;

    private final LocalDate date = LocalDate.now(AwardApi.KYIV).minusMonths(2);

    @BeforeAll
    void createAccounts() {
        Organization faculty = organizationRepository.findById(FACULTY_ID).orElseThrow();
        Organization department = organizationRepository.findById(DocumentCheckHelper.departmentOf(jdbc, FACULTY_ID))
            .orElseThrow();
        Organization other = organizationRepository.findById(DocumentCheckHelper.departmentOf(jdbc, OTHER_FACULTY_ID))
            .orElseThrow();
        withRole(SECRETARY, faculty, RoleType.FACULTY_SECRETARY, faculty);
        long employee = withRole(EMPLOYEE, department, RoleType.EMPLOYEE, department);
        withRole(OUTSIDER, other, RoleType.EMPLOYEE, other);
        jdbc.update("update users set last_name = 'Петренко' where user_id = ?", employee);
        jdbc.update("insert into ocr_risk_thresholds (threshold, epsilon, delta, source, units, errors, curve)"
            + " values (0.70, 0.02, 0.10, 'MARKS', 200, 0, '[]')");
    }

    @AfterAll
    void deleteAwards() {
        jdbc.update("delete from ocr_risk_thresholds");
        jdbc.execute("alter table awards disable trigger user");
        try {
            jdbc.update("delete from awards where user_id in"
                + " (select user_id from users where email_address like 'ft.mark.%')");
        } finally {
            jdbc.execute("alter table awards enable trigger user");
        }
        ACCOUNTS.forEach(email ->
            userRepository.findByEmailAddressIgnoreCase(email).ifPresent(userRepository::delete));
    }

    @Test
    void ac41_ac42_ac4_4_the_check_lists_each_field_with_its_probability_and_names_the_recipient() {
        long award = submitted();
        long document = certificate(award);

        as(tokenOf(SECRETARY)).get(AwardApi.AWARDS + "/" + award + "/document-check").then()
            .statusCode(HttpStatus.OK.value())
            .body("awardId", equalTo((int) award))
            .body("check", equalTo("CHECK"))
            .body("recipientNamed", equalTo(true))
            .body("fields.field", contains("titleUk", "awardingOrganization", "awardDate"))
            .body("fields.result", contains("MATCH", "DIFFERS", "LOW"))
            .body("fields.confidence", contains(0.93f, 0.81f, 0.5f))
            .body("fields.probability", contains(FieldModelFixture.FALLBACK_0_93.floatValue(),
                FieldModelFixture.FALLBACK_0_75.floatValue(), FieldModelFixture.FALLBACK_0_50.floatValue()))
            .body("confidence", equalTo(0.5f))
            .body("fields[1].awardValue", equalTo(ISSUER))
            .body("fields[1].readValue", equalTo("Чернівецька міська рада"))
            .body("fields[0].documentId", equalTo((int) document))
            .body("fields.flagged", not(hasItem(true)))
            .body("text", nullValue())
            .body(not(org.hamcrest.Matchers.containsString("Нагороджується")));
        as(tokenOf(OUTSIDER)).get(AwardApi.AWARDS + "/" + award + "/document-check").then()
            .statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    void ac4_3_a_check_stored_with_another_model_version_is_recomputed_once_at_start() {
        long award = submitted();
        certificate(award);
        jdbc.update("update awards set document_check = 'MATCHES', document_confidence = 0.93,"
            + " document_check_model = 'previous' where award_id = ?", award);

        assertThat(backfill.backfill()).isPositive();

        assertThat(jdbc.queryForMap("select document_check, document_confidence::text as confidence,"
            + " document_check_model from awards where award_id = ?", award))
            .isEqualTo(Map.of("document_check", "CHECK", "confidence",
                FieldModelFixture.FALLBACK_0_50.toPlainString(), "document_check_model", model.version()));
        assertThat(model.version()).isNotEqualTo(FieldModel.OFF);
        assertThat(backfill.backfill()).isZero();
    }

    @Test
    void ac41_a_draft_answers_no_check_and_no_fields() {
        long draft = AwardApi.complete(tokenOf(EMPLOYEE), fields());

        as(tokenOf(EMPLOYEE)).get(AwardApi.AWARDS + "/" + draft + "/document-check").then()
            .statusCode(HttpStatus.OK.value())
            .body("check", nullValue())
            .body(FIELDS, empty());
    }

    @Test
    void ac44_ac4_4_a_reviewer_marks_fields_with_the_probability_shown_and_a_new_set_replaces_them() {
        long award = submitted();
        long document = certificate(award);
        String secretary = tokenOf(SECRETARY);

        flag(secretary, document, List.of("awardingOrganization", "awardDate")).then()
            .statusCode(HttpStatus.OK.value())
            .body(FIELDS, contains("awardDate", "awardingOrganization"));
        flag(secretary, document, List.of("awardingOrganization")).then().statusCode(HttpStatus.OK.value())
            .body(FIELDS, contains("awardingOrganization"));
        flag(secretary, document, List.of("awardingOrganization")).then().statusCode(HttpStatus.OK.value())
            .body(FIELDS, contains("awardingOrganization"));

        assertThat(jdbc.queryForList("select field, confidence::text as confidence, flagged,"
            + " reviewer_id is not null as reviewer from ocr_field_reviews where document_id = ?", document))
            .containsExactly(Map.of("field", "awardingOrganization",
                "confidence", FieldModelFixture.FALLBACK_0_75.toPlainString(), "flagged", true,
                "reviewer", true));
        as(secretary).get(AwardApi.AWARDS + "/" + award + "/document-check").then()
            .body("fields.flagged", contains(false, true, false));
    }

    @Test
    void ac44_only_a_reviewer_of_an_open_request_marks_fields_the_document_read() {
        long award = submitted();
        long document = certificate(award);
        String secretary = tokenOf(SECRETARY);

        flag(tokenOf(EMPLOYEE), document, List.of("titleUk")).then().statusCode(HttpStatus.FORBIDDEN.value());
        flag(tokenOf(OUTSIDER), document, List.of("titleUk")).then().statusCode(HttpStatus.NOT_FOUND.value())
            .body(TYPE, equalTo(PROBLEM + "document-not-found"));
        flag(secretary, document, List.of("descriptionUk")).then()
            .statusCode(HttpStatus.UNPROCESSABLE_ENTITY.value())
            .body(TYPE, equalTo(PROBLEM + "validation-failed"))
            .body("errors[0].code", equalTo("not-read"));
        approve(secretary, award, false);
        flag(secretary, document, List.of("titleUk")).then().statusCode(HttpStatus.CONFLICT.value())
            .body(TYPE, equalTo(PROBLEM + "request-closed"));
        assertThat(rows(document)).isZero();
    }

    @Test
    void ac44_a_request_a_colleague_holds_keeps_its_marks() {
        long award = submitted();
        long document = certificate(award);
        jdbc.update("update award_requests set current_reviewer_id ="
            + " (select user_id from users where email_address = ?) where award_id = ?", EMPLOYEE, award);

        flag(tokenOf(SECRETARY), document, List.of("titleUk")).then().statusCode(HttpStatus.CONFLICT.value())
            .body(TYPE, equalTo(PROBLEM + "request-claimed"));
        assertThat(rows(document)).isZero();
    }

    @Test
    void ac45_ac4_4_a_verified_approval_confirms_the_unmarked_fields_with_the_probability_shown() {
        long award = submitted();
        long document = certificate(award);
        String secretary = tokenOf(SECRETARY);
        flag(secretary, document, List.of("awardingOrganization")).then().statusCode(HttpStatus.OK.value());

        approve(secretary, award, true).then().statusCode(HttpStatus.OK.value());

        assertThat(status(document)).isEqualTo("VERIFIED");
        assertThat(jdbc.queryForList("select field || ':' || flagged || ':' || confidence from ocr_field_reviews"
            + " where document_id = ? order by field", String.class, document))
            .containsExactly("awardDate:false:" + FieldModelFixture.FALLBACK_0_50,
                "awardingOrganization:true:" + FieldModelFixture.FALLBACK_0_75,
                "titleUk:false:" + FieldModelFixture.FALLBACK_0_93);
    }

    @Test
    void ac2_a_verified_approval_confirms_only_the_fields_and_documents_the_pane_showed() {
        long award = submitted();
        long shown = certificate(award);
        long hidden = certificate(award, READING.formatted(TITLE, date).replace("\"text\"",
            "\"descriptionUk\": {\"value\": \"Опис\", \"confidence\": 0.99}, \"text\""));

        approve(tokenOf(SECRETARY), award, true).then().statusCode(HttpStatus.OK.value());

        assertThat(List.of(status(shown), status(hidden))).containsOnly("VERIFIED");
        assertThat(jdbc.queryForList("select field from ocr_field_reviews where document_id = ? order by field",
            String.class, shown)).containsExactly("awardDate", "awardingOrganization", "titleUk");
        assertThat(rows(hidden)).isZero();
    }

    @Test
    void ac1_a_verified_approval_that_passes_the_request_on_verifies_nothing() {
        Map<String, Object> fields = new HashMap<>(fields());
        fields.put("categoryId", AwardApi.MINISTRY_CATEGORY);
        long award = AwardApi.submitted(tokenOf(EMPLOYEE), fields);
        long document = certificate(award);

        approve(tokenOf(SECRETARY), award, true).then().statusCode(HttpStatus.OK.value())
            .body("status", equalTo("PENDING"));

        assertThat(status(document)).isEqualTo("COMPLETED");
        assertThat(rows(document)).isZero();
        assertThat(jdbc.queryForObject("select verification_badge from awards where award_id = ?", Boolean.class,
            award)).isFalse();
    }

    @Test
    void ac45_an_approval_without_verified_leaves_the_certificate_as_read() {
        long award = submitted();
        long document = certificate(award);

        approve(tokenOf(SECRETARY), award, false).then().statusCode(HttpStatus.OK.value());

        assertThat(status(document)).isEqualTo("COMPLETED");
        assertThat(rows(document)).isZero();
    }

    @Test
    void ac45_ac3_a_verified_batch_approval_verifies_every_item_without_marking_its_fields() {
        long first = submitted();
        long second = submitted();
        long firstDocument = certificate(first);
        long secondDocument = certificate(second);

        batchApprove(List.of(item(first), item(second))).then().statusCode(HttpStatus.OK.value());

        assertThat(List.of(status(firstDocument), status(secondDocument))).containsOnly("VERIFIED");
        assertThat(rows(firstDocument)).isZero();
        assertThat(rows(secondDocument)).isZero();
    }

    @Test
    void ac2_an_award_in_the_audit_sample_is_flagged_in_the_queue_refused_in_a_batch_and_approved_alone() {
        long audited = submitted();
        long other = submitted();
        long auditedDocument = certificate(audited);
        certificate(other);
        jdbc.update("update documents set audit_sample = true where document_id = ?", auditedDocument);

        as(tokenOf(SECRETARY)).queryParam("size", 100).get("/api/v1/reviews").then()
            .statusCode(HttpStatus.OK.value())
            .body("content.find { it.awardId == " + audited + " }.auditSample", equalTo(true))
            .body("content.find { it.awardId == " + other + " }.auditSample", equalTo(false));
        batchApprove(List.of(item(audited), item(other))).then().statusCode(HttpStatus.OK.value())
            .body("[0].outcome", equalTo("FAILED"))
            .body("[0].code", equalTo("audit-sample"))
            .body("[1].outcome", equalTo("DONE"));
        assertThat(status(auditedDocument)).isEqualTo("COMPLETED");

        approve(tokenOf(SECRETARY), audited, true).then().statusCode(HttpStatus.OK.value());

        assertThat(status(auditedDocument)).isEqualTo("VERIFIED");
        assertThat(rows(auditedDocument)).isEqualTo(3);
    }

    @Test
    void ac52_a_batch_decides_an_award_whose_check_changed_and_answers_the_check_it_found() {
        long award = submitted();
        certificate(award);
        jdbc.update("update awards set document_check = 'CHECK' where award_id = ?", award);

        batchApprove(List.of(item(award))).then().statusCode(HttpStatus.OK.value())
            .body("[0].outcome", equalTo("DONE"))
            .body("[0].documentCheck", equalTo("CHECK"));
    }

    @Test
    void ac53_a_verified_batch_leaves_the_documents_of_a_failed_item_as_read() {
        long decided = submitted();
        long open = submitted();
        long decidedDocument = certificate(decided);
        long openDocument = certificate(open);
        List<Map<String, Object>> items = List.of(item(decided), item(open));
        approve(tokenOf(SECRETARY), decided, false).then().statusCode(HttpStatus.OK.value());

        batchApprove(items).then().statusCode(HttpStatus.OK.value())
            .body("[0].outcome", equalTo("FAILED"))
            .body("[1].outcome", equalTo("DONE"));

        assertThat(status(decidedDocument)).isEqualTo("COMPLETED");
        assertThat(rows(decidedDocument)).isZero();
        assertThat(status(openDocument)).isEqualTo("VERIFIED");
    }

    @Test
    void ac46_the_reviewer_finds_the_marks_in_the_export_and_they_go_with_the_document() {
        long award = submitted();
        long document = certificate(award);
        String secretary = tokenOf(SECRETARY);
        flag(secretary, document, List.of("titleUk")).then().statusCode(HttpStatus.OK.value());

        as(secretary).get("/api/v1/users/me/export").then().statusCode(HttpStatus.OK.value())
            .body("export_metadata.format_version", equalTo("1.11"))
            .body("ocr_field_reviews.field", hasItem("titleUk"))
            .body("ocr_field_reviews[0].flagged", equalTo(true))
            .body("ocr_field_reviews[0].reviewed_at", not(nullValue()));
        jdbc.update("delete from documents where document_id = ?", document);
        assertThat(rows(document)).isZero();
    }

    @Test
    void ac1_4_neither_the_owner_nor_a_reviewer_gets_the_features_and_the_owner_export_keeps_them() {
        long award = submitted();
        long document = certificate(award);
        jdbc.update("update documents set processed_at = now() where document_id = ?", document);

        as(tokenOf(EMPLOYEE)).get("/api/v1/documents/" + document + "/extraction").then()
            .statusCode(HttpStatus.OK.value())
            .body("fields.titleUk.value", equalTo(TITLE))
            .body(not(org.hamcrest.Matchers.containsString(FEATURES_VERSION)));
        as(tokenOf(SECRETARY)).get(AwardApi.AWARDS + "/" + award + "/document-check").then()
            .statusCode(HttpStatus.OK.value())
            .body(not(org.hamcrest.Matchers.containsString(FEATURES_VERSION)));
        as(tokenOf(EMPLOYEE)).get("/api/v1/users/me/export").then().statusCode(HttpStatus.OK.value())
            .body(org.hamcrest.Matchers.containsString(FEATURES_VERSION));
    }

    private Response batchApprove(List<Map<String, Object>> items) {
        Map<String, Object> body = new HashMap<>();
        body.put("decision", "APPROVE");
        body.put("verified", true);
        body.put("items", items);
        return as(tokenOf(SECRETARY)).contentType(ContentType.JSON).body(body).post("/api/v1/reviews/decisions");
    }

    private long submitted() {
        return AwardApi.submitted(tokenOf(EMPLOYEE), fields());
    }

    private Map<String, Object> fields() {
        return Map.of("titleUk", TITLE, "awardingOrganization", ISSUER, "awardDate", date.toString(),
            "categoryId", FINAL_AT_SECRETARY_CATEGORY);
    }

    private long certificate(long awardId) {
        return certificate(awardId, READING.formatted(TITLE, date));
    }

    private long certificate(long awardId, String reading) {
        return DocumentCheckHelper.certificate(jdbc, awardId, "mark/" + awardId, "0.81", reading);
    }

    private Response flag(String token, long documentId, List<String> fields) {
        return as(token).contentType(ContentType.JSON).body(Map.of(FIELDS, fields))
            .put("/api/v1/documents/" + documentId + FLAGS);
    }

    private Response approve(String token, long awardId, boolean verified) {
        Map<String, Object> body = new HashMap<>(Map.of("decision", "APPROVE", "requestVersion", version(awardId)));
        if (verified) {
            body.put("verified", true);
        }
        return as(token).contentType(ContentType.JSON).body(body)
            .post(AwardApi.AWARDS + "/" + awardId + "/decisions");
    }

    private Map<String, Object> item(long awardId) {
        return Map.of("awardId", awardId, "requestVersion", version(awardId));
    }

    private long version(long awardId) {
        return jdbc.queryForObject("select version from award_requests where award_id = ?", Long.class, awardId);
    }

    private String status(long documentId) {
        return jdbc.queryForObject("select processing_status from documents where document_id = ?", String.class,
            documentId);
    }

    private int rows(long documentId) {
        return jdbc.queryForObject("select count(*) from ocr_field_reviews where document_id = ?", Integer.class,
            documentId);
    }
}

package ua.edu.chnu.awards.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import ua.edu.chnu.awards.authz.RoleType;
import ua.edu.chnu.awards.common.AdvisoryLockUtils;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;
import ua.edu.chnu.awards.document.service.RiskThresholdJob;
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractFunctionalTest;
import ua.edu.chnu.awards.support.AdvisoryLockHelper;
import ua.edu.chnu.awards.support.AwardApi;
import ua.edu.chnu.awards.support.DocumentCheckHelper;
import ua.edu.chnu.awards.user.repository.UserRepository;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestPropertySource(properties = {"app.ocr.model-enabled=true",
    "app.ocr.risk.min-units=" + OcrThresholdFT.MIN_UNITS})
class OcrThresholdFT extends AbstractFunctionalTest {

    static final int MIN_UNITS = 100;

    private static final String ADMIN = "ft.risk.admin@chnu.edu.ua";
    private static final String SECRETARY = "ft.risk.secretary@chnu.edu.ua";
    private static final String EMPLOYEE = "ft.risk.employee@chnu.edu.ua";
    private static final long UNIVERSITY_ID = 1L;
    private static final long FACULTY_ID = 10L;
    private static final long FINAL_AT_SECRETARY_CATEGORY = 21L;
    private static final int CLEAN_UNITS = 150;
    private static final int WRONG_UNITS = 2;
    private static final int CONDITIONAL_UNITS = 3000;
    private static final String THRESHOLDS = "/api/v1/ocr/thresholds";
    private static final String COMPUTED =
        "select count(*) from audit_logs where action_type = 'OCR_THRESHOLD_COMPUTED'";
    private static final String TITLE = "Грамота за сумлінну працю";
    private static final String ISSUER = "Чернівецька обласна державна адміністрація";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RiskThresholdJob job;

    @Autowired
    private DataSource dataSource;

    private final LocalDate date = LocalDate.now(AwardApi.KYIV).minusMonths(2);

    @BeforeAll
    void createAccounts() {
        Organization university = organizationRepository.findById(UNIVERSITY_ID).orElseThrow();
        Organization faculty = organizationRepository.findById(FACULTY_ID).orElseThrow();
        Organization department = organizationRepository.findById(DocumentCheckHelper.departmentOf(jdbc, FACULTY_ID))
            .orElseThrow();
        withRole(ADMIN, university, RoleType.SYSTEM_ADMIN, university);
        withRole(SECRETARY, faculty, RoleType.FACULTY_SECRETARY, faculty);
        withRole(EMPLOYEE, department, RoleType.EMPLOYEE, department);
    }

    @BeforeEach
    void clearThresholds() {
        jdbc.update("delete from ocr_risk_thresholds");
        jdbc.update("delete from documents where storage_key like 'risk/%'");
    }

    @AfterAll
    void deleteAwards() {
        jdbc.update("delete from ocr_risk_thresholds");
        jdbc.execute("alter table awards disable trigger user");
        try {
            jdbc.update("delete from awards where user_id in"
                + " (select user_id from users where email_address like 'ft.risk.%')");
        } finally {
            jdbc.execute("alter table awards enable trigger user");
        }
        for (String email : new String[] {ADMIN, SECRETARY, EMPLOYEE}) {
            userRepository.findByEmailAddressIgnoreCase(email).ifPresent(userRepository::delete);
        }
    }

    @Test
    void ac5_5_the_administrator_reads_the_threshold_and_a_reviewer_only_the_bound() {
        as(tokenOf(ADMIN)).get(THRESHOLDS).then()
            .statusCode(HttpStatus.OK.value())
            .body("threshold", equalTo(0.96f))
            .body("epsilon", equalTo(0.02f))
            .body("delta", equalTo(0.1f))
            .body("source", equalTo(OcrRiskThreshold.SHIPPED))
            .body("guarantee", equalTo(OcrRiskThreshold.JOINT))
            .body("units", greaterThan(0))
            .body("computedAt", nullValue())
            .body("curve", hasSize(5))
            .body("curve[0].pValue", org.hamcrest.Matchers.lessThanOrEqualTo(0.1f))
            .body("matching.units", greaterThan(0))
            .body("matching.confidence", equalTo(0.9f));
        as(tokenOf(SECRETARY)).get(THRESHOLDS).then().statusCode(HttpStatus.FORBIDDEN.value());
        as(tokenOf(EMPLOYEE)).get(THRESHOLDS + "/bound").then().statusCode(HttpStatus.FORBIDDEN.value());
        as(tokenOf(SECRETARY)).get(THRESHOLDS + "/bound").then()
            .statusCode(HttpStatus.OK.value())
            .body("guaranteed", equalTo(true))
            .body("guarantee", equalTo(OcrRiskThreshold.JOINT))
            .body("epsilon", equalTo(0.02f))
            .body("delta", equalTo(0.1f))
            .body("matching.units", greaterThan(0))
            .body("matching.confidence", equalTo(0.9f));
    }

    @Test
    void ac5_3_ac5_4_the_job_uses_enough_marks_audits_a_change_once_and_rechecks_open_requests_every_run() {
        long marked = submitted();
        units(marked, CLEAN_UNITS, "0.995", false);
        units(marked, WRONG_UNITS, "0.97", true);
        long open = submitted();
        certificate(open);
        stale(open);
        long audited = count(COMPUTED);

        OcrRiskThreshold first = job.run().orElseThrow();

        assertThat(first.source()).isEqualTo(OcrRiskThreshold.MARKS);
        assertThat(first.guarantee()).isEqualTo(OcrRiskThreshold.JOINT);
        assertThat(first.threshold()).isEqualByComparingTo("0.98");
        assertThat(first.units()).isEqualTo(CLEAN_UNITS + WRONG_UNITS);
        assertThat(first.errors()).isZero();
        assertThat(latestStepsEqual("[{\"from\": 0.97, \"units\": 2, \"wrong\": 2},"
            + " {\"from\": 0.99, \"units\": " + CLEAN_UNITS + ", \"wrong\": 0}]")).isTrue();
        assertThat(count(COMPUTED)).isEqualTo(audited + 1);
        assertThat(jdbc.queryForObject("select new_values ->> 'to' from audit_logs"
            + " where action_type = 'OCR_THRESHOLD_COMPUTED' order by log_id desc limit 1", String.class))
            .isEqualTo("0.98");
        assertThat(check(open)).isNotEqualTo(Map.of("document_check", "MATCHES", "confidence", "0.0100"));
        as(tokenOf(ADMIN)).get(THRESHOLDS).then().statusCode(HttpStatus.OK.value())
            .body("source", equalTo(OcrRiskThreshold.MARKS))
            .body("threshold", equalTo(0.98f))
            .body("computedAt", org.hamcrest.Matchers.notNullValue())
            .body("matching.units", greaterThan(0));

        stale(open);
        OcrRiskThreshold second = job.run().orElseThrow();

        assertThat(second.threshold()).isEqualByComparingTo("0.98");
        assertThat(count(COMPUTED)).isEqualTo(audited + 1);
        assertThat(count("select count(*) from ocr_risk_thresholds")).isEqualTo(2);
        assertThat(check(open)).isNotEqualTo(Map.of("document_check", "MATCHES", "confidence", "0.0100"));
    }

    @Test
    void ac1_ac4_marks_of_the_configured_size_store_and_serve_the_conditional_guarantee() {
        long marked = submitted();
        units(marked, CONDITIONAL_UNITS, "0.995", false);
        units(marked, WRONG_UNITS, "0.97", true);

        OcrRiskThreshold result = job.run().orElseThrow();

        assertThat(result.guarantee()).isEqualTo(OcrRiskThreshold.CONDITIONAL);
        assertThat(result.threshold()).isEqualByComparingTo("0.50");
        assertThat(result.errors()).isEqualTo(WRONG_UNITS);
        assertThat(jdbc.queryForObject("select guarantee from ocr_risk_thresholds", String.class))
            .isEqualTo(OcrRiskThreshold.CONDITIONAL);
        assertThat(jdbc.queryForObject("select epsilon from ocr_risk_thresholds", BigDecimal.class))
            .isEqualByComparingTo("0.05");
        assertThat(jdbc.queryForObject("select new_values ->> 'guarantee' from audit_logs"
            + " where action_type = 'OCR_THRESHOLD_COMPUTED' order by log_id desc limit 1", String.class))
            .isEqualTo(OcrRiskThreshold.CONDITIONAL);
        as(tokenOf(ADMIN)).get(THRESHOLDS).then().statusCode(HttpStatus.OK.value())
            .body("guarantee", equalTo(OcrRiskThreshold.CONDITIONAL))
            .body("curve", hasSize(50));
        as(tokenOf(SECRETARY)).get(THRESHOLDS + "/bound").then().statusCode(HttpStatus.OK.value())
            .body("guaranteed", equalTo(true))
            .body("epsilon", equalTo(0.05f))
            .body("guarantee", equalTo(OcrRiskThreshold.CONDITIONAL));
    }

    @Test
    void ac4_marks_outside_the_audit_sample_do_not_calibrate_the_threshold() {
        long marked = submitted();
        units(marked, MIN_UNITS, "0.995", false, false);
        units(marked, MIN_UNITS - 1, "0.995", false, true);

        OcrRiskThreshold result = job.run().orElseThrow();

        assertThat(result.source()).isEqualTo(OcrRiskThreshold.SHIPPED);
        assertThat(result.threshold()).isEqualByComparingTo("0.96");
    }

    @Test
    void ac5_3_too_few_marks_keep_the_shipped_counts() {
        long marked = submitted();
        units(marked, MIN_UNITS - 1, "0.995", false);

        OcrRiskThreshold result = job.run().orElseThrow();

        assertThat(result.source()).isEqualTo(OcrRiskThreshold.SHIPPED);
        assertThat(result.threshold()).isEqualByComparingTo("0.96");
        assertThat(jdbc.queryForObject("select source from ocr_risk_thresholds", String.class))
            .isEqualTo(OcrRiskThreshold.SHIPPED);
        assertThat(jdbc.queryForObject("select jsonb_array_length(error_steps) from ocr_risk_thresholds",
            Integer.class)).isEqualTo(10);
        assertThat(jdbc.queryForObject("select error_steps -> 0 ->> 'units' from ocr_risk_thresholds",
            String.class)).isEqualTo("17");
    }

    @Test
    void d2_two_instances_at_once_store_the_same_threshold_and_audit_it_once() throws Exception {
        long audited = count(COMPUTED);
        Callable<OcrRiskThreshold> run = () -> job.run().orElseThrow();

        List<OcrRiskThreshold> results =
            AdvisoryLockHelper.behindLock(dataSource, AdvisoryLockUtils.OCR_RISK, List.of(run, run));

        assertThat(results).extracting(OcrRiskThreshold::threshold).containsOnly(results.get(0).threshold());
        assertThat(count("select count(*) from ocr_risk_thresholds")).isEqualTo(2);
        assertThat(count(COMPUTED)).isEqualTo(audited + 1);
    }

    @Test
    void ac2_ac3_the_check_order_ranks_by_the_estimated_error_and_one_step_by_deadline() {
        long lowLate = checked("0.0500", "6 days");
        long lowEarly = checked("0.4000", "3 days");
        long high = checked("0.6000", "1 day");
        jdbc.update("insert into ocr_risk_thresholds (threshold, epsilon, delta, source, units, errors, curve,"
            + " error_steps, computed_at) values (0.99, 0.02, 0.10, 'MARKS', 120, 0, '[]', cast(? as jsonb), now())",
            "[{\"from\": 0.00, \"units\": 20, \"wrong\": 10}, {\"from\": 0.50, \"units\": 100, \"wrong\": 2}]");

        assertThat(checkOrder(List.of(lowLate, lowEarly, high))).containsExactly(lowEarly, lowLate, high);

        jdbc.update("delete from ocr_risk_thresholds");

        assertThat(checkOrder(List.of(lowLate, lowEarly, high))).containsExactly(lowLate, lowEarly, high);
    }

    private long checked(String confidence, String deadline) {
        long id = submitted();
        jdbc.update("update awards set document_check = 'CHECK', document_confidence = cast(? as numeric)"
            + " where award_id = ?", confidence, id);
        jdbc.update("update award_requests set deadline = now() + cast(? as interval) where award_id = ?", deadline,
            id);
        return id;
    }

    private List<Long> checkOrder(List<Long> ours) {
        return as(tokenOf(SECRETARY)).queryParam("order", "check").queryParam("check", "CHECK")
            .queryParam("size", 100).get("/api/v1/reviews").then().statusCode(HttpStatus.OK.value())
            .extract().jsonPath().getList("content.awardId", Long.class).stream().filter(ours::contains).toList();
    }

    private long submitted() {
        return AwardApi.submitted(tokenOf(EMPLOYEE), Map.of("titleUk", TITLE, "awardingOrganization", ISSUER,
            "awardDate", date.toString(), "categoryId", FINAL_AT_SECRETARY_CATEGORY));
    }

    private Boolean latestStepsEqual(String steps) {
        return jdbc.queryForObject("select error_steps = cast(? as jsonb) from ocr_risk_thresholds"
            + " order by computation_id desc limit 1", Boolean.class, steps);
    }

    private void units(long awardId, int count, String confidence, boolean flagged) {
        units(awardId, count, confidence, flagged, true);
    }

    private void units(long awardId, int count, String confidence, boolean flagged, boolean audited) {
        jdbc.update("""
            with docs as (
              insert into documents (award_id, file_name, file_type, file_size, storage_bucket, storage_key,
                                     uploaded_by, document_type, processing_status, audit_sample)
              select a.award_id, 'unit.pdf', 'PDF', 1024, 'awards',
                     'risk/' || a.award_id || '/' || ? || '/' || g, a.user_id, 'CERTIFICATE', 'VERIFIED', ?
                from awards a cross join generate_series(1, ?) g where a.award_id = ?
              returning document_id)
            insert into ocr_field_reviews (document_id, field, confidence, flagged)
            select d.document_id, f.field, cast(? as numeric), f.field = 'titleUk' and ?
              from docs d cross join (values ('titleUk'), ('awardingOrganization'), ('awardDate')) f(field)
            """, audited, audited, count, awardId, confidence, flagged);
    }

    private void certificate(long awardId) {
        DocumentCheckHelper.certificate(jdbc, awardId, "risk/open/" + awardId, "0.9",
            ("{\"fields\": {\"titleUk\": {\"value\": \"%s\", \"confidence\": 0.9},"
                + " \"awardingOrganization\": {\"value\": \"%s\", \"confidence\": 0.9},"
                + " \"awardDate\": {\"value\": \"%s\", \"confidence\": 0.9}}}").formatted(TITLE, ISSUER, date));
    }

    private void stale(long awardId) {
        jdbc.update("update awards set document_check = 'MATCHES', document_confidence = 0.01 where award_id = ?",
            awardId);
    }

    private Map<String, Object> check(long awardId) {
        return jdbc.queryForMap("select document_check, document_confidence::text as confidence from awards"
            + " where award_id = ?", awardId);
    }

    private long count(String sql) {
        Long count = jdbc.queryForObject(sql, Long.class);
        assertThat(count).isNotNull();
        return count;
    }
}

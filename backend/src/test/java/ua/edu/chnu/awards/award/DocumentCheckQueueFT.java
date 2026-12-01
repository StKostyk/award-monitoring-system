package ua.edu.chnu.awards.award;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import ua.edu.chnu.awards.authz.RoleType;
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractFunctionalTest;
import ua.edu.chnu.awards.support.AwardApi;
import ua.edu.chnu.awards.user.repository.UserRepository;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentCheckQueueFT extends AbstractFunctionalTest {

    private static final String SECRETARY = "ft.check.secretary@chnu.edu.ua";
    private static final String EMPLOYEE = "ft.check.employee@chnu.edu.ua";
    private static final String BULK_SECRETARY = "ft.check.bulk.secretary@chnu.edu.ua";
    private static final String BULK_OWNER = "ft.check.bulk.owner@chnu.edu.ua";
    private static final List<String> ACCOUNTS = List.of(SECRETARY, EMPLOYEE, BULK_SECRETARY, BULK_OWNER);
    private static final String REVIEWS = "/api/v1/reviews";
    private static final long FACULTY_ID = 10L;
    private static final long BULK_FACULTY_ID = 9L;
    private static final int OPEN_REQUESTS = 500;
    private static final int TIMED_CALLS = 20;
    private static final Duration LIMIT = Duration.ofSeconds(2);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private long matches;
    private long lowCheck;
    private long highCheck;
    private long pending;
    private long none;

    @BeforeAll
    void createAwards() {
        Organization faculty = organizationRepository.findById(FACULTY_ID).orElseThrow();
        Organization department = organizationRepository.findById(departmentOf(FACULTY_ID)).orElseThrow();
        withRole(SECRETARY, faculty, RoleType.FACULTY_SECRETARY, faculty);
        withRole(EMPLOYEE, department, RoleType.EMPLOYEE, department);
        createOpenRequests();
    }

    @BeforeEach
    void submitOnce() {
        if (matches != 0) {
            return;
        }
        String employee = tokenOf(EMPLOYEE);
        matches = submitted(employee, "Перевірка: збіг", "MATCHES", "0.9100", "1 day");
        lowCheck = submitted(employee, "Перевірка: низька", "CHECK", "0.4200", "5 days");
        highCheck = submitted(employee, "Перевірка: інша назва", "CHECK", "0.8800", "2 days");
        pending = submitted(employee, "Перевірка: читається", "PENDING", null, "3 days");
        none = submitted(employee, "Перевірка: без грамоти", null, null, "4 days");
    }

    @AfterAll
    void deleteAwards() {
        jdbc.execute("alter table awards disable trigger user");
        try {
            jdbc.update("delete from awards where user_id in"
                + " (select user_id from users where email_address like 'ft.check.%')");
        } finally {
            jdbc.execute("alter table awards enable trigger user");
        }
        ACCOUNTS.forEach(email ->
            userRepository.findByEmailAddressIgnoreCase(email).ifPresent(userRepository::delete));
    }

    @Test
    void ac34_every_item_carries_the_check_and_its_confidence() {
        as(tokenOf(SECRETARY)).queryParam("size", 100).get(REVIEWS).then().statusCode(HttpStatus.OK.value())
            .body(item(lowCheck) + ".documentCheck", equalTo("CHECK"))
            .body(item(lowCheck) + ".documentConfidence", equalTo(0.42f))
            .body(item(pending) + ".documentConfidence", nullValue())
            .body(item(none) + ".documentCheck", nullValue());
    }

    @Test
    void ac34_the_check_filter_keeps_one_result_and_none_keeps_awards_without_a_check() {
        String secretary = tokenOf(SECRETARY);

        as(secretary).queryParam("check", "CHECK").queryParam("size", 100).get(REVIEWS).then()
            .statusCode(HttpStatus.OK.value())
            .body("content.documentCheck", everyItem(equalTo("CHECK")))
            .body("content.awardId", hasItem((int) lowCheck))
            .body("content.awardId", not(hasItem((int) matches)));
        as(secretary).queryParam("check", "none").queryParam("size", 100).get(REVIEWS).then()
            .statusCode(HttpStatus.OK.value())
            .body("content.documentCheck", everyItem(nullValue()))
            .body("content.awardId", hasItem((int) none))
            .body("content.awardId", not(hasItem((int) pending)));
    }

    @Test
    void ac34_the_check_order_puts_check_first_by_confidence_then_pending_none_and_matches() {
        String secretary = tokenOf(SECRETARY);

        List<Long> checkOrder = ours(as(secretary).queryParam("order", "check").queryParam("size", 100)
            .get(REVIEWS).jsonPath().getList("content.awardId", Long.class));
        List<Long> deadlineOrder = ours(as(secretary).queryParam("size", 100).get(REVIEWS).jsonPath()
            .getList("content.awardId", Long.class));

        assertThat(checkOrder).containsExactly(lowCheck, highCheck, pending, none, matches);
        assertThat(deadlineOrder).containsExactly(matches, highCheck, pending, none, lowCheck);
    }

    @Test
    void ac34_an_unknown_check_or_order_answers_400() {
        String secretary = tokenOf(SECRETARY);

        as(secretary).queryParam("check", "MAYBE").get(REVIEWS).then().statusCode(HttpStatus.BAD_REQUEST.value())
            .body("type", equalTo("urn:awards:problem:invalid-parameter"))
            .body("parameter", equalTo("check"));
        as(secretary).queryParam("order", "confidence").get(REVIEWS).then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("parameter", equalTo("order"));
    }

    @Test
    void ac36_the_first_page_ordered_by_the_check_over_500_open_requests_answers_within_two_seconds() {
        String secretary = tokenOf(BULK_SECRETARY);
        as(secretary).queryParam("order", "check").get(REVIEWS).then().statusCode(HttpStatus.OK.value())
            .body("totalElements", equalTo(OPEN_REQUESTS))
            .body("content[0].documentCheck", equalTo("CHECK"));
        List<Duration> timings = new ArrayList<>();

        for (int call = 0; call < TIMED_CALLS; call++) {
            long start = System.nanoTime();
            as(secretary).queryParam("order", "check").get(REVIEWS).then().statusCode(HttpStatus.OK.value());
            timings.add(Duration.ofNanos(System.nanoTime() - start));
        }

        timings.sort(Comparator.naturalOrder());
        assertThat(timings.get((int) Math.ceil(TIMED_CALLS * 0.95) - 1)).isLessThan(LIMIT);
    }

    private long submitted(String token, String title, String check, String confidence, String deadline) {
        long id = AwardApi.submitted(token, Map.of("titleUk", title,
            "awardDate", LocalDate.now(AwardApi.KYIV).minusMonths(2).toString()));
        jdbc.update("update awards set document_check = ?, document_confidence = cast(? as numeric)"
            + " where award_id = ?", check, confidence, id);
        jdbc.update("update award_requests set deadline = now() + cast(? as interval) where award_id = ?", deadline,
            id);
        return id;
    }

    private void createOpenRequests() {
        Organization faculty = organizationRepository.findById(BULK_FACULTY_ID).orElseThrow();
        long departmentId = departmentOf(BULK_FACULTY_ID);
        Organization department = organizationRepository.findById(departmentId).orElseThrow();
        withRole(BULK_SECRETARY, faculty, RoleType.FACULTY_SECRETARY, faculty);
        long ownerId = withRole(BULK_OWNER, department, RoleType.EMPLOYEE, department);
        jdbc.execute("alter table awards disable trigger user");
        try {
            jdbc.update("insert into awards (user_id, organization_id, category_id, title_uk, awarding_organization,"
                + " award_date, status, document_check, document_confidence)"
                + " select ?, ?, 13, 'Відкритий запит ' || i, 'Організатор ' || (i % 50),"
                + " date '2024-01-01' + (i % 300), 'PENDING',"
                + " (array['MATCHES', 'CHECK', 'PENDING', null])[1 + i % 4],"
                + " case when i % 4 in (0, 1) then round((i % 100) / 100.0, 4) end"
                + " from generate_series(1, ?) as i", ownerId, departmentId, OPEN_REQUESTS);
        } finally {
            jdbc.execute("alter table awards enable trigger user");
        }
        jdbc.update("insert into award_requests (award_id, submitter_id, status, current_level, submitted_at,"
            + " deadline) select award_id, user_id, 'SUBMITTED', 'FACULTY_SECRETARY', now(),"
            + " now() + (award_id % 30) * interval '1 day' from awards where user_id = ?", ownerId);
        jdbc.execute("analyze awards");
        jdbc.execute("analyze award_requests");
    }

    private long departmentOf(long facultyId) {
        Long id = jdbc.queryForObject("select min(org_id) from organizations where parent_org_id = ?"
            + " and org_type = 'DEPARTMENT' and is_active", Long.class, facultyId);
        assertThat(id).isNotNull();
        return id;
    }

    private List<Long> ours(List<Long> awardIds) {
        List<Long> ours = List.of(matches, lowCheck, highCheck, pending, none);
        return awardIds.stream().filter(ours::contains).toList();
    }

    private static String item(long awardId) {
        return "content.find { it.awardId == " + awardId + " }";
    }
}

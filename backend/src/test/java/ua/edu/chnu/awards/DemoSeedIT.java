package ua.edu.chnu.awards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.analytics.dto.UnitHighlight;
import ua.edu.chnu.awards.analytics.dto.UniversityAnalytics;
import ua.edu.chnu.awards.analytics.export.BoardReportExporter;
import ua.edu.chnu.awards.analytics.export.ReportFile;
import ua.edu.chnu.awards.analytics.export.ReportLanguage;
import ua.edu.chnu.awards.analytics.service.UniversityAnalyticsService;
import ua.edu.chnu.awards.authz.RoleType;
import ua.edu.chnu.awards.award.dto.DuplicateFit;
import ua.edu.chnu.awards.award.service.DuplicateModelJob;
import ua.edu.chnu.awards.support.ContainersConfiguration;
import ua.edu.chnu.awards.user.entity.AccountStatus;
import ua.edu.chnu.awards.user.entity.User;
import ua.edu.chnu.awards.user.entity.UserRole;
import ua.edu.chnu.awards.user.repository.UserRepository;
import ua.edu.chnu.awards.user.repository.UserRoleRepository;

class DemoSeedIT {

    private static final String DEMO_LOCATIONS =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed/demo";
    private static final String PASSWORD = "Demo-pass-2026";
    private static final String HASH_2Y = "$2y$04$GYoaOAjEWSJ9kqym1YaoReD76IiCdzoR2aUu0HLnALB5KAzDL6G5G";
    private static final String UNIVERSITY_SEED = "db/seed/demo/R__seed_users_demo_university.sql";
    private static final long SEEDED_EMPLOYEES = 120;
    private static final long FACULTIES = 12;
    private static final long APPROVED_AWARDS = 606;
    private static final long EMPLOYEE_AWARDS = 8;
    private static final long PENDING_FACULTIES = 4;
    private static final Map<String, RoleType> EXPECTED_ROLES = Map.of(
        "admin@demo.example", RoleType.SYSTEM_ADMIN,
        "rector@demo.example", RoleType.RECTOR,
        "dean.fmi@demo.example", RoleType.DEAN,
        "secretary.fmi@demo.example", RoleType.FACULTY_SECRETARY,
        "secretary2.fmi@demo.example", RoleType.FACULTY_SECRETARY,
        "rector.secretary@demo.example", RoleType.RECTOR_SECRETARY,
        "employee.fmi@demo.example", RoleType.EMPLOYEE);

    @Nested
    @SpringBootTest(properties = {DEMO_LOCATIONS, "DEMO_PASSWORD_HASH=" + HASH_2Y})
    @Import(ContainersConfiguration.class)
    @ActiveProfiles("test")
    @Transactional
    class WithPasswordHash {

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private UserRoleRepository userRoleRepository;

        @Autowired
        private JdbcTemplate jdbc;

        @Autowired
        private UniversityAnalyticsService universityAnalytics;

        @Autowired
        private BoardReportExporter boardReport;

        @Autowired
        private DuplicateModelJob duplicateModel;

        @Test
        void demoAccountsExistWithRoles() {
            List<User> users = userRepository.findAll().stream()
                .filter(user -> EXPECTED_ROLES.containsKey(user.getEmailAddress())).toList();

            assertThat(users).extracting(User::getEmailAddress)
                .containsExactlyInAnyOrderElementsOf(EXPECTED_ROLES.keySet());
            for (User user : users) {
                assertThat(user.getAccountStatus()).as(user.getEmailAddress()).isEqualTo(AccountStatus.ACTIVE);
                List<UserRole> roles = userRoleRepository.findCurrentByUserId(user.getId(), LocalDate.now());
                assertThat(roles).extracting(UserRole::getRoleType)
                    .as(user.getEmailAddress())
                    .containsExactly(EXPECTED_ROLES.get(user.getEmailAddress()));
            }
        }

        @Test
        void demoPasswordComesFromTheConfiguredHash() {
            User admin = userRepository.findByEmailAddressIgnoreCase("admin@demo.example").orElseThrow();

            assertThat(new BCryptPasswordEncoder().matches(PASSWORD, admin.getPasswordHash())).isTrue();
        }

        @Test
        void ac1_universitySeedAddsEmployeesInTwelveFacultiesAndApprovedAwards() {
            assertThat(count("select count(*) from users u join user_roles r on r.user_id = u.user_id "
                + "where u.email_address like '%@demo.example' and r.role_type = 'EMPLOYEE'"))
                .isEqualTo(SEEDED_EMPLOYEES + 1);
            assertThat(count("select count(*) from users where email_address like '%@demo.example' "
                + "and email_address !~ '^[a-z]+[.][a-z]+[0-9]+@demo[.]example$'"))
                .isEqualTo(EXPECTED_ROLES.size());
            assertThat(count("select count(*) from users u join user_roles r on r.user_id = u.user_id "
                + "where u.email_address ~ '[0-9]@demo[.]example$' and r.role_type <> 'EMPLOYEE'")).isZero();
            assertThat(count("select count(distinct o.parent_org_id) from users u join organizations o "
                + "on o.org_id = u.organization_id where u.email_address like '%@demo.example' "
                + "and o.org_type = 'DEPARTMENT'")).isEqualTo(FACULTIES);
            assertThat(count("select count(*) from awards where status = 'APPROVED' "
                + "and award_date between date '2017-01-01' and date '2026-12-31'")).isEqualTo(APPROVED_AWARDS);
        }

        @Test
        void ac2_universityHighlightsNameTheGrowingAndTheLaggingFaculty() {
            UniversityAnalytics analytics = universityAnalytics.of(2022, 2026);

            assertThat(analytics.highlights())
                .extracting(highlight -> highlight.type() + ":" + highlight.unit().code())
                .contains(UnitHighlight.Type.GROWTH + ":IPTCS", UnitHighlight.Type.BELOW_AVERAGE + ":FPPSW")
                .doesNotContain(UnitHighlight.Type.GROWTH + ":FE", UnitHighlight.Type.DECLINE + ":FE");
        }

        @Test
        void ac2_boardReportBuildsFromTheSeed() {
            long rector = userRepository.findByEmailAddressIgnoreCase("rector@demo.example").orElseThrow().getId();

            ReportFile report = boardReport.export(2022, 2026, ReportLanguage.UK, rector);

            assertThat(report.content()).isNotEmpty();
        }

        @Test
        void ac3_employeeHasPersonalAwardsAndOtherFacultiesHavePendingAwards() {
            assertThat(count("select count(*) from awards a join users u on u.user_id = a.user_id "
                + "where u.email_address = 'employee.fmi@demo.example' and a.status = 'APPROVED'"))
                .isEqualTo(EMPLOYEE_AWARDS);
            assertThat(count("select count(*) from awards where status = 'PENDING'")).isEqualTo(PENDING_FACULTIES);
            assertThat(count("select count(distinct o.parent_org_id) from awards a join award_requests r "
                + "on r.award_id = a.award_id join organizations o on o.org_id = a.organization_id "
                + "where a.status = 'PENDING' and r.status = 'SUBMITTED' and o.parent_org_id <> 9"))
                .isEqualTo(PENDING_FACULTIES);
        }

        @Test
        void ac4_secondRunAddsNothing() throws IOException {
            String script = new ClassPathResource(UNIVERSITY_SEED).getContentAsString(StandardCharsets.UTF_8)
                .replace("${demo_password_hash}", HASH_2Y);
            List<Long> before = seededRows();

            jdbc.execute(script);

            assertThat(seededRows()).isEqualTo(before);
        }

        @Test
        void ac5_seedStoresNoDocumentsAndLeavesTheLearnedModelsAlone() {
            assertThat(count("select count(*) from documents")).isZero();
            assertThat(duplicateModel.run().source()).isEqualTo(DuplicateFit.SHIPPED);
        }

        private List<Long> seededRows() {
            return List.of(count("select count(*) from users"), count("select count(*) from user_roles"),
                count("select count(*) from consent_records"), count("select count(*) from awards"),
                count("select count(*) from award_requests"));
        }

        private long count(String sql) {
            return Objects.requireNonNull(jdbc.queryForObject(sql, Long.class));
        }
    }

    @Nested
    @SpringBootTest(properties = DEMO_LOCATIONS)
    @Import(ContainersConfiguration.class)
    @ActiveProfiles("test")
    @Transactional
    class WithoutPasswordHash {

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private JdbcTemplate jdbc;

        @Test
        void noAccountsAreCreated() {
            assertThat(userRepository.count()).isZero();
            for (String table : List.of("awards", "award_requests", "consent_records", "user_roles")) {
                assertThat(jdbc.queryForObject("select count(*) from " + table, Long.class)).as(table).isZero();
            }
        }
    }
}

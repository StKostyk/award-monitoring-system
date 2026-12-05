package ua.edu.chnu.awards.award.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static ua.edu.chnu.awards.support.AwardRows.award;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.award.config.DuplicateProperties;
import ua.edu.chnu.awards.award.dto.DuplicateMatch;
import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardStatus;
import ua.edu.chnu.awards.award.repository.AwardRepository;
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractJpaSliceTest;
import ua.edu.chnu.awards.support.TestUsers;
import ua.edu.chnu.awards.user.entity.User;
import ua.edu.chnu.awards.user.repository.UserRepository;

class DuplicateFinderIT extends AbstractJpaSliceTest {

    private static final LocalDate DATE = LocalDate.of(2025, 5, 1);
    private static final String TITLE = "Грамота Міністерства освіти і науки";
    private static final int MIN_PAIRS = 2000;
    private static final double PROBABILITY = 0.5;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private AwardRepository awardRepository;

    private DuplicateFinder finder;
    private User owner;

    @BeforeEach
    void setUp() {
        DuplicateModelStore store = mock(DuplicateModelStore.class);
        when(store.latest()).thenReturn(Optional.empty());
        DuplicateModel model = new DuplicateModel(store, new ObjectMapper());
        finder = new DuplicateFinder(new NamedParameterJdbcTemplate(jdbc), model,
            new DuplicateProperties(MIN_PAIRS, PROBABILITY));
        Organization department = organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow();
        owner = userRepository.saveAndFlush(TestUsers.user("duplicate.owner@chnu.edu.ua", department));
    }

    @Test
    void ac2_4_aSimilarUkrainianTitleOnTheSameDayIsAMatch() {
        long first = insert(owner, null, "Грамота Міністерства освіти і науки", "PENDING", DATE);
        long second = insert(owner, null, "грамота міністерства освіти і науки України", "DRAFT", DATE);

        assertThat(finder.matches(List.of(second))).containsOnlyKeys(second);
        DuplicateMatch match = finder.matches(List.of(second)).get(second).getFirst();
        assertThat(match).usingRecursiveComparison().ignoringFields("matchProbability").isEqualTo(new DuplicateMatch(
            first, null, "Грамота Міністерства освіти і науки", DATE, AwardStatus.PENDING, 0));
        assertThat(match.matchProbability()).isBetween(PROBABILITY, 1.0);
    }

    @Test
    void ac2_4_englishTitlesAreComparedIgnoringCase() {
        long first = insert(owner, "Best Paper Award", null, "DRAFT", DATE);
        long second = insert(owner, "best paper award", "Нагорода за найкращу статтю", "DRAFT", DATE);

        assertThat(finder.matches(List.of(first, second))).containsOnlyKeys(first, second);
    }

    @Test
    void ac6_1_ac6_2_aDateOffByTwoDaysWithTheSameIssuerIsAMatch() {
        long first = insert(owner, null, TITLE, "PENDING", DATE);
        long typo = insert(owner, null, TITLE, "DRAFT", DATE.plusDays(2));

        assertThat(finder.matches(List.of(typo)).get(typo)).singleElement()
            .satisfies(match -> assertThat(match.id()).isEqualTo(first))
            .satisfies(match -> assertThat(match.matchProbability()).isGreaterThanOrEqualTo(PROBABILITY));
    }

    @Test
    void ac6_2_twoDifferentAwardsOfOneDayWithAWeaklySimilarTitleAreNoMatch() {
        insert(owner, null, "Перша повернута", "PENDING", DATE);
        long second = insert(owner, null, "Друга повернута", "DRAFT", DATE);

        assertThat(finder.matches(List.of(second))).isEmpty();
    }

    @Test
    void ac2_4_ac6_2_theSameEventAnotherYearADifferentTitleOrAnotherOwnerIsNoMatch() {
        User colleague = userRepository.saveAndFlush(TestUsers.user("duplicate.colleague@chnu.edu.ua",
            owner.getOrganization()));
        insert(owner, null, "Грамота Міністерства освіти і науки", "PENDING", DATE.minusYears(1));
        insert(owner, null, "Подяка ректора університету", "PENDING", DATE);
        insert(colleague, null, "Грамота Міністерства освіти і науки", "PENDING", DATE);
        long draft = insert(owner, null, "Грамота Міністерства освіти і науки", "DRAFT", DATE);

        assertThat(finder.matches(List.of(draft))).isEmpty();
        assertThat(finder.matches(List.of())).isEmpty();
    }

    @Test
    void ac0_5_unitAwardsAreComparedWithTheAwardsOfTheSameUnitWhoeverEnteredThem() {
        User secretary = userRepository.saveAndFlush(TestUsers.user("duplicate.secretary@chnu.edu.ua",
            owner.getOrganization()));
        long first = award(jdbc, owner.getId()).unit(TestUsers.FMI_FACULTY_ID).titleUk(TITLE).status("PENDING")
            .insert();
        long draft = award(jdbc, secretary.getId()).unit(TestUsers.FMI_FACULTY_ID).titleUk(TITLE).insert();
        award(jdbc, secretary.getId()).unit(TestUsers.DAI_DEPARTMENT_ID).titleUk(TITLE).insert();
        award(jdbc, owner.getId()).unit(TestUsers.FMI_FACULTY_ID).titleUk(TITLE).insert();

        assertThat(finder.matches(List.of(draft)).get(draft)).extracting(DuplicateMatch::id).containsExactly(first);
    }

    @Test
    void ac0_5_personalAndUnitAwardsAreNeverCompared() {
        long personal = insert(owner, null, TITLE, "PENDING", DATE);
        long unit = award(jdbc, owner.getId()).unit(TestUsers.DAI_DEPARTMENT_ID).titleUk(TITLE).insert();

        assertThat(finder.matches(List.of(personal, unit))).isEmpty();
    }

    @Test
    void ac6_1_a_decomposed_copy_is_stored_composed_and_found_with_the_same_title_and_issuer() {
        String title = "Подяка Київського університету";
        String issuer = "Київський університет";
        final long first = award(jdbc, owner.getId()).titleUk(title).awardingOrganization(issuer).status("PENDING")
            .awardDate(DATE).insert();
        Award copy = awardRepository.saveAndFlush(Award.builder().owner(owner).organization(owner.getOrganization())
            .titleUk(Normalizer.normalize(title, Normalizer.Form.NFD))
            .awardingOrganization(Normalizer.normalize(issuer, Normalizer.Form.NFD)).awardDate(DATE).build());
        copy.setTitle(Normalizer.normalize("Kyïv letter", Normalizer.Form.NFD));
        awardRepository.saveAndFlush(copy);

        assertThat(jdbc.queryForMap("select title, title_uk, awarding_organization from awards where award_id = ?",
            copy.getId())).containsValues("Kyïv letter", title, issuer);
        assertThat(levels(copy.getId(), first)).containsEntry("title_level", 0).containsEntry("issuer_level", 0);
        assertThat(finder.matches(List.of(copy.getId())).get(copy.getId())).extracting(DuplicateMatch::id)
            .containsExactly(first);
    }

    @Test
    void ac6_1_a_missing_or_blank_issuer_has_the_missing_level() {
        long first = award(jdbc, owner.getId()).titleUk(TITLE).awardingOrganization("МОН").status("PENDING").insert();
        long missing = award(jdbc, owner.getId()).titleUk(TITLE).awardingOrganization(null).insert();
        long blank = award(jdbc, owner.getId()).titleUk(TITLE).awardingOrganization("  ").insert();
        long same = award(jdbc, owner.getId()).titleUk(TITLE).awardingOrganization(" мон ").insert();

        assertThat(levels(missing, first)).containsEntry("issuer_level", 3);
        assertThat(levels(first, missing)).containsEntry("issuer_level", 3);
        assertThat(levels(blank, first)).containsEntry("issuer_level", 3);
        assertThat(levels(same, first)).containsEntry("issuer_level", 0);
    }

    private Map<String, Object> levels(long checked, long other) {
        return jdbc.queryForMap(DuplicateSqlUtils.pairs("b.award_id as match_id",
            "a.award_id = " + checked + " and b.award_id = " + other));
    }

    private long insert(User user, String title, String titleUk, String status, LocalDate date) {
        return award(jdbc, user.getId()).title(title).titleUk(titleUk).status(status).awardDate(date).insert();
    }
}

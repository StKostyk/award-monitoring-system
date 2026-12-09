package ua.edu.chnu.awards.award;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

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

import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.edu.chnu.awards.authz.RoleType;
import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractFunctionalTest;
import ua.edu.chnu.awards.support.AwardApi;
import ua.edu.chnu.awards.support.TestUsers;
import ua.edu.chnu.awards.user.repository.UserRepository;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CategoryProposalFT extends AbstractFunctionalTest {

    private static final String OWNER = "ft.proposal.owner@chnu.edu.ua";
    private static final String OTHER = "ft.proposal.other@chnu.edu.ua";
    private static final String ADMIN = "ft.proposal.admin@chnu.edu.ua";
    private static final List<String> ACCOUNTS = List.of(OWNER, OTHER, ADMIN);
    private static final String PROPOSALS = "/api/v1/category-proposals";
    private static final String SETTLEMENT = PROPOSALS + "/settlement";
    private static final long REGIONAL_ROOT = 80L;
    private static final int REGIONAL_SCORE = 70;
    private static final int NATIONAL_SCORE = 80;
    private static final int NOTE_MAX = 500;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeAll
    void createUsers() {
        Organization department = organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow();
        Organization university = organizationRepository.findById(TestUsers.UNIVERSITY_ID).orElseThrow();
        withRole(OWNER, department, RoleType.EMPLOYEE, department);
        withRole(OTHER, department, RoleType.EMPLOYEE, department);
        withRole(ADMIN, university, RoleType.SYSTEM_ADMIN, university);
    }

    @AfterAll
    void deleteUsers() {
        jdbc.update("delete from awards where user_id in (select user_id from users"
            + " where email_address like 'ft.proposal.%')");
        jdbc.update("delete from award_categories where not is_system and name like 'FT proposal%'");
        ACCOUNTS.forEach(email ->
            userRepository.findByEmailAddressIgnoreCase(email).ifPresent(userRepository::delete));
    }

    @Test
    void ac1_aProposalGivesTheDraftTheRootOfItsLevelAndShowsOnTheAward() {
        String owner = tokenOf(OWNER);
        long id = AwardApi.complete(owner, Map.of("titleUk", "Премія обласної ради для молодих учених"));
        long version = AwardApi.version(owner, id);

        propose(owner, id, "Обласна премія молодих учених", "REGIONAL", "Щорічна, вручає обласна рада", version)
            .then().statusCode(HttpStatus.OK.value())
            .body("category.id", equalTo((int) REGIONAL_ROOT))
            .body("category.level", equalTo("REGIONAL"))
            .body("proposedCategory.name", equalTo("Обласна премія молодих учених"))
            .body("proposedCategory.note", equalTo("Щорічна, вручає обласна рада"))
            .body("version", equalTo((int) version + 1));

        as(owner).get(AwardApi.AWARDS + "/" + id).then().statusCode(HttpStatus.OK.value())
            .body("proposedCategory.name", equalTo("Обласна премія молодих учених"));
    }

    @Test
    void ac1_aProposalWithoutNameOrLevelOrWithALongNoteNamesTheFields() {
        String owner = tokenOf(OWNER);
        long id = AwardApi.complete(owner, Map.of("titleUk", "Відзнака без назви категорії"));
        long version = AwardApi.version(owner, id);

        propose(owner, id, " ", null, "x".repeat(NOTE_MAX + 1), version)
            .then().statusCode(HttpStatus.UNPROCESSABLE_ENTITY.value())
            .body("errors.field", containsInAnyOrder("name", "note", "level"));
        propose(owner, id, "Назва", "REGIONAL", null, version - 1)
            .then().statusCode(HttpStatus.CONFLICT.value());
    }

    @Test
    void ac1_onlyTheOwnerProposesAndOnlyOnADraft() {
        String owner = tokenOf(OWNER);
        long id = AwardApi.submitted(owner, Map.of("titleUk", "Подана відзнака без пропозиції"));
        long draft = AwardApi.complete(owner, Map.of("titleUk", "Чернетка іншого працівника"));

        propose(owner, id, "Назва", "REGIONAL", null, AwardApi.version(owner, id))
            .then().statusCode(HttpStatus.CONFLICT.value());
        propose(tokenOf(OTHER), draft, "Назва", "REGIONAL", null, AwardApi.version(owner, draft))
            .then().statusCode(HttpStatus.NOT_FOUND.value());
    }

    @Test
    void ac1_choosingACatalogueCategoryDropsTheProposal() {
        String owner = tokenOf(OWNER);
        long id = AwardApi.complete(owner, Map.of("titleUk", "Відзнака з передуманою категорією"));
        long version = propose(owner, id, "Передумана категорія", "LOCAL", null, AwardApi.version(owner, id))
            .then().statusCode(HttpStatus.OK.value()).extract().jsonPath().getLong("version");
        Map<String, Object> form = new HashMap<>(Map.of("titleUk", "Відзнака з передуманою категорією",
            "categoryId", AwardApi.MINISTRY_CATEGORY, "version", version));

        as(owner).contentType(ContentType.JSON).body(form).put(AwardApi.AWARDS + "/" + id)
            .then().statusCode(HttpStatus.OK.value())
            .body("category.id", equalTo((int) AwardApi.MINISTRY_CATEGORY))
            .body("proposedCategory", nullValue());
    }

    @Test
    void ac2_ac3_theAwardCountsAtTheChosenLevelUntilTheAdministratorAddsTheCategory() {
        String owner = tokenOf(OWNER);
        long id = AwardApi.complete(owner, Map.of("titleUk", "Грамота обласного конкурсу FT"));
        propose(owner, id, "FT proposal regional contest", "REGIONAL", "Обласний конкурс",
            AwardApi.version(owner, id)).then().statusCode(HttpStatus.OK.value());
        AwardApi.submit(owner, id, AwardApi.version(owner, id), true).then().statusCode(HttpStatus.OK.value());
        assertThat(jdbc.queryForObject("select impact_score from awards where award_id = ?", Integer.class, id))
            .isEqualTo(REGIONAL_SCORE);
        jdbc.update("update awards set status = 'APPROVED' where award_id = ?", id);
        as(owner).get("/api/v1/analytics/me").then().statusCode(HttpStatus.OK.value())
            .body("byLevel.level", hasItem("REGIONAL"));
        String admin = tokenOf(ADMIN);

        as(admin).get(PROPOSALS).then().statusCode(HttpStatus.OK.value())
            .body("find { it.name == 'FT proposal regional contest' }.level", equalTo("REGIONAL"))
            .body("find { it.name == 'FT proposal regional contest' }.awards", equalTo(1))
            .body("find { it.name == 'FT proposal regional contest' }.notes", contains("Обласний конкурс"));
        as(owner).get(PROPOSALS).then().statusCode(HttpStatus.FORBIDDEN.value());
        Response settled = settle(admin, "ft proposal REGIONAL contest ", "REGIONAL", null,
            "FT proposal Regional Contest", "Обласний конкурс FT");

        settled.then().statusCode(HttpStatus.OK.value()).body("awards", equalTo(1))
            .body("category.level", equalTo("REGIONAL")).body("category.nameUk", equalTo("Обласний конкурс FT"));
        long categoryId = settled.jsonPath().getLong("category.id");
        assertThat(jdbc.queryForObject("select parent_category_id from award_categories where category_id = ?",
            Long.class, categoryId)).isEqualTo(REGIONAL_ROOT);
        assertThat(jdbc.queryForMap("select category_id, proposed_category from awards where award_id = ?", id))
            .containsEntry("category_id", categoryId).containsEntry("proposed_category", null);
        assertThat(jdbc.queryForObject("select comment from award_versions where award_id = ? and action = 'CORRECTED'",
            String.class, id)).contains("FT proposal Regional Contest");
        as(admin).get(PROPOSALS).then().statusCode(HttpStatus.OK.value())
            .body("name", not(hasItem("FT proposal regional contest")));
        as(owner).get("/api/v1/award-categories").then().statusCode(HttpStatus.OK.value())
            .body("find { it.id == 80 }.children.name", hasItem("FT proposal Regional Contest"));
    }

    @Test
    void ac2_mappingMovesEveryAwardWaitingWithTheSameNameAndLevel() {
        String owner = tokenOf(OWNER);
        long first = AwardApi.submitted(owner, Map.of("titleUk", "Перша відзнака з мапінгом"));
        long second = AwardApi.complete(owner, Map.of("titleUk", "Друга відзнака з мапінгом"));
        jdbc.update("update awards set category_id = ?, proposed_category = 'FT proposal ministry letter',"
            + " impact_score = ? where award_id = ?", REGIONAL_ROOT, REGIONAL_SCORE, first);
        propose(owner, second, "ft proposal MINISTRY letter", "REGIONAL", null, AwardApi.version(owner, second))
            .then().statusCode(HttpStatus.OK.value());
        String admin = tokenOf(ADMIN);

        settle(admin, "FT proposal ministry letter", "REGIONAL", 99_999L, null, null)
            .then().statusCode(HttpStatus.UNPROCESSABLE_ENTITY.value()).body("errors[0].field", equalTo("categoryId"));
        settle(admin, "FT proposal ministry letter", "REGIONAL", null, "Ministry Recognition", null)
            .then().statusCode(HttpStatus.UNPROCESSABLE_ENTITY.value()).body("errors[0].code", equalTo("taken"));
        settle(admin, "FT proposal ministry letter", "REGIONAL", AwardApi.MINISTRY_CATEGORY, null, null)
            .then().statusCode(HttpStatus.OK.value()).body("awards", equalTo(2))
            .body("category.level", equalTo("NATIONAL"));

        assertThat(jdbc.queryForList("select category_id from awards where award_id in (?, ?)", Long.class,
            first, second)).containsOnly(AwardApi.MINISTRY_CATEGORY);
        assertThat(jdbc.queryForObject("select impact_score from awards where award_id = ?", Integer.class, first))
            .isEqualTo(NATIONAL_SCORE);
        settle(admin, "FT proposal ministry letter", "REGIONAL", AwardApi.MINISTRY_CATEGORY, null, null)
            .then().statusCode(HttpStatus.NOT_FOUND.value());
    }

    private static Response propose(String token, long id, String name, String level, String note, long version) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("level", level);
        body.put("note", note);
        body.put("version", version);
        return as(token).contentType(ContentType.JSON).body(body)
            .put(AwardApi.AWARDS + "/" + id + "/category-proposal");
    }

    private static Response settle(String token, String name, String level, Long categoryId, String newName,
                                   String newNameUk) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("level", level);
        body.put("categoryId", categoryId);
        body.put("newName", newName);
        body.put("newNameUk", newNameUk);
        return as(token).contentType(ContentType.JSON).body(body).post(SETTLEMENT);
    }
}

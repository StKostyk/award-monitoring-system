package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractIntegrationTest;
import ua.edu.chnu.awards.support.TestUsers;
import ua.edu.chnu.awards.user.entity.User;
import ua.edu.chnu.awards.user.repository.UserRepository;

class IssuerAliasesIT extends AbstractIntegrationTest {

    private static final String RECOGNISED = "міністерство освіти і науки україни";
    private static final String CORRECTED = "МОН України";
    private static final String OTHER = "Міністерство освіти і науки України";

    @Autowired
    private IssuerAliases aliases;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<User> users = new ArrayList<>();

    @AfterEach
    void tearDown() {
        userRepository.deleteAll(users);
    }

    @Test
    void ac52_ac53_anotherOwnersValueAppliesOnceTwoOwnersVotedAndTheLatestVoteWins() {
        User first = user(1);
        aliases.vote(first.getId(), RECOGNISED, "Хибна назва");
        aliases.vote(first.getId(), RECOGNISED, CORRECTED);
        assertThat(aliases.lookup(first.getId(), RECOGNISED)).isEmpty();

        final User owner = user(3);
        assertThat(aliases.lookup(owner.getId(), RECOGNISED)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from ocr_alias_votes where user_id = ?", Long.class,
            first.getId())).isEqualTo(1);

        User second = user(2);
        aliases.vote(second.getId(), RECOGNISED, CORRECTED);
        assertThat(aliases.lookup(owner.getId(), RECOGNISED)).contains(new IssuerAliases.Alias(CORRECTED, false));

        assertThat(aliases.lookup(owner.getId(), "інший текст")).isEmpty();
    }

    @Test
    void ac4_anOwnersOwnVoteRewritesOnlyOnceTwoOwnersVotedForItsValue() {
        User owner = user(4);
        aliases.vote(owner.getId(), RECOGNISED, OTHER);
        assertThat(aliases.lookup(owner.getId(), RECOGNISED)).isEmpty();

        User first = user(5);
        User second = user(6);
        aliases.vote(first.getId(), RECOGNISED, CORRECTED);
        aliases.vote(second.getId(), RECOGNISED, CORRECTED);
        assertThat(aliases.lookup(owner.getId(), RECOGNISED)).isEmpty();
        assertThat(aliases.lookup(first.getId(), RECOGNISED)).contains(new IssuerAliases.Alias(CORRECTED, true));

        aliases.vote(first.getId(), RECOGNISED, OTHER);
        assertThat(aliases.lookup(owner.getId(), RECOGNISED)).contains(new IssuerAliases.Alias(OTHER, true));
    }

    private User user(int number) {
        Organization department = organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow();
        User user = userRepository.save(TestUsers.user("it.alias" + number + "@chnu.edu.ua", department));
        users.add(user);
        return user;
    }
}

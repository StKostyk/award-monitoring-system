package ua.edu.chnu.awards.award;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import ua.edu.chnu.awards.award.config.DuplicateProperties;
import ua.edu.chnu.awards.award.dto.DuplicateFit;
import ua.edu.chnu.awards.award.service.DuplicateModel;
import ua.edu.chnu.awards.award.service.DuplicateModelJob;
import ua.edu.chnu.awards.award.service.DuplicateModelStore;
import ua.edu.chnu.awards.common.AdvisoryLockUtils;
import ua.edu.chnu.awards.organization.repository.OrganizationRepository;
import ua.edu.chnu.awards.support.AbstractFunctionalTest;
import ua.edu.chnu.awards.support.AdvisoryLockHelper;
import ua.edu.chnu.awards.support.AwardRows;
import ua.edu.chnu.awards.support.TestUsers;
import ua.edu.chnu.awards.user.entity.User;
import ua.edu.chnu.awards.user.repository.UserRepository;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestPropertySource(properties = "app.duplicates.min-pairs=" + DuplicateModelFT.MIN_PAIRS)
class DuplicateModelFT extends AbstractFunctionalTest {

    static final int MIN_PAIRS = 10;

    private static final String OWNER = "ft.dup.owner@chnu.edu.ua";
    private static final String TITLE = "Грамота за перемогу в міському турнірі з шахів";
    private static final LocalDate DATE = LocalDate.of(2018, 2, 3);
    private static final List<String> EVENTS = List.of(TITLE, "Почесна грамота Міністерства освіти і науки України",
        "Диплом переможця обласної олімпіади з математики", "Подяка за участь у науковій конференції",
        "Диплом лауреата конкурсу молодих науковців", "Сертифікат учасника міжнародного семінару",
        "Грамота обласної ради за багаторічну працю", "Медаль «За наукові досягнення»");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private DuplicateModelJob job;

    @Autowired
    private DuplicateModelStore store;

    @Autowired
    private DuplicateModel model;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private DataSource dataSource;

    private User owner;

    @BeforeAll
    void createOwner() {
        owner = userRepository.saveAndFlush(TestUsers.user(OWNER,
            organizationRepository.findById(TestUsers.DAI_DEPARTMENT_ID).orElseThrow()));
    }

    @BeforeEach
    void clear() {
        jdbc.update("delete from duplicate_model_fits");
        jdbc.update("delete from awards where user_id = ?", owner.getId());
    }

    @AfterAll
    void deleteOwner() {
        model.use(model.shipped().parameters());
        jdbc.update("delete from duplicate_model_fits");
        jdbc.update("delete from awards where user_id = ?", owner.getId());
        userRepository.deleteById(owner.getId());
    }

    @Test
    void ac6_3_too_few_pairs_store_the_shipped_parameters() {
        award(TITLE, DATE);
        award(TITLE, DATE.plusYears(1));

        DuplicateFit fit = new DuplicateModelJob(store, model, new DuplicateProperties(Integer.MAX_VALUE, 0.5),
            transactions).run();

        assertThat(fit.source()).isEqualTo(DuplicateFit.SHIPPED);
        assertThat(jdbc.queryForObject("select source from duplicate_model_fits", String.class))
            .isEqualTo(DuplicateFit.SHIPPED);
    }

    @Test
    void ac6_3_a_degenerate_fit_is_refused_and_each_run_stores_the_shipped_parameters() {
        for (int event = 0; event < EVENTS.size(); event++) {
            LocalDate date = DATE.plusDays(event * 20L);
            award(EVENTS.get(event), date);
            award(EVENTS.get(event), date.plusDays(event % 2 * 2L));
            award(EVENTS.get(event), date.plusYears(1));
            award(EVENTS.get(event), date.plusYears(2));
        }

        DuplicateFit first = job.run();
        DuplicateFit second = job.run();

        assertThat(first.source()).isEqualTo(DuplicateFit.SHIPPED);
        assertThat(second.parameters()).isEqualTo(model.shipped().parameters());
        assertThat(jdbc.queryForList("select source from duplicate_model_fits", String.class))
            .containsExactly(DuplicateFit.SHIPPED, DuplicateFit.SHIPPED);
        assertThat(jdbc.queryForObject("select parameters -> 'classes' ->> 0 from duplicate_model_fits limit 1",
            String.class)).isEqualTo("D");
    }

    @Test
    void d2_two_instances_at_once_fit_one_after_the_other() throws Exception {
        award(TITLE, DATE);
        award(TITLE, DATE.plusYears(1));
        Callable<DuplicateFit> run = job::run;

        List<DuplicateFit> fits =
            AdvisoryLockHelper.behindLock(dataSource, AdvisoryLockUtils.DUPLICATE_FIT, List.of(run, run));

        assertThat(fits).extracting(DuplicateFit::source).containsOnly(DuplicateFit.SHIPPED);
        assertThat(jdbc.queryForList("select source from duplicate_model_fits", String.class))
            .containsExactly(DuplicateFit.SHIPPED, DuplicateFit.SHIPPED);
    }

    private void award(String title, LocalDate date) {
        AwardRows.award(jdbc, owner.getId()).title(null).titleUk(title).status("PENDING").awardDate(date).insert();
    }
}

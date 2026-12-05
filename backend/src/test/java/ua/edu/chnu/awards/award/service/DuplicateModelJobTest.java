package ua.edu.chnu.awards.award.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.award.config.DuplicateProperties;
import ua.edu.chnu.awards.award.dto.DuplicateFit;

class DuplicateModelJobTest {

    private static final int MIN_PAIRS = 2000;

    private final DuplicateModelStore store = mock(DuplicateModelStore.class);
    private final DuplicateModel model = new DuplicateModel(store, new ObjectMapper());
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);

    @Test
    void ac6_3_enough_pairs_are_fitted_by_em_stored_and_put_in_force() {
        when(store.patterns()).thenReturn(DuplicateModelUtilsTest.simulated(new Random(11L)));
        inTransaction();

        DuplicateFit fit = new DuplicateModelJob(store, model, new DuplicateProperties(MIN_PAIRS, 0.5), transactions)
            .run();

        assertThat(fit.source()).isEqualTo(DuplicateFit.EM);
        assertThat(fit.pairs()).isEqualTo(DuplicateModelUtilsTest.PAIRS);
        assertThat(fit.iterations()).isPositive();
        assertThat(fit.logLikelihood()).isNotNull();
        assertThat(fit.matchShare().doubleValue()).isBetween(0.1, 0.3);
        verify(store).lock();
        verify(store).insert(fit);
        assertThat(model.probability(List.of(0, 1, 0, 0, 0)))
            .isEqualTo(DuplicateModelUtils.probability(fit.parameters(), List.of(0, 1, 0, 0, 0)));
    }

    @Test
    void ac6_3_too_few_pairs_keep_the_shipped_parameters() {
        when(store.patterns()).thenReturn(DuplicateModelUtilsTest.simulated(new Random(11L)));
        inTransaction();

        DuplicateFit fit = new DuplicateModelJob(store, model,
            new DuplicateProperties(DuplicateModelUtilsTest.PAIRS + 1, 0.5), transactions).run();

        assertThat(fit).isEqualTo(model.shipped());
        verify(store).insert(model.shipped());
    }

    @SuppressWarnings("unchecked")
    private void inTransaction() {
        when(transactions.execute(any())).thenAnswer(call ->
            ((TransactionCallback<DuplicateFit>) call.getArgument(0)).doInTransaction(new SimpleTransactionStatus()));
    }
}

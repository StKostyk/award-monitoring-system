package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import ua.edu.chnu.awards.audit.entity.AuditAction;
import ua.edu.chnu.awards.audit.service.AuditService;
import ua.edu.chnu.awards.document.config.OcrRiskProperties;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;

class RiskThresholdJobTest {

    private final RiskThresholdStore store = mock(RiskThresholdStore.class);
    private final FieldModel model = mock(FieldModel.class);
    private final AuditService audit = mock(AuditService.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final DocumentCheckBackfill backfill = mock(DocumentCheckBackfill.class);

    @Test
    void ac5_4_a_run_with_the_field_model_off_stores_no_threshold_audits_nothing_and_rechecks_nothing() {
        when(model.active()).thenReturn(false);
        RiskThresholdJob job = new RiskThresholdJob(store, mock(RiskThresholds.class), model,
            mock(OcrRiskProperties.class), audit, transactions, backfill, Clock.systemUTC());

        assertThat(job.run()).isEmpty();

        verifyNoInteractions(store, audit, transactions, backfill);
    }

    @Test
    void ac2_a_change_of_epsilon_alone_is_audited() {
        when(model.active()).thenReturn(true);
        when(transactions.execute(any())).thenAnswer(call -> call.<TransactionCallback<?>>getArgument(0)
            .doInTransaction(null));
        when(store.latest()).thenReturn(Optional.of(threshold("0.02")));
        RiskThresholds thresholds = mock(RiskThresholds.class);
        when(thresholds.compute(any(), any(), any())).thenReturn(threshold("0.05"));
        RiskThresholdJob job = new RiskThresholdJob(store, thresholds, model, OcrPropertiesHelper.risk(), audit,
            transactions, backfill, Clock.systemUTC());

        job.run();

        verify(audit).record(eq(AuditAction.OCR_THRESHOLD_COMPUTED), any(), any(), anyLong(), anyMap());
    }

    private static OcrRiskThreshold threshold(String epsilon) {
        return new OcrRiskThreshold(new BigDecimal("0.50"), new BigDecimal(epsilon), new BigDecimal("0.10"),
            OcrRiskThreshold.CONDITIONAL, OcrRiskThreshold.MARKS, 3000, 0, null, List.of());
    }
}

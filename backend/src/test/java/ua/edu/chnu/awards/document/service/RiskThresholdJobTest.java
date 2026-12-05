package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import ua.edu.chnu.awards.audit.service.AuditService;
import ua.edu.chnu.awards.document.config.OcrRiskProperties;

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
}

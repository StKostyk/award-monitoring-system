package ua.edu.chnu.awards.document.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import ua.edu.chnu.awards.audit.entity.AuditAction;
import ua.edu.chnu.awards.audit.entity.AuditEntityConstants;
import ua.edu.chnu.awards.audit.service.AuditService;
import ua.edu.chnu.awards.document.config.OcrRiskProperties;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * The nightly calibration of the document check threshold (AC-5.3, AC-5.4): reviewer marks of the window when there
 * are enough of them, the shipped counts otherwise; one stored row per run, one audit row when the threshold or
 * its guarantee changed (story 9.7.21), and a recheck of the pending awards.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RiskThresholdJob {

    private final RiskThresholdStore store;
    private final RiskThresholds thresholds;
    private final FieldModel model;
    private final OcrRiskProperties risk;
    private final AuditService audit;
    private final TransactionTemplate transactions;
    private final DocumentCheckBackfill backfill;
    private final Clock clock;

    /**
     * Runs the calibration at the configured time.
     */
    @Scheduled(cron = "${app.ocr.calibration-cron:0 0 5 * * *}", zone = "Europe/Kyiv")
    public void scheduled() {
        run();
    }

    /**
     * Computes and stores the threshold, then rechecks the pending awards; the recheck writes only checks that
     * differ, so it also repairs a recheck that failed on an earlier run. While the field model is off or not
     * loaded the run is skipped and the last threshold stays in force.
     *
     * @return the stored threshold, empty when the run was skipped
     */
    public Optional<OcrRiskThreshold> run() {
        if (!model.active()) {
            log.warn("Document check threshold not computed: the field model is off or not loaded");
            return Optional.empty();
        }
        Outcome outcome = Objects.requireNonNull(transactions.execute(status -> compute()));
        int rechecked = backfill.refreshPending();
        if (outcome.changed()) {
            log.info("Document check threshold {} ({}), {} pending awards rechecked",
                outcome.threshold().threshold(), outcome.threshold().source(), rechecked);
        }
        return Optional.of(outcome.threshold());
    }

    private Outcome compute() {
        store.lock();
        Optional<OcrRiskThreshold> previous = store.latest();
        Instant now = clock.instant();
        List<LearnThenTestUtils.UnitBin> marks = store.marks(now.minus(Duration.ofDays(risk.windowDays())));
        boolean enough = marks.stream().mapToInt(LearnThenTestUtils.UnitBin::units).sum() >= risk.minUnits();
        List<LearnThenTestUtils.UnitBin> bins = enough ? marks : model.shippedUnits();
        OcrRiskThreshold next = thresholds.compute(bins, enough ? OcrRiskThreshold.MARKS : OcrRiskThreshold.SHIPPED,
            now);
        long id = store.insert(next, IsotonicErrorUtils.fit(bins));
        boolean changed = previous.map(last -> last.threshold().compareTo(next.threshold()) != 0
            || !last.guarantee().equals(next.guarantee())
            || last.epsilon().compareTo(next.epsilon()) != 0).orElse(true);
        if (changed) {
            Map<String, Object> details = new LinkedHashMap<>();
            previous.ifPresent(last -> details.put("from", last.threshold()));
            details.put("to", next.threshold());
            details.put("guarantee", next.guarantee());
            details.put("epsilon", next.epsilon());
            details.put("source", next.source());
            details.put("units", next.units());
            details.put("errors", next.errors());
            audit.record(AuditAction.OCR_THRESHOLD_COMPUTED, AuditEntityConstants.OCR_RISK_THRESHOLDS, null, id,
                details);
        }
        return new Outcome(next, changed);
    }

    private record Outcome(OcrRiskThreshold threshold, boolean changed) {
    }
}

package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.document.config.OcrProperties;
import ua.edu.chnu.awards.document.config.OcrRiskProperties;
import ua.edu.chnu.awards.document.dto.ErrorStep;
import ua.edu.chnu.awards.document.dto.OcrRiskBound;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;
import ua.edu.chnu.awards.document.dto.ThresholdInForce;

import lombok.RequiredArgsConstructor;

/**
 * The document check threshold in force (story 3.4.5): the latest stored run of the calibration job, or the
 * computation over the counts shipped with the field model before the first run; the fixed reading threshold while
 * the field model is off (AC-4.5).
 */
@Component
@RequiredArgsConstructor
public class RiskThresholds {

    private final RiskThresholdStore store;
    private final FieldModel model;
    private final OcrProperties properties;
    private final OcrRiskProperties risk;

    /**
     * The value a read field needs to count as a match.
     *
     * @return the chosen threshold on the calibrated probability, not found when no tested value passed; the reading
     *         threshold while the model is off
     */
    public ThresholdInForce inForce() {
        if (!model.active()) {
            return new ThresholdInForce(properties.threshold(), true);
        }
        OcrRiskThreshold current = current();
        return new ThresholdInForce(current.threshold(), current.found());
    }

    /**
     * The threshold with its guarantee, source and curve (AC-5.5).
     *
     * @return the latest stored threshold, or the one computed from the shipped counts when none is stored
     */
    public OcrRiskThreshold current() {
        return store.latest().orElseGet(() -> compute(model.shippedUnits(), OcrRiskThreshold.SHIPPED, null));
    }

    /**
     * The bound shown before a batch approval of matching awards (AC-5.5).
     *
     * @return the bound and whether it holds now
     */
    public OcrRiskBound bound() {
        OcrRiskThreshold current = current();
        boolean guaranteed = model.active() && current.found();
        return new OcrRiskBound(guaranteed, current.epsilon(), current.delta(), current.guarantee(),
            guaranteed ? current.matching() : null);
    }

    /**
     * The monotone estimate of document error that orders the review queue (story 9.7.20).
     *
     * @return the steps stored with the latest threshold, or fitted to the shipped counts when that run stored none;
     *         empty while the field model is off, since the check then does not use calibrated probabilities
     */
    public List<ErrorStep> errorSteps() {
        if (!model.active()) {
            return List.of();
        }
        return store.latestSteps().orElseGet(() -> IsotonicErrorUtils.fit(model.shippedUnits()));
    }

    /**
     * Chooses a threshold over calibration units with the configured guarantee (AC-5.1): the conditional walk over
     * reviewer marks of at least the configured size at its own epsilon (story 9.7.23), the joint fixed sequence
     * otherwise (story 9.7.21). The choice depends on the number of documents only, never on their errors.
     *
     * @param bins       the calibration documents by lowest field probability
     * @param source     {@link OcrRiskThreshold#MARKS} or {@link OcrRiskThreshold#SHIPPED}
     * @param computedAt when it is computed; null for a computation that is not stored
     * @return the threshold
     */
    OcrRiskThreshold compute(List<LearnThenTestUtils.UnitBin> bins, String source, Instant computedAt) {
        int units = bins.stream().mapToInt(LearnThenTestUtils.UnitBin::units).sum();
        boolean conditional = OcrRiskThreshold.MARKS.equals(source) && units >= risk.conditionalMinUnits();
        BigDecimal epsilon = conditional ? risk.conditionalEpsilon() : risk.epsilon();
        double delta = risk.delta().doubleValue();
        LearnThenTestUtils.Computation result = conditional
            ? LearnThenTestUtils.computeConditional(bins, epsilon.doubleValue(), delta)
            : LearnThenTestUtils.compute(bins, epsilon.doubleValue(), delta);
        BigDecimal threshold = result.found() ? result.threshold() : BigDecimal.ONE;
        return new OcrRiskThreshold(threshold, epsilon, risk.delta(),
            conditional ? OcrRiskThreshold.CONDITIONAL : OcrRiskThreshold.JOINT, source, result.units(),
            result.errors(), computedAt, result.curve());
    }
}

package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

import ua.edu.chnu.awards.common.StatisticsUtils;

/**
 * The calibration documents at or above the threshold in force and the share of them with a wrong field, with an
 * exact (Clopper-Pearson) upper confidence bound on that share (story 3.4.20).
 *
 * @param units      calibration documents at or above the threshold
 * @param wrong      of those, the documents with a wrong field
 * @param share      wrong divided by units, an estimate
 * @param upper      the one-sided upper bound on the share at the confidence level, rounded up
 * @param confidence the confidence level of the upper bound, 1 - delta
 */
public record OcrMatchingShare(int units, int wrong, BigDecimal share, BigDecimal upper, BigDecimal confidence) {

    private static final int SCALE = 4;

    /**
     * Computes the share and its upper bound.
     *
     * @param units the calibration documents at or above the threshold
     * @param wrong of those, the documents with a wrong field
     * @param delta the allowed probability that the bound does not hold
     * @return the share; null when no calibration document reaches the threshold
     */
    public static OcrMatchingShare of(int units, int wrong, BigDecimal delta) {
        if (units < 1) {
            return null;
        }
        BigDecimal confidence = BigDecimal.ONE.subtract(delta);
        BigDecimal share = BigDecimal.valueOf(wrong).divide(BigDecimal.valueOf(units), SCALE, RoundingMode.HALF_UP);
        BigDecimal upper = BigDecimal.valueOf(StatisticsUtils.clopperPearsonUpper(wrong, units,
            confidence.doubleValue())).setScale(SCALE, RoundingMode.CEILING);
        return new OcrMatchingShare(units, wrong, share, upper, confidence);
    }
}

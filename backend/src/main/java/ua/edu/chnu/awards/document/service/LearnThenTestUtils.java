package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import ua.edu.chnu.awards.common.StatisticsUtils;
import ua.edu.chnu.awards.document.dto.RiskCurvePoint;

/**
 * Chooses the document check threshold by Learn-then-Test with a fixed sequence (AC-5.1): the thresholds 0.99,
 * 0.98, ..., 0.50 are tested in that order against the hypothesis that the share of calibration documents at or
 * above the threshold with a wrong field exceeds epsilon, and the walk stops at the first one it cannot reject.
 * When 0.99 already fails, no threshold is chosen and no document passes.
 */
public final class LearnThenTestUtils {

    /** The first tested threshold, in hundredths. */
    static final int HIGHEST = 99;

    /** The last tested threshold, in hundredths. */
    static final int LOWEST = 50;

    private static final int SCALE = 2;

    private LearnThenTestUtils() {
    }

    /**
     * Walks the thresholds over the calibration units.
     *
     * @param bins    the calibration documents grouped by their lowest field probability, floored to hundredths
     * @param epsilon the bound on the share of checked documents that pass and have a wrong field
     * @param delta   the allowed probability that the bound does not hold
     * @return the chosen threshold (none when 0.99 already fails), the units, the errors at it and the tested curve
     */
    public static Computation compute(List<UnitBin> bins, double epsilon, double delta) {
        int units = bins.stream().mapToInt(UnitBin::units).sum();
        BigDecimal chosen = null;
        List<RiskCurvePoint> curve = new ArrayList<>();
        for (int hundredths = HIGHEST; hundredths >= LOWEST; hundredths--) {
            BigDecimal threshold = BigDecimal.valueOf(hundredths, SCALE);
            int errors = errorsAtOrAbove(bins, threshold);
            double pValue = StatisticsUtils.binomialCdf(errors, units, epsilon);
            curve.add(new RiskCurvePoint(threshold, unitsAtOrAbove(bins, threshold), errors, pValue));
            if (pValue > delta) {
                break;
            }
            chosen = threshold;
        }
        int errors = chosen == null ? 0 : errorsAtOrAbove(bins, chosen);
        return new Computation(chosen, units, errors, curve);
    }

    private static int unitsAtOrAbove(List<UnitBin> bins, BigDecimal threshold) {
        return bins.stream().filter(bin -> bin.lowest().compareTo(threshold) >= 0).mapToInt(UnitBin::units).sum();
    }

    private static int errorsAtOrAbove(List<UnitBin> bins, BigDecimal threshold) {
        return bins.stream().filter(bin -> bin.lowest().compareTo(threshold) >= 0).mapToInt(UnitBin::wrong).sum();
    }

    /**
     * Calibration documents sharing one lowest field probability.
     *
     * @param lowest the lowest field probability, floored to hundredths
     * @param units  the documents
     * @param wrong  of those, the documents with a wrong field
     */
    public record UnitBin(BigDecimal lowest, int units, int wrong) {
    }

    /**
     * The result of the walk.
     *
     * @param threshold the chosen threshold; null when no tested threshold passed, so no document passes
     * @param units     all calibration documents (n)
     * @param errors    documents at or above the threshold with a wrong field; 0 without a threshold
     * @param curve     every tested threshold, the failing one last
     */
    public record Computation(BigDecimal threshold, int units, int errors, List<RiskCurvePoint> curve) {

        /**
         * Keeps a copy of the curve.
         */
        public Computation {
            curve = List.copyOf(curve);
        }

        /**
         * Whether a threshold passed the test.
         *
         * @return false when 0.99 already failed: bulk approval stays off
         */
        public boolean found() {
            return threshold != null;
        }
    }
}

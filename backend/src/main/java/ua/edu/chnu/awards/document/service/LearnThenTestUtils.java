package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import ua.edu.chnu.awards.document.dto.RiskCurvePoint;

/**
 * Chooses the document check threshold by Learn-then-Test with a fixed sequence (AC-5.1): the thresholds 0.99,
 * 0.98, ..., 0.50 are tested in that order against the hypothesis that the share of calibration documents at or
 * above the threshold with a wrong field exceeds epsilon, and the walk stops at the first one it cannot reject.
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
     * @return the chosen threshold (1 when 0.99 already fails), the units, the errors at it and the tested curve
     */
    public static Computation compute(List<UnitBin> bins, double epsilon, double delta) {
        int units = bins.stream().mapToInt(UnitBin::units).sum();
        BigDecimal chosen = BigDecimal.ONE;
        List<RiskCurvePoint> curve = new ArrayList<>();
        for (int hundredths = HIGHEST; hundredths >= LOWEST; hundredths--) {
            BigDecimal threshold = BigDecimal.valueOf(hundredths, SCALE);
            int errors = errorsAtOrAbove(bins, threshold);
            double pValue = binomialCdf(units, epsilon, errors);
            curve.add(new RiskCurvePoint(threshold, unitsAtOrAbove(bins, threshold), errors, pValue));
            if (pValue > delta) {
                break;
            }
            chosen = threshold;
        }
        return new Computation(chosen, units, errorsAtOrAbove(bins, chosen), curve);
    }

    /**
     * The probability that a binomial variable with n trials and success probability p is at most k.
     *
     * @param n the trials
     * @param p the success probability
     * @param k the bound
     * @return P(Bin(n, p) at most k), 1 when k is at least n
     */
    static double binomialCdf(int n, double p, int k) {
        if (k >= n) {
            return 1;
        }
        double odds = Math.log(p) - Math.log1p(-p);
        double logTerm = n * Math.log1p(-p);
        double sum = Math.exp(logTerm);
        for (int i = 0; i < k; i++) {
            logTerm += Math.log((double) (n - i) / (i + 1)) + odds;
            sum += Math.exp(logTerm);
        }
        return Math.min(1, sum);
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
     * @param threshold the chosen threshold
     * @param units     all calibration documents (n)
     * @param errors    documents at or above the threshold with a wrong field
     * @param curve     every tested threshold, the failing one last
     */
    public record Computation(BigDecimal threshold, int units, int errors, List<RiskCurvePoint> curve) {

        /**
         * Keeps a copy of the curve.
         */
        public Computation {
            curve = List.copyOf(curve);
        }
    }
}

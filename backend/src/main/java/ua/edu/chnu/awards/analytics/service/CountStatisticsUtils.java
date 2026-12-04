package ua.edu.chnu.awards.analytics.service;

import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * Distribution functions of the count models behind the analytics highlights: the exact conditional test of two
 * periods, Poisson and negative-binomial funnel tails, the regularized lower incomplete gamma function of the
 * gamma-Poisson posterior and the Benjamini-Hochberg step-up procedure.
 */
final class CountStatisticsUtils {

    private static final double[] LANCZOS = {0.999_999_999_999_809_93, 676.520_368_121_885_1,
        -1_259.139_216_722_402_8, 771.323_428_777_653_13, -176.615_029_162_140_59, 12.507_343_278_686_905,
        -0.138_571_095_265_720_12, 9.984_369_578_019_571_6e-6, 1.505_632_735_149_311_6e-7};
    private static final double LANCZOS_SHIFT = 7.5;
    private static final double HALF_LOG_TWO_PI = 0.5 * Math.log(2 * Math.PI);
    private static final double HALF = 0.5;
    private static final double EPSILON = 1e-15;
    private static final double TINY = 1e-300;
    private static final int MAX_ITERATIONS = 100_000;

    private CountStatisticsUtils() {
    }

    /**
     * The natural logarithm of the gamma function (Lanczos approximation).
     *
     * @param x a positive argument
     * @return ln Gamma(x)
     */
    static double logGamma(double x) {
        double shifted = x - 1;
        double series = LANCZOS[0];
        for (int i = 1; i < LANCZOS.length; i++) {
            series += LANCZOS[i] / (shifted + i);
        }
        double base = shifted + LANCZOS_SHIFT;
        return HALF_LOG_TWO_PI + (shifted + HALF) * Math.log(base) - base + Math.log(series);
    }

    /**
     * The probability that a binomial variable is at most k.
     *
     * @param k           the bound
     * @param n           the trials
     * @param probability the success probability, strictly between 0 and 1
     * @return P(Bin(n, probability) at most k)
     */
    static double binomialCdf(long k, long n, double probability) {
        if (k < 0) {
            return 0;
        }
        if (k >= n) {
            return 1;
        }
        double logN = logGamma(n + 1.0);
        double logP = Math.log(probability);
        double logQ = Math.log1p(-probability);
        double sum = 0;
        for (long i = 0; i <= k; i++) {
            sum += Math.exp(logN - logGamma(i + 1.0) - logGamma(n - i + 1.0) + i * logP + (n - i) * logQ);
        }
        return Math.min(1, sum);
    }

    /**
     * The direction of a change between two periods: the rate and the raw count must agree, so a rate that rose
     * over a shorter running period while the count fell names no direction.
     *
     * @param current  the count of the current period
     * @param previous the count of the previous period
     * @param share    the current period's share of the time of both periods
     * @return 1 for a rise, -1 for a fall, 0 when rate and count disagree
     */
    static int direction(long current, long previous, double share) {
        boolean rateUp = current > share * (current + previous);
        if (rateUp && current > previous) {
            return 1;
        }
        return !rateUp && current < previous ? -1 : 0;
    }

    /**
     * The two-sided p-value of the exact conditional test that two periods have the same rate: given the total, the
     * current count is binomial with the current period's share of the time of both.
     *
     * @param current  the count of the current period
     * @param previous the count of the previous period
     * @param share    the current period's share of the time of both periods, 1/2 for equal periods
     * @return min(1, 2 min(P(X at most current), P(X at least current))), 1 without counts or without time
     */
    static double periodsPValue(long current, long previous, double share) {
        long total = current + previous;
        if (total == 0 || share <= 0 || share >= 1) {
            return 1;
        }
        double lower = binomialCdf(current, total, share);
        double upper = binomialCdf(previous, total, 1 - share);
        return Math.min(1, 2 * Math.min(lower, upper));
    }

    /**
     * The probability that a count with the given mean and dispersion reaches x: Poisson for a dispersion of at most
     * 1, otherwise negative binomial with variance dispersion times mean.
     *
     * @param x          the observed count
     * @param mean       the expected count
     * @param dispersion the variance-to-mean ratio
     * @return P(X at least x)
     */
    static double upperTail(long x, double mean, double dispersion) {
        if (x <= 0) {
            return 1;
        }
        if (mean <= 0) {
            return 0;
        }
        double below = 0;
        if (dispersion <= 1) {
            double logMean = Math.log(mean);
            for (long k = 0; k < x; k++) {
                below += Math.exp(k * logMean - mean - logGamma(k + 1.0));
            }
        } else {
            double size = mean / (dispersion - 1);
            double logSuccess = -Math.log(dispersion);
            double logFailure = Math.log1p(-1 / dispersion);
            double logSizeGamma = logGamma(size);
            for (long k = 0; k < x; k++) {
                below += Math.exp(logGamma(k + size) - logSizeGamma - logGamma(k + 1.0) + size * logSuccess
                    + k * logFailure);
            }
        }
        return Math.max(0, 1 - below);
    }

    /**
     * The regularized lower incomplete gamma function, by its series below shape + 1 and by the continued fraction
     * of the upper function above.
     *
     * @param shape a positive shape
     * @param x     the argument
     * @return P(shape, x), the gamma(shape, 1) distribution function at x
     */
    static double regularizedGammaP(double shape, double x) {
        if (x <= 0) {
            return 0;
        }
        double logPrefix = -x + shape * Math.log(x) - logGamma(shape);
        if (x < shape + 1) {
            double term = 1 / shape;
            double sum = term;
            double denominator = shape;
            for (int i = 0; i < MAX_ITERATIONS && Math.abs(term) > Math.abs(sum) * EPSILON; i++) {
                denominator++;
                term *= x / denominator;
                sum += term;
            }
            return Math.min(1, sum * Math.exp(logPrefix));
        }
        double b = x + 1 - shape;
        double c = 1 / TINY;
        double d = 1 / b;
        double fraction = d;
        for (int i = 1; i < MAX_ITERATIONS; i++) {
            double a = -i * (i - shape);
            b += 2;
            d = nonZero(a * d + b);
            c = nonZero(b + a / c);
            d = 1 / d;
            double step = d * c;
            fraction *= step;
            if (Math.abs(step - 1) < EPSILON) {
                break;
            }
        }
        return Math.max(0, 1 - Math.exp(logPrefix) * fraction);
    }

    /**
     * The Benjamini-Hochberg step-up procedure: every hypothesis whose p-value is at most the largest p(i) with
     * p(i) at most i q / m is rejected.
     *
     * @param pValues the p-values
     * @param rate    the false discovery rate q
     * @return per p-value, whether its hypothesis is rejected
     */
    static boolean[] benjaminiHochberg(double[] pValues, double rate) {
        int count = pValues.length;
        int[] order = IntStream.range(0, count).boxed()
            .sorted(Comparator.comparingDouble(index -> pValues[index])).mapToInt(Integer::intValue).toArray();
        double threshold = -1;
        for (int rank = 1; rank <= count; rank++) {
            double p = pValues[order[rank - 1]];
            if (p <= rank * rate / count) {
                threshold = p;
            }
        }
        boolean[] rejected = new boolean[count];
        for (int i = 0; i < count; i++) {
            rejected[i] = pValues[i] <= threshold;
        }
        return rejected;
    }

    private static double nonZero(double value) {
        return Math.abs(value) < TINY ? TINY : value;
    }
}

package ua.edu.chnu.awards.analytics.service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.IntStream;

import ua.edu.chnu.awards.common.StatisticsUtils;

/**
 * Distribution functions of the count models behind the analytics highlights: the exact conditional test of two
 * periods and its beta-binomial variant for overdispersed units with the chi-square test choosing between them,
 * Poisson and negative-binomial funnel tails, the regularized lower incomplete gamma function of the gamma-Poisson
 * posterior and the Benjamini-Hochberg step-up procedure.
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
    private static final double DISPERSION_LEVEL = 0.05;
    private static final double MIN_CORRELATION = 1e-6;
    private static final double MAX_CORRELATION = 0.999;

    private CountStatisticsUtils() {
    }

    /**
     * The natural logarithm of the gamma function (Lanczos approximation).
     *
     * @param x a positive argument
     * @return ln Gamma(x)
     */
    static double logGamma(double x) {
        if (x <= 0) {
            throw new IllegalArgumentException("logGamma needs a positive argument: " + x);
        }
        if (x < HALF) {
            return logGamma(x + 1) - Math.log(x);
        }
        double shifted = x - 1;
        double series = LANCZOS[0];
        for (int i = 1; i < LANCZOS.length; i++) {
            series += LANCZOS[i] / (shifted + i);
        }
        double base = shifted + LANCZOS_SHIFT;
        return HALF_LOG_TWO_PI + (shifted + HALF) * Math.log(base) - base + Math.log(series);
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
        double lower = StatisticsUtils.binomialCdf(current, total, share);
        double upper = StatisticsUtils.binomialCdf(previous, total, 1 - share);
        return Math.min(1, 2 * Math.min(lower, upper));
    }

    /**
     * The two-sided p-values of the two periods of every unit of a level. A chi-square test of the binomial variance
     * over the units with counts decides the model: at a p-value below 0.05 the current count of each unit is
     * beta-binomial BB(n, 2a share, 2a (1 - share)) with a = (1 - rho) / (2 rho) and the intra-class correlation rho
     * estimated by moments; otherwise, or when the estimate is below 1e-6 (where both tests agree), the exact
     * conditional binomial test stays.
     *
     * @param current  the counts of the current period, one per unit
     * @param previous the counts of the previous period, one per unit
     * @param share    the current period's share of the time of both periods
     * @return the p-values, one per unit
     */
    static double[] periodsPValues(long[] current, long[] previous, double share) {
        int units = current.length;
        double[] pValues = new double[units];
        if (share <= 0 || share >= 1) {
            Arrays.fill(pValues, 1);
            return pValues;
        }
        double rho = overdispersed(current, previous, share) ? intraclassCorrelation(current, previous, share) : 0;
        double size = (1 - rho) / (2 * rho);
        for (int i = 0; i < units; i++) {
            pValues[i] = rho >= MIN_CORRELATION
                ? betaBinomialPValue(current[i], current[i] + previous[i], 2 * size * share, 2 * size * (1 - share))
                : periodsPValue(current[i], previous[i], share);
        }
        return pValues;
    }

    /**
     * The moment estimate of the intra-class correlation of the current counts given the totals: the excess of the
     * squared deviations from n share over their binomial expectation, scaled by the sum of n (n - 1) share
     * (1 - share), within [0, 0.999].
     *
     * @param current  the counts of the current period, one per unit
     * @param previous the counts of the previous period, one per unit
     * @param share    the current period's share of the time of both periods, strictly between 0 and 1
     * @return the estimate, 0 when no unit has two counts
     */
    static double intraclassCorrelation(long[] current, long[] previous, double share) {
        double variance = share * (1 - share);
        double excess = 0;
        double scale = 0;
        for (int i = 0; i < current.length; i++) {
            double total = current[i] + previous[i];
            double deviation = current[i] - total * share;
            excess += deviation * deviation - total * variance;
            scale += total * (total - 1) * variance;
        }
        return scale > 0 ? Math.clamp(excess / scale, 0, MAX_CORRELATION) : 0;
    }

    /**
     * The two-sided p-value of a beta-binomial count: min(1, 2 min(P(X at most x), P(X at least x))).
     *
     * @param x     the observed count
     * @param total the number of trials n
     * @param alpha the first beta shape
     * @param beta  the second beta shape
     * @return the p-value, 1 without trials
     */
    static double betaBinomialPValue(long x, long total, double alpha, double beta) {
        if (total == 0) {
            return 1;
        }
        double logNorm = logGamma(alpha + beta) - logGamma(alpha) - logGamma(beta) + logGamma(total + 1.0)
            - logGamma(total + alpha + beta);
        double lower = 0;
        double upper = 0;
        for (long k = 0; k <= total; k++) {
            double mass = Math.exp(logNorm + logGamma(k + alpha) + logGamma(total - k + beta) - logGamma(k + 1.0)
                - logGamma(total - k + 1.0));
            if (k <= x) {
                lower += mass;
            }
            if (k >= x) {
                upper += mass;
            }
        }
        return Math.min(1, 2 * Math.min(lower, upper));
    }

    /**
     * The upper tail of the chi-square distribution.
     *
     * @param statistic the observed statistic
     * @param freedom   the degrees of freedom
     * @return P(chi-square at least statistic)
     */
    static double chiSquareUpperTail(double statistic, int freedom) {
        return statistic <= 0 ? 1 : 1 - regularizedGammaP(freedom * HALF, statistic * HALF);
    }

    private static boolean overdispersed(long[] current, long[] previous, double share) {
        double statistic = 0;
        int freedom = 0;
        for (int i = 0; i < current.length; i++) {
            long total = current[i] + previous[i];
            if (total > 0) {
                double deviation = current[i] - total * share;
                statistic += deviation * deviation / (total * share * (1 - share));
                freedom++;
            }
        }
        return freedom > 0 && chiSquareUpperTail(statistic, freedom) < DISPERSION_LEVEL;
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

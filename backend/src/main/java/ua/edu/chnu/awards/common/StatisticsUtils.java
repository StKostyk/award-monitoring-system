package ua.edu.chnu.awards.common;

/**
 * Distribution functions shared by the analytics tests and the document check threshold.
 */
public final class StatisticsUtils {

    private static final int BISECTION_STEPS = 60;

    private StatisticsUtils() {
    }

    /**
     * The probability that a binomial variable is at most k, summed term by term in log space.
     *
     * @param k           the bound
     * @param n           the trials
     * @param probability the success probability, strictly between 0 and 1
     * @return P(Bin(n, probability) at most k): 0 when k is negative, 1 when k is at least n
     */
    public static double binomialCdf(long k, long n, double probability) {
        if (k < 0) {
            return 0;
        }
        if (k >= n) {
            return 1;
        }
        double odds = Math.log(probability) - Math.log1p(-probability);
        double logTerm = n * Math.log1p(-probability);
        double sum = Math.exp(logTerm);
        for (long i = 0; i < k; i++) {
            logTerm += Math.log((double) (n - i) / (i + 1)) + odds;
            sum += Math.exp(logTerm);
        }
        return Math.min(1, sum);
    }

    /**
     * The exact (Clopper-Pearson) one-sided upper confidence bound on a binomial proportion: the largest p for which
     * observing at most k successes in n trials still has probability at least 1 - confidence.
     *
     * @param k          the observed successes, from 0 to n
     * @param n          the trials, at least 1
     * @param confidence the confidence level, strictly between 0 and 1
     * @return the upper bound; 1 when k equals n
     */
    public static double clopperPearsonUpper(long k, long n, double confidence) {
        if (n < 1 || k < 0 || k > n) {
            throw new IllegalArgumentException("Clopper-Pearson needs 0 <= k <= n and n >= 1");
        }
        if (k == n) {
            return 1;
        }
        double tail = 1 - confidence;
        double low = 0;
        double high = 1;
        for (int i = 0; i < BISECTION_STEPS; i++) {
            double middle = (low + high) / 2;
            if (binomialCdf(k, n, middle) > tail) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }
}

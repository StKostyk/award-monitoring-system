package ua.edu.chnu.awards.common;

/**
 * Distribution functions shared by the analytics tests and the document check threshold.
 */
public final class StatisticsUtils {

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
}

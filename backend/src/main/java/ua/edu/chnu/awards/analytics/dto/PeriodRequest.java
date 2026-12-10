package ua.edu.chnu.awards.analytics.dto;

/**
 * The years an analytics request asks for: the period and, optionally, the years it is compared with.
 *
 * @param from        first calendar year, or null for the default
 * @param to          last calendar year, or null for the current year
 * @param compareFrom first compared year, or null for the previous period of the same length
 * @param compareTo   last compared year, or null for the previous period of the same length
 */
public record PeriodRequest(Integer from, Integer to, Integer compareFrom, Integer compareTo) {

    /**
     * A request compared with the previous period of the same length.
     *
     * @param from first calendar year, or null
     * @param to   last calendar year, or null
     * @return the request
     */
    public static PeriodRequest of(Integer from, Integer to) {
        return new PeriodRequest(from, to, null, null);
    }
}

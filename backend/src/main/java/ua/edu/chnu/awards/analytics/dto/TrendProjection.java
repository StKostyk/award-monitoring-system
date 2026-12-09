package ua.edu.chnu.awards.analytics.dto;

import java.math.BigDecimal;

import ua.edu.chnu.awards.award.dto.YearRange;

/**
 * The forecast of the yearly total for the year after the complete years of a period, by the model with the smallest
 * rolling-origin one-step error, with a 90 % interval.
 *
 * @param status   whether there were enough complete years
 * @param basis    the complete years; null with too few
 * @param slope    awards per year of the chosen model, one decimal (0 for the mean); null with too few
 * @param year     the year after the basis; null with too few
 * @param estimate the forecast, rounded, never below the count approved in a running year so far (else 0); null
 *                 with too few
 * @param model    the chosen model; null with too few
 * @param lower    the lower end of the 90 % interval, rounded, never below that count; null with too few
 * @param upper    the upper end of the 90 % interval, rounded, never below that count plus 1.645 times its square
 *                 root; null with too few
 */
public record TrendProjection(Status status, YearRange basis, BigDecimal slope, Integer year, Long estimate,
                              Model model, Long lower, Long upper) {

    /** The projection of a period with too few complete years. */
    public static final TrendProjection TOO_FEW_YEARS = new TrendProjection(Status.TOO_FEW_YEARS, null, null, null,
        null, null, null, null);

    /**
     * Whether the forecast could be made.
     */
    public enum Status {
        /** At least 4 complete years. */
        PROJECTED,
        /** Fewer than 4 complete years. */
        TOO_FEW_YEARS
    }

    /**
     * The forecast models compared by rolling origin, simplest first, which also breaks ties.
     */
    public enum Model {
        /** The mean of the years. */
        MEAN,
        /** The last year plus the average change per year. */
        DRIFT,
        /** The least-squares line. */
        LINEAR
    }
}

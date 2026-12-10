package ua.edu.chnu.awards.analytics.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import ua.edu.chnu.awards.analytics.dto.TrendProjection;
import ua.edu.chnu.awards.analytics.dto.UnitYearCount;
import ua.edu.chnu.awards.award.dto.YearRange;

/**
 * The forecast of the year after the complete years of a period: the mean, drift and least-squares models are
 * compared by their one-step errors with a rolling origin, the one with the smallest mean absolute error is
 * extended by one year. The 90 % interval is the union of the forecast plus or minus 1.645 times the larger of the
 * root mean square of those errors and the Poisson standard deviation of the forecast, and of the least-squares
 * prediction interval, which stays valid under a linear trend the model choice missed. When the period includes the
 * running forecast year, the forecast and the lower end are never below the count approved in it so far and the
 * upper end never below that count plus 1.645 times its square root; otherwise both are clamped at 0. The model and
 * slope describe the model before that floor.
 */
final class ProjectionHelper {

    /** The fewest complete years a forecast is made from. */
    static final int MIN_COMPLETE_YEARS = 4;
    /** The standard normal quantile of a two-sided 90 % interval. */
    static final double INTERVAL_Z = 1.645;

    private static final double[] STUDENT_95 = {6.314, 2.920, 2.353, 2.132, 2.015, 1.943, 1.895, 1.860, 1.833, 1.812,
        1.796, 1.782, 1.771, 1.761, 1.753, 1.746, 1.740, 1.734, 1.729, 1.725, 1.721, 1.717, 1.714, 1.711, 1.708,
        1.706, 1.703, 1.701, 1.699, 1.697};
    private static final double CORNISH_FISHER = 4;
    private static final int FIRST_ORIGIN = 2;
    private static final double TIE = 1e-9;

    private ProjectionHelper() {
    }

    /**
     * The projection of a period.
     *
     * @param byYear      every year of the period in order
     * @param currentYear the current calendar year, whose count is partial
     * @return the forecast from the years before the current one, or {@link TrendProjection#TOO_FEW_YEARS}
     */
    static TrendProjection of(List<UnitYearCount> byYear, int currentYear) {
        List<UnitYearCount> complete = byYear.stream().filter(year -> year.year() < currentYear).toList();
        if (complete.size() < MIN_COMPLETE_YEARS) {
            return TrendProjection.TOO_FEW_YEARS;
        }
        double[] totals = complete.stream().mapToDouble(UnitYearCount::total).toArray();
        TrendProjection.Model best = TrendProjection.Model.MEAN;
        double bestError = Double.MAX_VALUE;
        double bestRootMeanSquare = 0;
        for (TrendProjection.Model model : TrendProjection.Model.values()) {
            double absolute = 0;
            double squares = 0;
            for (int origin = FIRST_ORIGIN; origin < totals.length; origin++) {
                double error = totals[origin] - forecast(model, totals, origin);
                absolute += Math.abs(error);
                squares += error * error;
            }
            int steps = totals.length - FIRST_ORIGIN;
            if (absolute / steps < bestError - TIE) {
                best = model;
                bestError = absolute / steps;
                bestRootMeanSquare = Math.sqrt(squares / steps);
            }
        }
        double point = forecast(best, totals, totals.length);
        double spread = INTERVAL_Z * Math.max(bestRootMeanSquare, Math.sqrt(Math.max(0, point)));
        double line = forecast(TrendProjection.Model.LINEAR, totals, totals.length);
        double lineSpread = leastSquaresHalfWidth(totals);
        int first = complete.getFirst().year();
        int last = complete.getLast().year();
        long soFar = byYear.stream().filter(year -> year.year() == last + 1).mapToLong(UnitYearCount::total)
            .findFirst().orElse(0);
        return new TrendProjection(TrendProjection.Status.PROJECTED, new YearRange(first, last),
            BigDecimal.valueOf(slope(best, totals, totals.length)).setScale(1, RoundingMode.HALF_UP), last + 1,
            clamped(point, soFar), best, clamped(Math.min(point - spread, line - lineSpread), soFar),
            clamped(Math.max(point + spread, line + lineSpread), soFar + INTERVAL_Z * Math.sqrt(soFar)));
    }

    /**
     * The half-width of the 90 % least-squares prediction interval for the year after the series:
     * t(0.95; n - 2) s sqrt(1 + 1/n + (n - mean index)^2 / sum of squared index deviations).
     *
     * @param totals the yearly totals, at least 3
     * @return the half-width
     */
    static double leastSquaresHalfWidth(double... totals) {
        int years = totals.length;
        double meanIndex = (years - 1) / 2.0;
        double slope = leastSquaresSlope(totals, years);
        double meanTotal = mean(totals, years);
        double residuals = 0;
        double deviations = 0;
        for (int i = 0; i < years; i++) {
            double residual = totals[i] - meanTotal - slope * (i - meanIndex);
            residuals += residual * residual;
            deviations += (i - meanIndex) * (i - meanIndex);
        }
        double scale = Math.sqrt(residuals / (years - 2));
        return studentQuantile(years - 2) * scale
            * Math.sqrt(1 + 1.0 / years + (years - meanIndex) * (years - meanIndex) / deviations);
    }

    /**
     * The 0.95 quantile of Student's t distribution: tabulated up to 30 degrees of freedom, beyond that the normal
     * quantile with its first Cornish-Fisher correction.
     *
     * @param degrees the degrees of freedom, at least 1
     * @return t(0.95; degrees)
     */
    static double studentQuantile(int degrees) {
        if (degrees <= STUDENT_95.length) {
            return STUDENT_95[degrees - 1];
        }
        return INTERVAL_Z + (INTERVAL_Z * INTERVAL_Z * INTERVAL_Z + INTERVAL_Z) / (CORNISH_FISHER * degrees);
    }

    private static double forecast(TrendProjection.Model model, double[] totals, int years) {
        return switch (model) {
            case MEAN -> mean(totals, years);
            case DRIFT -> totals[years - 1] + slope(model, totals, years);
            case LINEAR -> mean(totals, years) + slope(model, totals, years) * (years - (years - 1) / 2.0);
        };
    }

    private static double slope(TrendProjection.Model model, double[] totals, int years) {
        return switch (model) {
            case MEAN -> 0;
            case DRIFT -> (totals[years - 1] - totals[0]) / (years - 1);
            case LINEAR -> leastSquaresSlope(totals, years);
        };
    }

    private static double leastSquaresSlope(double[] totals, int years) {
        double meanIndex = (years - 1) / 2.0;
        double meanTotal = mean(totals, years);
        double covariance = 0;
        double variance = 0;
        for (int i = 0; i < years; i++) {
            covariance += (i - meanIndex) * (totals[i] - meanTotal);
            variance += (i - meanIndex) * (i - meanIndex);
        }
        return covariance / variance;
    }

    private static double mean(double[] totals, int years) {
        double sum = 0;
        for (int i = 0; i < years; i++) {
            sum += totals[i];
        }
        return sum / years;
    }

    private static long clamped(double value, double floor) {
        return Math.round(Math.max(floor, value));
    }
}

package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The document check threshold in force with its error guarantee (story 3.4.5, AC-5.5).
 *
 * @param threshold  the lowest field probability an award needs for {@code MATCHES}; 1 stands for no threshold
 *                   when no tested value passed, and then no award matches
 * @param epsilon    the bound on the share of checked awards that are {@code MATCHES} and have a wrong field
 *                   ({@code JOINT}), or on the share of wrong ones among the {@code MATCHES} awards
 *                   ({@code CONDITIONAL})
 * @param delta      the allowed probability that the bound does not hold
 * @param guarantee  which share epsilon bounds: {@code JOINT} or {@code CONDITIONAL} (story 9.7.21)
 * @param source     where the calibration documents came from: {@code MARKS} or {@code SHIPPED}
 * @param units      the calibration documents
 * @param errors     the documents at or above the threshold with a wrong field, an estimate and not a bound
 * @param computedAt when the job computed it; null while the shipped counts apply without a stored run
 * @param curve      every tested threshold, the failing one last
 */
public record OcrRiskThreshold(BigDecimal threshold, BigDecimal epsilon, BigDecimal delta, String guarantee,
                               String source,
                               int units, int errors, Instant computedAt, List<RiskCurvePoint> curve) {

    /** Calibration documents from reviewer marks. */
    public static final String MARKS = "MARKS";

    /** Calibration counts shipped with the field model. */
    public static final String SHIPPED = "SHIPPED";

    /** Epsilon bounds the share of checked awards that are {@code MATCHES} and wrong. */
    public static final String JOINT = "JOINT";

    /** Epsilon bounds the share of wrong awards among the {@code MATCHES} ones. */
    public static final String CONDITIONAL = "CONDITIONAL";

    /**
     * Keeps a copy of the curve.
     */
    public OcrRiskThreshold {
        curve = List.copyOf(curve);
    }

    /**
     * Whether a tested threshold passed; the walk tests 0.99 at most, so 1 means none did.
     *
     * @return true when the threshold is below 1
     */
    public boolean found() {
        return threshold.compareTo(BigDecimal.ONE) < 0;
    }

    /**
     * The share of wrong documents among the calibration documents at or above the threshold, with its exact upper
     * bound at confidence 1 - delta (story 3.4.20).
     *
     * @return the share; null without a threshold or when no calibration document reaches it
     */
    @JsonProperty("matching")
    public OcrMatchingShare matching() {
        if (!found()) {
            return null;
        }
        return curve.stream()
            .filter(point -> point.threshold().compareTo(threshold) == 0)
            .findFirst()
            .map(point -> OcrMatchingShare.of(point.units(), point.errors(), delta))
            .orElse(null);
    }
}

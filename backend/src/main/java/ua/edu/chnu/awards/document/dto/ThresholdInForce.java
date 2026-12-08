package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;

/**
 * The document check threshold in force for judging read fields.
 *
 * @param value the threshold shown next to a field; 1 when no tested threshold passed
 * @param found false when no tested threshold passed the risk test: then no value reaches it, not even 1, and no
 *              award matches for bulk approval until the next calculation finds one
 */
public record ThresholdInForce(BigDecimal value, boolean found) {

    /**
     * Whether a probability (confidence while the field model is off) reaches the threshold.
     *
     * @param probability the lowest field probability or a field's probability
     * @return true when a threshold was found and the probability is at or above it
     */
    public boolean passes(BigDecimal probability) {
        return found && probability.compareTo(value) >= 0;
    }

    /**
     * The value a probability must reach.
     *
     * @return the threshold; null when none was found, so no value reaches it
     */
    public BigDecimal atLeast() {
        return found ? value : null;
    }
}

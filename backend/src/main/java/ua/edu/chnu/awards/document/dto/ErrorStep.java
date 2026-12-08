package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * One step of the monotone estimate of document error over the lowest field probability (story 9.7.20): the
 * calibration documents from {@code from} up to the next step share one estimated error.
 *
 * @param from  the lowest field probability where the step starts
 * @param units the calibration documents of the step
 * @param wrong of those, the documents with a wrong field
 */
public record ErrorStep(BigDecimal from, int units, int wrong) {

    /**
     * The estimated share of documents with a wrong field in this step.
     *
     * @return wrong divided by units
     */
    @JsonIgnore
    public double error() {
        return (double) wrong / units;
    }
}

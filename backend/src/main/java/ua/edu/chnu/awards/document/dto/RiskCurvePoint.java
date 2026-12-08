package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;

/**
 * One tested threshold of the Learn-then-Test walk (story 3.4.5).
 *
 * @param threshold the tested lowest field probability
 * @param units     calibration documents at or above it
 * @param errors    of those, the documents with a wrong field
 * @param pValue    the binomial p-value of the hypothesis that the joint (or, under the conditional guarantee, the
 *                  conditional) risk exceeds epsilon
 */
public record RiskCurvePoint(BigDecimal threshold, int units, int errors, double pValue) {
}

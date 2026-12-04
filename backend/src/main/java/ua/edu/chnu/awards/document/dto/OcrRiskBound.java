package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;

/**
 * The error bound a reviewer sees before a batch approval of awards that match their documents (AC-5.5).
 *
 * @param guaranteed true when the field model is on and a threshold below 1 is in force, so the bound holds
 * @param epsilon    the bound on the share of checked awards that are {@code MATCHES} and have a wrong field
 * @param delta      the allowed probability that the bound does not hold
 */
public record OcrRiskBound(boolean guaranteed, BigDecimal epsilon, BigDecimal delta) {
}

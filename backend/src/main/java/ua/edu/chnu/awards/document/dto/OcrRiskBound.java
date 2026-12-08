package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;

/**
 * The error bound a reviewer sees before a batch approval of awards that match their documents (AC-5.5).
 *
 * @param guaranteed true when the field model is on and a threshold below 1 is in force, so the bound holds
 * @param epsilon    the bound on the share of checked awards that are {@code MATCHES} and have a wrong field
 * @param delta      the allowed probability that the bound does not hold
 * @param guarantee  {@code JOINT}, or {@code CONDITIONAL} when epsilon bounds the share of wrong awards among the
 *                   matching ones (story 9.7.21)
 * @param matching   the share of wrong documents among the matching calibration documents with its exact upper
 *                   bound (story 3.4.20); null while the bound does not hold or no calibration document matches
 */
public record OcrRiskBound(boolean guaranteed, BigDecimal epsilon, BigDecimal delta, String guarantee,
                           OcrMatchingShare matching) {
}

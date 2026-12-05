package ua.edu.chnu.awards.award.dto;

import java.math.BigDecimal;

/**
 * One fit of the duplicate model (story 3.4.6, AC-6.3).
 *
 * @param source        {@code EM} when fitted on the candidate pairs of the database, {@code SHIPPED} otherwise
 * @param pairs         the candidate pairs the parameters were fitted on
 * @param matchShare    the weight of the duplicate class
 * @param parameters    the parameters
 * @param iterations    the EM iterations, 0 for shipped parameters
 * @param logLikelihood the final log-likelihood, null for shipped parameters
 */
public record DuplicateFit(String source, long pairs, BigDecimal matchShare, DuplicateParameters parameters,
                           int iterations, Double logLikelihood) {

    /**
     * Fitted on the candidate pairs of the database.
     */
    public static final String EM = "EM";

    /**
     * The parameters of {@code duplicate-model.json}.
     */
    public static final String SHIPPED = "SHIPPED";
}

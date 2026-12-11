package ua.edu.chnu.awards.document.config;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The error guarantee of the document check threshold (story 3.4.5, AC-5.1, AC-5.3).
 *
 * @param epsilon    the bound on the share of checked awards that are {@code MATCHES} and have a wrong field
 * @param delta      the allowed probability that the bound does not hold
 * @param minUnits   the reviewer-marked documents needed before they replace the shipped counts
 * @param windowDays the days of reviewer marks used
 * @param auditShare the probability that an uploaded document joins the audit sample (story 3.4.18)
 * @param conditionalMinUnits the reviewer-marked documents from which epsilon bounds the share of wrong documents
 *                   among the {@code MATCHES} ones instead of the joint share (story 9.7.21)
 * @param conditionalEpsilon the bound on the share of wrong documents among the {@code MATCHES} ones under the
 *                   conditional guarantee (story 9.7.23)
 */
@ConfigurationProperties(prefix = "app.ocr.risk")
public record OcrRiskProperties(@DefaultValue("0.02") BigDecimal epsilon,
                                @DefaultValue("0.10") BigDecimal delta,
                                @DefaultValue("200") int minUnits,
                                @DefaultValue("365") int windowDays,
                                @DefaultValue("0.10") double auditShare,
                                @DefaultValue("3000") int conditionalMinUnits,
                                @DefaultValue("0.05") BigDecimal conditionalEpsilon) {
}

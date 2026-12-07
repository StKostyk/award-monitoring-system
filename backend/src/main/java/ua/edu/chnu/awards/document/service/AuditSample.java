package ua.edu.chnu.awards.document.service;

import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.DoubleSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.document.config.OcrRiskProperties;
import ua.edu.chnu.awards.document.entity.DocumentType;

/**
 * Draws whether an uploaded document joins the random audit sample (story 3.4.18, AC-1). The draw happens at upload,
 * before any reading, so membership is independent of the field probabilities; documents in the sample are reviewed
 * one by one and only their marks calibrate the document check threshold.
 */
@Component
public final class AuditSample {

    private static final Set<DocumentType> CERTIFICATES = EnumSet.of(DocumentType.CERTIFICATE, DocumentType.DIPLOMA);

    private final double share;
    private final DoubleSupplier draws;

    /**
     * The sample with the configured share and a secure random source.
     *
     * @param risk the threshold settings with the audit share
     */
    @Autowired
    public AuditSample(OcrRiskProperties risk) {
        this(risk.auditShare(), new SecureRandom()::nextDouble);
    }

    /**
     * The sample with a given share and source of uniform draws in [0, 1).
     *
     * @param share the probability of joining, from 0 to 1
     * @param draws the uniform draws
     */
    public AuditSample(double share, DoubleSupplier draws) {
        if (!(share >= 0 && share <= 1)) {
            throw new IllegalArgumentException("The audit share must lie between 0 and 1, was " + share);
        }
        this.share = share;
        this.draws = draws;
    }

    /**
     * Draws one document; only certificates and diplomas are read and compared, so only they can join.
     *
     * @param type the document type
     * @return true when it joins the audit sample
     */
    public boolean draw(DocumentType type) {
        return CERTIFICATES.contains(type) && draws.getAsDouble() < share;
    }
}

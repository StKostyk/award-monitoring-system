package ua.edu.chnu.awards.document.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.DoubleSupplier;

import org.springframework.context.ApplicationEventPublisher;

import ua.edu.chnu.awards.document.config.OcrProperties;
import ua.edu.chnu.awards.document.config.OcrRiskProperties;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;

/**
 * OCR settings for unit tests.
 */
public final class OcrPropertiesHelper {

    /** The attempts before a document is marked failed. */
    public static final int MAX_ATTEMPTS = 3;

    /** The longest recognised text kept. */
    public static final int MAX_TEXT_LENGTH = 20_000;

    public static final int MIN_UNITS = 200;

    public static final int WINDOW_DAYS = 365;

    /** The reviewer-marked documents from which the conditional guarantee applies. */
    public static final int CONDITIONAL_MIN_UNITS = 3000;

    /** The bound on the share of wrong documents among the {@code MATCHES} ones. */
    public static final BigDecimal CONDITIONAL_EPSILON = new BigDecimal("0.05");

    /** Share of uploads in the audit sample. */
    public static final double AUDIT_SHARE = 0.10;

    private OcrPropertiesHelper() {
    }

    /**
     * Settings with reading switched on or off, a 0.7 threshold and three attempts.
     *
     * @param enabled whether reading is on
     * @return the settings
     */
    public static OcrProperties reading(boolean enabled) {
        return at(enabled, URI.create("http://localhost:8090"));
    }

    /**
     * The upload events with reading switched on or off.
     *
     * @param events  the publisher
     * @param enabled whether reading is on
     * @return the upload events
     */
    public static UploadEvents uploadEvents(ApplicationEventPublisher events, boolean enabled) {
        return new UploadEvents(events, reading(enabled));
    }

    /**
     * An audit sample of the default share over given draws.
     *
     * @param draws the uniform draws
     * @return the sample
     */
    public static AuditSample auditSample(DoubleSupplier draws) {
        return new AuditSample(AUDIT_SHARE, draws);
    }

    /**
     * The default error guarantee of the threshold.
     *
     * @return epsilon 0.02, delta 0.10, 200 units, 365 days, audit share 0.10, conditional at 0.05 from 3000 units
     */
    public static OcrRiskProperties risk() {
        return new OcrRiskProperties(new BigDecimal("0.02"), new BigDecimal("0.10"), MIN_UNITS, WINDOW_DAYS,
            AUDIT_SHARE, CONDITIONAL_MIN_UNITS, CONDITIONAL_EPSILON);
    }

    /**
     * Thresholds over a store holding one computation with the given threshold.
     *
     * @param model     the field model
     * @param threshold the stored threshold
     * @return the thresholds
     */
    public static RiskThresholds thresholds(FieldModel model, String threshold) {
        RiskThresholdStore store = mock(RiskThresholdStore.class);
        when(store.latest()).thenReturn(Optional.of(new OcrRiskThreshold(new BigDecimal(threshold),
            new BigDecimal("0.02"), new BigDecimal("0.10"), OcrRiskThreshold.JOINT, OcrRiskThreshold.MARKS, MIN_UNITS,
            0, Instant.now(), List.of())));
        return new RiskThresholds(store, model, reading(true), risk());
    }

    /**
     * Settings pointing at an engine.
     *
     * @param enabled whether reading is on
     * @param url     the engine
     * @return the settings
     */
    public static OcrProperties at(boolean enabled, URI url) {
        return new OcrProperties(enabled, url, Duration.ofSeconds(2), Duration.ofSeconds(10), MAX_ATTEMPTS,
            new BigDecimal("0.7"), MAX_TEXT_LENGTH, true);
    }
}

package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;

import org.springframework.context.ApplicationEventPublisher;

import ua.edu.chnu.awards.document.config.OcrProperties;

/**
 * OCR settings for unit tests.
 */
public final class OcrPropertiesHelper {

    /** The attempts before a document is marked failed. */
    public static final int MAX_ATTEMPTS = 3;

    /** The longest recognised text kept. */
    public static final int MAX_TEXT_LENGTH = 20_000;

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

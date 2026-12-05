package ua.edu.chnu.awards.document.service;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * The {@code ocr} component of the actuator health. Uploads keep working while the engine is down (readings are
 * retried), so an unreachable engine reports {@link #DEGRADED}, which ranks below UP
 * ({@code management.endpoint.health.status.order}) and leaves the application UP.
 */
@Component("ocrHealthIndicator")
@ConditionalOnProperty(name = "app.ocr.enabled", havingValue = "true")
@RequiredArgsConstructor
public class OcrHealthIndicator implements HealthIndicator {

    /** The status of an unreachable engine. */
    public static final Status DEGRADED = new Status("DEGRADED", "The OCR engine is not reachable");

    private final OcrEngine engine;

    @Override
    public Health health() {
        return engine.isReady() ? Health.up().build() : Health.status(DEGRADED).build();
    }
}

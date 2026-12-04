package ua.edu.chnu.awards.document.service;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * The {@code fieldModel} component of the actuator health (AC-4.5). A model file that did not load leaves the check
 * on the reading confidence, so it reports {@link #DEGRADED} with the detail {@code state: DOWN}; DEGRADED ranks
 * below UP ({@code management.endpoint.health.status.order}) and leaves the application UP.
 */
@Component("fieldModelHealthIndicator")
@ConditionalOnProperty(name = "app.ocr.enabled", havingValue = "true")
@RequiredArgsConstructor
public class FieldModelHealthIndicator implements HealthIndicator {

    /** The status of a model file that did not load. */
    public static final Status DEGRADED = new Status("DEGRADED", "The field model did not load");

    private final FieldModel model;

    @Override
    public Health health() {
        return model.failure()
            .map(reason -> Health.status(DEGRADED).withDetail("state", "DOWN").withDetail("reason", reason).build())
            .orElseGet(() -> Health.up().withDetail("state", model.active() ? "UP" : "OFF")
                .withDetail("version", model.version()).build());
    }
}

package ua.edu.chnu.awards.document.config;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Reading of uploaded certificates by the OCR engine (Feature 3.2, ADR-025).
 *
 * @param enabled        whether certificates and diplomas are queued for reading; false skips every document
 * @param url            base URL of the engine on the internal network
 * @param connectTimeout how long to wait for a connection
 * @param readTimeout    how long one reading may take, the wait in the engine's queue included
 * @param maxAttempts    attempts before a document whose engine stays unreachable is marked failed
 * @param threshold      confidence below which a reading needs the owner's review
 * @param maxTextLength  longest recognised text kept, in characters
 * @param modelEnabled   whether the check uses the calibrated probability of the field model (3.4.4)
 */
@ConfigurationProperties(prefix = "app.ocr")
public record OcrProperties(@DefaultValue("false") boolean enabled,
                            @DefaultValue("http://localhost:8090") URI url,
                            @DefaultValue("2s") Duration connectTimeout,
                            @DefaultValue("4m") Duration readTimeout,
                            @DefaultValue("3") int maxAttempts,
                            @DefaultValue("0.7") BigDecimal threshold,
                            @DefaultValue("20000") int maxTextLength,
                            @DefaultValue("true") boolean modelEnabled) {
}

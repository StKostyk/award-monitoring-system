package ua.edu.chnu.awards.document.config;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The HTTP client that reaches the OCR engine on the internal network {@code ocr-net} (ADR-025).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({OcrProperties.class, OcrRiskProperties.class})
public class OcrConfig {

    /**
     * The client of the engine.
     *
     * @param properties the connect timeout
     * @return the client, closed with the context
     */
    @Bean(destroyMethod = "close")
    HttpClient ocrHttpClient(OcrProperties properties) {
        return HttpClient.newBuilder()
            .connectTimeout(properties.connectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    }
}

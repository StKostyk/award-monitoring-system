package ua.edu.chnu.awards.document.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.document.config.OcrProperties;

import lombok.RequiredArgsConstructor;

/**
 * The adapter of the Tesseract container (ADR-025): posts the file to {@code /v1/read} and maps the answer. 503,
 * 504 and connection failures are worth a retry; every other error answer is a refusal of the file.
 */
@Component
@RequiredArgsConstructor
public class HttpOcrEngine implements OcrEngine {

    private static final Duration HEALTH_TIMEOUT = Duration.ofSeconds(2);

    private final HttpClient ocrHttpClient;
    private final OcrProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public OcrReading read(byte[] content, String mimeType) {
        HttpRequest request = HttpRequest.newBuilder(endpoint("/v1/read"))
            .timeout(properties.readTimeout())
            .header("Content-Type", mimeType)
            .POST(HttpRequest.BodyPublishers.ofByteArray(content))
            .build();
        HttpResponse<String> response = send(request);
        int status = response.statusCode();
        if (status == HttpStatus.OK.value()) {
            return reading(response.body());
        }
        String code = errorCode(response.body());
        if (status == HttpStatus.SERVICE_UNAVAILABLE.value() || status == HttpStatus.GATEWAY_TIMEOUT.value()) {
            throw new OcrUnavailableException("The engine answered " + status + " " + code, null);
        }
        throw new OcrRejectedException(code, "The engine refused the file with " + status + " " + code);
    }

    @Override
    public boolean isReady() {
        HttpRequest request = HttpRequest.newBuilder(endpoint("/health")).timeout(HEALTH_TIMEOUT).GET().build();
        try {
            return send(request).statusCode() == HttpStatus.OK.value();
        } catch (OcrUnavailableException e) {
            return false;
        }
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return ocrHttpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new OcrUnavailableException("The engine could not be reached", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OcrUnavailableException("The call to the engine was interrupted", e);
        }
    }

    private OcrReading reading(String body) {
        try {
            JsonNode json = objectMapper.readTree(body);
            JsonNode engine = json.path("engine");
            return new OcrReading(json.path("source").asText(), json.path("text").asText(),
                json.path("confidence").asDouble(), json.path("pages").size(), json.path("millis").asLong(),
                Map.of("name", engine.path("name").asText(), "version", engine.path("version").asText(),
                    "languages", engine.path("languages").asText()));
        } catch (JsonProcessingException e) {
            throw new OcrRejectedException("invalid-answer", "The engine answered with invalid JSON", e);
        }
    }

    private String errorCode(String body) {
        try {
            return objectMapper.readTree(body).path("code").asText("unknown");
        } catch (JsonProcessingException e) {
            return "unknown";
        }
    }

    private URI endpoint(String path) {
        return properties.url().resolve(path);
    }
}

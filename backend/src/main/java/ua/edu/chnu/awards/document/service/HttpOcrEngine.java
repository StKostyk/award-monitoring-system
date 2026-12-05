package ua.edu.chnu.awards.document.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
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
            return parse(objectMapper.readTree(body));
        } catch (JsonProcessingException e) {
            throw new OcrRejectedException("invalid-answer", "The engine answered with invalid JSON", e);
        }
    }

    /**
     * Maps an answer of {@code /v1/read}.
     *
     * @param json the answer
     * @return the reading with its lines
     */
    static OcrReading parse(JsonNode json) {
        JsonNode engine = json.path("engine");
        String text = json.path("text").asText();
        double confidence = json.path("confidence").asDouble();
        return new OcrReading(json.path("source").asText(), text, confidence, json.path("pages").size(),
            json.path("millis").asLong(),
            engine(engine), lines(text, confidence, json.path("pages")), pageFeatures(json.path("pages")),
            kind(json.path("kind")));
    }

    private static Map<String, String> engine(JsonNode engine) {
        Map<String, String> described = new LinkedHashMap<>();
        described.put("name", engine.path("name").asText());
        described.put("version", engine.path("version").asText());
        described.put("languages", engine.path("languages").asText());
        for (String optional : List.of("languageData", "kindModel")) {
            if (engine.path(optional).isTextual()) {
                described.put(optional, engine.path(optional).asText());
            }
        }
        return described;
    }

    private static OcrReading.Kind kind(JsonNode kind) {
        double probability = kind.path("probability").asDouble(-1);
        return kind.path("value").isTextual() && probability >= 0 && probability <= 1
            ? new OcrReading.Kind(kind.path("value").asText(), probability) : null;
    }

    private static List<OcrReading.PageFeatures> pageFeatures(JsonNode pages) {
        List<OcrReading.PageFeatures> features = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            JsonNode page = pages.path(i);
            if (page.path("angle").isNumber() && page.path("grayRange").isNumber()) {
                features.add(new OcrReading.PageFeatures(page.path("number").asInt(i + 1),
                    page.path("angle").asDouble(), page.path("grayRange").asDouble()));
            }
        }
        return features;
    }

    private static List<OcrReading.Line> lines(String text, double confidence, JsonNode pages) {
        List<OcrReading.Line> lines = new ArrayList<>();
        String[] pageTexts = text.split("\f", -1);
        for (int i = 0; i < pageTexts.length; i++) {
            JsonNode page = pages.path(i);
            double pageConfidence = page.path("confidence").asDouble(confidence);
            Deque<JsonNode> words = new ArrayDeque<>();
            page.path("words").forEach(words::add);
            int number = i + 1;
            pageTexts[i].lines().map(String::strip).filter(line -> !line.isEmpty())
                .map(line -> line(line, words, pageConfidence, number))
                .forEach(lines::add);
        }
        return lines;
    }

    private static OcrReading.Line line(String line, Deque<JsonNode> words, double pageConfidence, int page) {
        String[] tokens = line.split("\\s+");
        double sum = 0;
        for (String token : tokens) {
            JsonNode word = words.peekFirst();
            if (word != null && token.equals(word.path("text").asText())) {
                sum += words.removeFirst().path("confidence").asDouble(pageConfidence);
            } else {
                sum += pageConfidence;
            }
        }
        return new OcrReading.Line(line, sum / tokens.length, page);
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

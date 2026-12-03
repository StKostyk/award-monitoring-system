package ua.edu.chnu.awards.document.service;

import static org.mockito.Mockito.mock;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ua.edu.chnu.awards.organization.service.OrganizationLookup;

/**
 * AC-2.1 and AC-2.4: runs the extractor on the engine answers of the labelled set, run by
 * {@code tools/ml-dataset.ps1} and never by the gate (the class name matches no test pattern). Reads the JSON lines of
 * {@code -Dml.readings} and writes one line per document field to {@code -Dml.rows}: the read value, the recognised
 * text, the reading features and, for the synthetic set, the truth and the label of the Java comparison
 * ({@code javaWrong}), which {@code ml/dataset.py} checks against its own. A failed reading gives no row; a
 * document read again after a failure counts once, with its last answer.
 */
class DatasetRows {

    static final List<String> FIELDS = List.of(FieldExtractor.TITLE, FieldExtractor.ISSUER, FieldExtractor.DATE);

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> CARRIED = List.of("template", "kind", "condition", "issuerGroup", "dateFormat");

    private final IssuerMatcher matcher = new IssuerMatcher(mock(OrganizationLookup.class));
    private final FieldExtractor extractor = new FieldExtractor(matcher, mock(IssuerAliases.class),
        Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void writesOneRowPerDocumentField() throws IOException {
        Path in = Path.of(System.getProperty("ml.readings", "../build/ml/synthetic-readings.jsonl"));
        Path out = Path.of(System.getProperty("ml.rows", "../build/ml/synthetic-rows.jsonl"));
        Map<String, JsonNode> read = new LinkedHashMap<>();
        Set<String> failed = new HashSet<>();
        for (String text : Files.readAllLines(in, StandardCharsets.UTF_8)) {
            JsonNode line = parsed(text);
            if (line == null) {
                continue;
            }
            String document = line.path("document").asText();
            if (line.path("answer").isObject()) {
                read.put(document, line);
            } else {
                failed.add(document);
            }
        }
        failed.removeAll(read.keySet());
        try (BufferedWriter writer = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
            for (JsonNode line : read.values()) {
                for (ObjectNode row : rows(line, HttpOcrEngine.parse(line.path("answer")))) {
                    writer.write(JSON.writeValueAsString(row));
                    writer.newLine();
                }
            }
        }
        System.out.printf(Locale.ROOT, "Dataset rows: %d documents, %d without a reading%n", read.size(),
            failed.size());
    }

    private static JsonNode parsed(String text) {
        if (text.isBlank()) {
            return null;
        }
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            return null;
        }
    }

    private List<ObjectNode> rows(JsonNode line, OcrReading reading) {
        Map<String, FieldExtractor.Field> found = extractor.extract(reading.lines());
        Map<String, Object> document = ReadingFeaturesUtils.document(reading);
        JsonNode truth = line.path("truth");
        Map<String, String> expected = truth.isObject() ? expected(truth) : Map.of();
        return FIELDS.stream().map(key -> {
            ObjectNode row = JSON.createObjectNode();
            row.set("document", line.get("document"));
            CARRIED.stream().filter(line::has).forEach(name -> row.set(name, line.get(name)));
            row.put("field", key);
            FieldExtractor.Field field = found.get(key);
            row.put("found", field != null);
            row.put("value", field == null ? null : field.value());
            row.put("recognised", field == null ? null : field.recognised());
            row.put("confidence", field == null ? null : field.confidence());
            row.set("features", JSON.valueToTree(field == null ? Map.of()
                : ReadingFeaturesUtils.field(key, field, document)));
            if (!expected.isEmpty()) {
                row.put("truth", expected.get(key));
                if (field != null) {
                    row.put("javaWrong", wrong(key, field.value(), field.recognised(), expected.get(key),
                        matcher.issuers()));
                }
            }
            return row;
        }).toList();
    }

    private Map<String, String> expected(JsonNode truth) {
        String issuer = truth.path("issuer").asText();
        return Map.of(FieldExtractor.TITLE, title(truth.path("kind").asText(), issuer), FieldExtractor.ISSUER, issuer,
            FieldExtractor.DATE, truth.path("date").asText());
    }

    private String title(String kind, String issuer) {
        String lower = kind.toLowerCase(Locale.ROOT);
        String sentence = lower.substring(0, 1).toUpperCase(Locale.ROOT) + lower.substring(1);
        return matcher.issuers().stream()
            .filter(known -> known.nominative().equals(issuer) && known.genitive() != null)
            .findFirst()
            .map(known -> sentence + " " + known.genitive())
            .orElse(sentence);
    }

    /**
     * The label of one read field (3.4.2 AC-2.2): 0 when it equals the truth under the document check comparison,
     * for the issuer also through the recognised text or another form of the same known issuer; 1 otherwise.
     *
     * @param field      the field key
     * @param value      the value read
     * @param recognised the recognised text, may be null
     * @param truth      the true value
     * @param issuers    the known issuers
     * @return 0 or 1
     */
    static int wrong(String field, String value, String recognised, String truth, List<IssuerMatcher.Issuer> issuers) {
        if (SimilarityUtils.same(value, truth)) {
            return 0;
        }
        if (!FieldExtractor.ISSUER.equals(field)) {
            return 1;
        }
        if (SimilarityUtils.same(recognised, truth)) {
            return 0;
        }
        IssuerMatcher.Issuer wanted = named(truth, issuers);
        return wanted != null && (wanted.equals(named(value, issuers)) || wanted.equals(named(recognised, issuers)))
            ? 0 : 1;
    }

    private static IssuerMatcher.Issuer named(String text, List<IssuerMatcher.Issuer> issuers) {
        String normalised = SimilarityUtils.normalise(text);
        if (normalised.isEmpty()) {
            return null;
        }
        return issuers.stream()
            .filter(issuer -> normalised.equals(SimilarityUtils.normalise(issuer.nominative()))
                || Objects.equals(normalised, issuer.genitive() == null ? null
                    : SimilarityUtils.normalise(issuer.genitive())))
            .findFirst()
            .orElse(null);
    }
}

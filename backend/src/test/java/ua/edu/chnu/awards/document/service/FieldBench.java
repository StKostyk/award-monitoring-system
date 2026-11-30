package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.organization.service.OrganizationLookup;

/**
 * AC-3.5: field accuracy of the extractor on the engine's answers, run by {@code tools/ocr-bench.ps1 -Fields} and
 * never by the gate (the class name matches no test pattern). Reads {@code build/ocr-bench-readings.json} written by
 * the OCR benchmark and appends the share of documents reaching 0.9 per condition and the exact-match rate per field
 * to {@code build/ocr-bench.md}. With {@code -Dfield.bench.private=<dir>} it scores {@code readings.json} against
 * {@code truth.json} of that directory and appends aggregates only to {@code build/ocr-bench-private.md}.
 */
class FieldBench {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final double GOOD = 0.9;
    private static final double SHARE_GO = 0.7;
    private static final List<String> SCORED = List.of(FieldExtractor.TITLE, FieldExtractor.ISSUER,
        FieldExtractor.DATE);

    private final IssuerMatcher matcher = new IssuerMatcher(mock(OrganizationLookup.class));
    private final FieldExtractor extractor = new FieldExtractor(matcher, mock(IssuerAliases.class),
        Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void ac35SyntheticFieldsReachTheAccuracyShare() throws IOException {
        Path out = Path.of(System.getProperty("field.bench.out", "../build"));
        JsonNode readings = JSON.readTree(out.resolve("ocr-bench-readings.json").toFile());
        Map<String, List<Double>> byCondition = new LinkedHashMap<>();
        Tally tally = new Tally();
        for (JsonNode reading : readings) {
            JsonNode truth = reading.path("truth");
            String issuer = truth.path("issuer").asText();
            Map<String, String> expected = Map.of(FieldExtractor.TITLE, title(truth.path("kind").asText(), issuer),
                FieldExtractor.ISSUER, issuer, FieldExtractor.DATE, truth.path("date").asText());
            double accuracy = tally.add(expected, reading.path("answer"));
            byCondition.computeIfAbsent(reading.path("condition").asText(), key -> new ArrayList<>()).add(accuracy);
        }
        StringBuilder md = new StringBuilder("\n## Field accuracy (AC-3.5)\n\n")
            .append("| Condition | Documents | Accuracy ≥ 0.9 | Mean accuracy |\n|---|---|---|---|\n");
        byCondition.forEach((condition, values) -> md.append(row(condition, values)));
        md.append(row("All", tally.accuracies)).append(tally.exactRates());
        double share = share(tally.accuracies);
        md.append(String.format(Locale.ROOT, "%n**Field accuracy: %s** (share %.0f %%, limit ≥ 70 %%)%n",
            share >= SHARE_GO ? "GO" : "NO-GO", 100 * share));
        Files.write(out.resolve("field-bench-misses.txt"), tally.misses, StandardCharsets.UTF_8);
        Files.writeString(out.resolve("ocr-bench.md"), md, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
            StandardOpenOption.APPEND);
        String privateDir = System.getProperty("field.bench.private", "");
        if (!privateDir.isBlank()) {
            privateRun(Path.of(privateDir), out);
        }
        assertThat(share).isGreaterThanOrEqualTo(SHARE_GO);
    }

    private void privateRun(Path dir, Path out) throws IOException {
        JsonNode truth = JSON.readTree(dir.resolve("truth.json").toFile());
        File readingsFile = dir.resolve("readings.json").toFile();
        JsonNode answers = readingsFile.exists() ? JSON.readTree(readingsFile) : JSON.createObjectNode();
        Tally tally = new Tally();
        truth.properties().stream()
            .filter(entry -> entry.getValue().isObject() && answers.has(entry.getKey()))
            .forEach(entry -> {
                JsonNode fields = entry.getValue();
                Map<String, String> expected = new LinkedHashMap<>();
                expected.put(FieldExtractor.TITLE, text(fields.has("titleUk") ? fields.get("titleUk")
                    : fields.get("title")));
                expected.put(FieldExtractor.ISSUER, text(fields.get("awardingOrganization")));
                expected.put(FieldExtractor.DATE, text(fields.get("awardDate")));
                tally.add(expected, answers.get(entry.getKey()));
            });
        String md = "\n## Field accuracy (AC-3.5, aggregates only)\n\n"
            + "| Set | Documents | Accuracy ≥ 0.9 | Mean accuracy |\n|---|---|---|---|\n"
            + row("Private", tally.accuracies) + tally.exactRates();
        Files.writeString(out.resolve("ocr-bench-private.md"), md, StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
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

    private static String text(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText();
    }

    private static String row(String label, List<Double> accuracies) {
        return String.format(Locale.ROOT, "| %s | %d | %.0f %% | %.3f |%n", label, accuracies.size(),
            100 * share(accuracies), accuracies.stream().mapToDouble(Double::doubleValue).average().orElse(0));
    }

    private static double share(List<Double> accuracies) {
        return accuracies.isEmpty() ? 0
            : (double) accuracies.stream().filter(value -> value >= GOOD).count() / accuracies.size();
    }

    private final class Tally {

        private final List<Double> accuracies = new ArrayList<>();
        private final Map<String, Integer> exact = new LinkedHashMap<>();
        private final List<String> misses = new ArrayList<>();

        double add(Map<String, String> expected, JsonNode answer) {
            Map<String, FieldExtractor.Field> found = answer == null || answer.isNull() ? Map.of()
                : extractor.extract(HttpOcrEngine.parse(answer).lines());
            double sum = 0;
            for (String key : SCORED) {
                String want = expected.get(key);
                String got = found.containsKey(key) ? found.get(key).value() : null;
                double similarity = want == null ? (got == null ? 1 : 0)
                    : got == null ? 0 : SimilarityUtils.similarity(want, got);
                sum += similarity;
                if (Objects.equals(SimilarityUtils.normalise(want), SimilarityUtils.normalise(got))) {
                    exact.merge(key, 1, Integer::sum);
                } else {
                    misses.add(key + "\twant: " + want + "\tgot: " + got);
                }
            }
            double accuracy = sum / SCORED.size();
            accuracies.add(accuracy);
            return accuracy;
        }

        String exactRates() {
            StringBuilder md = new StringBuilder("\n| Field | Exact match |\n|---|---|\n");
            for (String key : SCORED) {
                md.append(String.format(Locale.ROOT, "| %s | %.0f %% |%n", key,
                    accuracies.isEmpty() ? 0 : 100.0 * exact.getOrDefault(key, 0) / accuracies.size()));
            }
            return md.toString();
        }
    }
}

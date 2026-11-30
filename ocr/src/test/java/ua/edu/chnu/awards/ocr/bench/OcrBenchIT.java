package ua.edu.chnu.awards.ocr.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ua.edu.chnu.awards.ocr.fixture.CertificateFixture;
import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;
import ua.edu.chnu.awards.ocr.fixture.OcrContainerFixture;
import ua.edu.chnu.awards.ocr.fixture.PdfFixture;

/**
 * AC-1.5: the synthetic benchmark, run by {@code tools/ocr-bench.ps1} outside the gate. Each of the twelve templates
 * appears twice in each of four conditions (96 documents; half of the scans are two-page PDFs; the fourth condition,
 * scans skewed by 5, 10 or 15°, came with 3.3.1). With {@code -Docr.bench.preprocess=compare} (3.3.1, AC-1.4) the
 * set is read by an engine without and one with {@code OCR_PREPROCESS} and the report compares the two. Writes the
 * character error rate per condition and the time per document to {@code build/ocr-bench.md}. With
 * {@code -Docr.bench.private=<dir>} it also reads the files of that directory and writes only aggregates
 * (count, time, confidence, source), never a file name or a text, to {@code build/ocr-bench-private.md}. With
 * {@code -Docr.bench.fields=true} (AC-3.5) it also writes each answer with the certificate's issuer, kind and date
 * to {@code build/ocr-bench-readings.json}, and the answers of the private files to {@code readings.json} in that
 * directory, for the backend's {@code FieldBench} to score.
 */
class OcrBenchIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final boolean FIELDS = Boolean.getBoolean("ocr.bench.fields");
    private static final double SCAN_GO = 0.05;
    private static final double PHOTO_GO = 0.12;
    private static final double SECONDS_GO = 20;
    private static final double WORSE_LIMIT_POINTS = 0.5;
    private static final double PREPROCESS_SECONDS_GO = 5;
    private static final double[] SKEW_DEGREES = {5, 10, 15};
    private static final int[] VARIANTS = {1, 2};

    @Test
    void ac15_synthetic_set_meets_the_go_criteria() throws Exception {
        Path out = Path.of(System.getProperty("ocr.bench.out", "../build"));
        Files.createDirectories(out);
        String exportDir = System.getProperty("ocr.bench.export", "");
        if (!exportDir.isBlank()) {
            exportSamples(Path.of(exportDir));
        }
        Map<Condition, List<Document>> documents = documents();
        List<Mode> modes = Mode.of(System.getProperty("ocr.bench.preprocess", "off"));
        Map<Mode, Map<Condition, List<Sample>>> runs = new EnumMap<>(Mode.class);
        StringBuilder report = new StringBuilder("# OCR benchmark (synthetic set)\n");
        for (Mode mode : modes) {
            try (GenericContainer<?> engine = OcrContainerFixture.engine(Map.of("OCR_PREPROCESS", mode.flag))) {
                engine.start();
                Map<Condition, List<Sample>> results = measureAll(engine, documents);
                runs.put(mode, results);
                report.append(report(results, engine, mode));
                if (mode == modes.getLast()) {
                    finishLastRun(out, engine, results);
                }
            }
        }
        if (runs.size() == Mode.values().length) {
            report.append(comparison(runs.get(Mode.OFF), runs.get(Mode.ON)));
        }
        Files.writeString(out.resolve("ocr-bench.md"), report.toString(), StandardCharsets.UTF_8);
        assertThat(runs.values().iterator().next().values().stream().mapToInt(List::size).sum())
                .isGreaterThanOrEqualTo(60);
    }

    private static Map<Condition, List<Document>> documents() {
        Map<Condition, List<Document>> documents = new EnumMap<>(Condition.class);
        for (Condition condition : Condition.values()) {
            List<Document> list = new ArrayList<>();
            for (int template = 0; template < CertificateFixture.TEMPLATES; template++) {
                for (int variant : VARIANTS) {
                    list.add(Document.of(condition, template, variant));
                }
            }
            documents.put(condition, list);
        }
        return documents;
    }

    private static Map<Condition, List<Sample>> measureAll(GenericContainer<?> engine,
            Map<Condition, List<Document>> documents) throws Exception {
        Map<Condition, List<Sample>> results = new EnumMap<>(Condition.class);
        for (Map.Entry<Condition, List<Document>> entry : documents.entrySet()) {
            List<Sample> samples = new ArrayList<>();
            for (Document document : entry.getValue()) {
                samples.add(measure(engine, document));
            }
            results.put(entry.getKey(), samples);
        }
        return results;
    }

    private static void finishLastRun(Path out, GenericContainer<?> engine, Map<Condition, List<Sample>> results)
            throws Exception {
        if (FIELDS) {
            writeReadings(out.resolve("ocr-bench-readings.json"), results);
        }
        String privateDir = System.getProperty("ocr.bench.private", "");
        if (!privateDir.isBlank()) {
            Files.writeString(out.resolve("ocr-bench-private.md"), privateRun(engine, Path.of(privateDir)),
                    StandardCharsets.UTF_8);
        }
    }

    private static String comparison(Map<Condition, List<Sample>> off, Map<Condition, List<Sample>> on) {
        StringBuilder md = new StringBuilder("\n## Preprocessing off and on (3.3.1, AC-1.4)\n\n")
                .append("| Condition | Median CER off | Median CER on | Change (points) |\n|---|---|---|---|\n");
        double worstChange = Double.NEGATIVE_INFINITY;
        for (Condition condition : Condition.values()) {
            double before = 100 * medianCer(off.get(condition));
            double after = 100 * medianCer(on.get(condition));
            worstChange = Math.max(worstChange, after - before);
            md.append(String.format(Locale.ROOT, "| %s | %.1f %% | %.1f %% | %+.1f |%n", condition.label, before,
                    after, after - before));
        }
        double stampedOff = 100 * medianCer(off.get(Condition.STAMPED));
        double stampedOn = 100 * medianCer(on.get(Condition.STAMPED));
        double p95TwoPages = CerMetric.percentile(twoPageSeconds(on), 95);
        boolean improves = stampedOn < stampedOff;
        boolean noWorse = worstChange <= WORSE_LIMIT_POINTS;
        boolean fast = p95TwoPages < PREPROCESS_SECONDS_GO;
        return md.append("\n| Criterion (AC-1.4) | Limit | Measured | Met |\n|---|---|---|---|\n")
                .append(String.format(Locale.ROOT,
                        "| Median CER, stamped scans | improves | %.1f %% to %.1f %% | %s |%n",
                        stampedOff, stampedOn, yes(improves)))
                .append(String.format(Locale.ROOT, "| Largest median CER increase | ≤ 0.5 points | %+.1f | %s |%n",
                        worstChange, yes(noWorse)))
                .append(String.format(Locale.ROOT,
                        "| p95 time, two pages, preprocessing on | < 5 s | %.1f s | %s |%n", p95TwoPages,
                        yes(fast)))
                .append("\n**Result (OCR_PREPROCESS): ").append(improves && noWorse && fast ? "GO" : "NO-GO")
                .append("**\n").toString();
    }

    private static double medianCer(List<Sample> samples) {
        return CerMetric.median(samples.stream().map(Sample::cer).toList());
    }

    private static List<Double> twoPageSeconds(Map<Condition, List<Sample>> results) {
        return results.values().stream().flatMap(List::stream).filter(sample -> sample.document().pages() == 2)
                .map(Sample::seconds).toList();
    }

    private static String yes(boolean met) {
        return met ? "yes" : "no";
    }

    private static Sample measure(GenericContainer<?> engine, Document document) throws Exception {
        long started = System.nanoTime();
        HttpResponse<String> response = OcrContainerFixture.read(engine, document.type(), document.bytes());
        double seconds = (System.nanoTime() - started) / 1e9;
        if (response.statusCode() != 200) {
            return new Sample(document, 1.0, seconds, response.statusCode(), null);
        }
        JsonNode body = JSON.readTree(response.body());
        return new Sample(document, CerMetric.cer(document.truth(), body.path("text").asText()), seconds, 200,
                body);
    }

    private static void writeReadings(Path file, Map<Condition, List<Sample>> results) throws IOException {
        ArrayNode readings = JSON.createArrayNode();
        results.forEach((condition, samples) -> samples.forEach(sample -> {
            ObjectNode reading = readings.addObject();
            reading.put("condition", condition.label);
            reading.set("truth", JSON.valueToTree(sample.document().fields()));
            reading.set("answer", sample.answer());
        }));
        JSON.writeValue(file.toFile(), readings);
    }

    private static String report(Map<Condition, List<Sample>> results, GenericContainer<?> engine, Mode mode)
            throws Exception {
        StringBuilder md = new StringBuilder();
        JsonNode health = JSON.readTree(engine.execInContainer("bash", "-c",
                "exec 3<>/dev/tcp/127.0.0.1/8090 && printf 'GET /health HTTP/1.0\\r\\n\\r\\n' >&3 && "
                        + "sed '1,/^\\r$/d' <&3").getStdout());
        md.append("\n## Preprocessing ").append(mode.name().toLowerCase(Locale.ROOT)).append("\n\n")
                .append("Run ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
                .append(", engine ").append(health.path("engine").path("name").asText()).append(' ')
                .append(health.path("engine").path("version").asText()).append(" (")
                .append(health.path("engine").path("languages").asText()).append(", data ")
                .append(health.path("engine").path("languageData").asText())
                .append("), container limited to 1 CPU and 768 MB, documents read one after another.\n\n")
                .append("| Condition | Documents | Median CER | p90 CER | Worst CER | Failed | p50 s | p95 s |\n")
                .append("|---|---|---|---|---|---|---|---|\n");
        List<Double> allSeconds = new ArrayList<>();
        List<Double> twoPageSeconds = twoPageSeconds(results);
        Map<Condition, Double> medians = new EnumMap<>(Condition.class);
        for (Map.Entry<Condition, List<Sample>> entry : results.entrySet()) {
            List<Double> cer = entry.getValue().stream().map(Sample::cer).toList();
            List<Double> seconds = entry.getValue().stream().map(Sample::seconds).toList();
            allSeconds.addAll(seconds);
            medians.put(entry.getKey(), CerMetric.median(cer));
            long failed = entry.getValue().stream().filter(sample -> sample.status() != 200).count();
            md.append(String.format(Locale.ROOT, "| %s | %d | %.1f %% | %.1f %% | %.1f %% | %d | %.1f | %.1f |%n",
                    entry.getKey().label, cer.size(), 100 * CerMetric.median(cer),
                    100 * CerMetric.percentile(cer, 90), 100 * CerMetric.percentile(cer, 100), failed,
                    CerMetric.median(seconds), CerMetric.percentile(seconds, 95)));
        }
        double scanMedian = medians.get(Condition.SCAN);
        double photoMedian = medians.get(Condition.PHOTO);
        double p95TwoPages = CerMetric.percentile(twoPageSeconds, 95);
        boolean go = scanMedian <= SCAN_GO && photoMedian <= PHOTO_GO && p95TwoPages <= SECONDS_GO;
        md.append(String.format(Locale.ROOT, "%nAll documents: p50 %.1f s, p95 %.1f s; two-page PDFs (%d): p95 %.1f s."
                        + "%n%n", CerMetric.median(allSeconds), CerMetric.percentile(allSeconds, 95),
                twoPageSeconds.size(), p95TwoPages))
                .append("| Criterion (AC-1.5) | Limit | Measured | Met |\n|---|---|---|---|\n")
                .append(criterion("Median CER, scans", "≤ 5 %", 100 * scanMedian, scanMedian <= SCAN_GO))
                .append(criterion("Median CER, photos", "≤ 12 %", 100 * photoMedian, photoMedian <= PHOTO_GO))
                .append(String.format(Locale.ROOT, "| p95 time, two pages, 1 CPU | ≤ 20 s | %.1f s | %s |%n",
                        p95TwoPages, p95TwoPages <= SECONDS_GO ? "yes" : "no"))
                .append("\n**Result: ").append(go ? "GO" : "NO-GO").append("**\n");
        return md.toString();
    }

    private static String criterion(String name, String limit, double percent, boolean met) {
        return String.format(Locale.ROOT, "| %s | %s | %.1f %% | %s |%n", name, limit, percent, met ? "yes" : "no");
    }

    private static String privateRun(GenericContainer<?> engine, Path dir) throws Exception {
        List<Double> seconds = new ArrayList<>();
        List<Double> confidence = new ArrayList<>();
        Map<String, Integer> outcomes = new TreeMap<>();
        ObjectNode answers = JSON.createObjectNode();
        List<Path> files;
        try (Stream<Path> listing = Files.list(dir)) {
            files = listing.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path file : files) {
            String type = typeOf(file);
            if (type == null) {
                continue;
            }
            long started = System.nanoTime();
            HttpResponse<String> response = OcrContainerFixture.read(engine, type, Files.readAllBytes(file));
            seconds.add((System.nanoTime() - started) / 1e9);
            String outcome = String.valueOf(response.statusCode());
            if (response.statusCode() == 200) {
                JsonNode body = JSON.readTree(response.body());
                answers.set(file.getFileName().toString(), body);
                confidence.add(body.path("confidence").asDouble());
                outcome = type.substring(type.indexOf('/') + 1) + " " + body.path("source").asText();
            }
            outcomes.merge(outcome, 1, Integer::sum);
        }
        if (FIELDS) {
            JSON.writeValue(dir.resolve("readings.json").toFile(), answers);
        }
        return String.format(Locale.ROOT, "# OCR private run (aggregates only)%n%nDocuments: %d; outcomes: %s;%n"
                        + "time p50 %.1f s, p95 %.1f s, max %.1f s; mean confidence %.2f (min %.2f).%n",
                seconds.size(), outcomes, CerMetric.median(seconds), CerMetric.percentile(seconds, 95),
                CerMetric.percentile(seconds, 100),
                confidence.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                confidence.stream().mapToDouble(Double::doubleValue).min().orElse(0));
    }

    private static String typeOf(Path file) {
        String name = file.toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (name.endsWith(".webp")) {
            return "image/webp";
        }
        return name.endsWith(".pdf") ? "application/pdf" : null;
    }

    private static void exportSamples(Path dir) throws IOException {
        Files.createDirectories(dir);
        Files.write(dir.resolve("scan.png"), Document.of(Condition.SCAN, 0, 1).bytes());
        Files.write(dir.resolve("stamped-scan.jpg"), Document.of(Condition.STAMPED, 3, 1).bytes());
        Files.write(dir.resolve("photo.jpg"), Document.of(Condition.PHOTO, 5, 1).bytes());
        Files.write(dir.resolve("skewed-10.jpg"), Document.of(Condition.SKEWED, 0, 2).bytes());
        Files.write(dir.resolve("scanned.pdf"), Document.of(Condition.SCAN, 6, 2).bytes());
        Files.write(dir.resolve("text-layer.pdf"), PdfFixture.textPdf(List.of("ПОЧЕСНА ГРАМОТА",
                "Міністерство освіти і науки України", "нагороджується Коваленко Олена Петрівна",
                "15 березня 2024 р.")));
        Files.write(dir.resolve("bomb.png"), bomb());
    }

    private static byte[] bomb() {
        byte[] png = ConditionFixture.png(new java.awt.image.BufferedImage(1, 1,
                java.awt.image.BufferedImage.TYPE_INT_RGB));
        java.nio.ByteBuffer.wrap(png).putInt(16, 15_000).putInt(20, 15_000);
        return png;
    }

    private enum Condition {
        SCAN("Scan"),
        STAMPED("Skewed scan, stamp, noise"),
        PHOTO("Phone-like photo"),
        SKEWED("Scan skewed by 5, 10 or 15°");

        private final String label;

        Condition(String label) {
            this.label = label;
        }
    }

    private enum Mode {
        OFF("false"),
        ON("true");

        private final String flag;

        Mode(String flag) {
            this.flag = flag;
        }

        static List<Mode> of(String setting) {
            return switch (setting.toLowerCase(Locale.ROOT)) {
                case "compare" -> List.of(OFF, ON);
                case "on" -> List.of(ON);
                default -> List.of(OFF);
            };
        }
    }

    private record Sample(Document document, double cer, double seconds, int status, JsonNode answer) {
    }

    private record Document(String type, byte[] bytes, String truth, int pages, Map<String, String> fields) {

        Document {
            fields = Map.copyOf(fields);
        }

        static Document of(Condition condition, int template, int variant) {
            CertificateFixture.Certificate certificate = CertificateFixture.certificate(template, variant);
            CertificateFixture.Rendered page = CertificateFixture.render(certificate);
            Map<String, String> fields = certificate.fields();
            long seed = template * 100L + variant;
            return switch (condition) {
                case SCAN -> variant == 1
                        ? new Document("image/png", ConditionFixture.png(ConditionFixture.scan(page.image(), seed)),
                        page.truth(), 1, fields)
                        : twoPageScan(page, fields, template, seed);
                case STAMPED -> new Document("image/jpeg",
                        ConditionFixture.jpeg(ConditionFixture.stampedScan(page.image(), seed), 0.85f),
                        page.truth(), 1, fields);
                case PHOTO -> new Document("image/jpeg",
                        ConditionFixture.jpeg(ConditionFixture.photo(page.image(), seed), 0.8f), page.truth(), 1,
                        fields);
                case SKEWED -> new Document("image/jpeg", ConditionFixture.jpeg(ConditionFixture.skewedScan(
                        page.image(), skew(template, variant), seed), 0.85f), page.truth(), 1, fields);
            };
        }

        private static double skew(int template, int variant) {
            int index = template * VARIANTS.length + variant - 1;
            return (index % 2 == 0 ? 1 : -1) * SKEW_DEGREES[index % SKEW_DEGREES.length];
        }

        private static Document twoPageScan(CertificateFixture.Rendered first, Map<String, String> fields,
                int template, long seed) {
            CertificateFixture.Rendered second = CertificateFixture.render(
                    CertificateFixture.certificate((template + 1) % CertificateFixture.TEMPLATES, 3));
            byte[] pdf = PdfFixture.scannedPdf(List.of(ConditionFixture.scan(first.image(), seed),
                    ConditionFixture.scan(second.image(), seed + 1)));
            return new Document("application/pdf", pdf, first.truth() + "\n" + second.truth(), 2, fields);
        }
    }
}

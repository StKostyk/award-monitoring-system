package ua.edu.chnu.awards.ocr.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ua.edu.chnu.awards.ocr.fixture.OcrContainerFixture;
import ua.edu.chnu.awards.ocr.fixture.SyntheticCertificateFixture;

/**
 * AC-2.1 and AC-2.4: reads the labelled set with the engine image, run by {@code tools/ml-dataset.ps1} and never by
 * the gate (the class name matches no test pattern). Synthetic: {@code -Dml.count} certificates over the 45 templates
 * and seven conditions, appended to {@code synthetic-readings.jsonl} in {@code -Dml.out}. Private: every file under
 * {@code P1} ... {@code Pn} of {@code -Dml.private}, appended to {@code ml/readings.jsonl} inside that directory.
 * Both files hold one document per line and a new run reads only the documents still missing; nothing of a private
 * file is printed.
 */
class MlDataset {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_COUNT = 3000;
    private static final int DEFAULT_WORKERS = 2;
    private static final int OK = 200;
    private static final int UNSUPPORTED = 415;
    private static final int UNPROCESSABLE = 422;
    private static final Pattern OVER_BUDGET = Pattern.compile(" over \\d+ pixels");
    private static final double MAX_FAILED_SHARE = 0.05;
    private static final int PROGRESS_EVERY = 50;

    @Test
    void readsTheLabelledSetWithTheEngine() throws Exception {
        String privateDir = System.getProperty("ml.private", "");
        List<Job> jobs;
        Path file;
        if (privateDir.isBlank()) {
            file = Path.of(System.getProperty("ml.out", "../build/ml")).resolve("synthetic-readings.jsonl");
            jobs = synthetic(Integer.getInteger("ml.count", DEFAULT_COUNT));
        } else {
            Path dir = Path.of(privateDir);
            file = dir.resolve("ml").resolve("readings.jsonl");
            jobs = personal(dir);
        }
        Files.createDirectories(file.getParent());
        Set<String> done = done(file);
        List<Job> open = jobs.stream().filter(job -> !done.contains(job.document())).toList();
        AtomicInteger failed = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        int workers = Math.max(1, Integer.getInteger("ml.workers", DEFAULT_WORKERS));
        System.out.printf(Locale.ROOT, "Dataset: %d documents, %d already read, %d workers%n", jobs.size(),
            jobs.size() - open.size(), workers);
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                StandardOpenOption.APPEND)) {
            read(open, workers, out, failed, refused);
        }
        System.out.printf(Locale.ROOT, "Dataset: %d read, %d refused for good, %d failed%n",
            open.size() - failed.get() - refused.get(), refused.get(), failed.get());
        assertThat(failed.get()).isLessThanOrEqualTo((int) Math.ceil(open.size() * MAX_FAILED_SHARE));
    }

    private static void read(List<Job> jobs, int workers, BufferedWriter out, AtomicInteger failed,
            AtomicInteger refused) throws Exception {
        BlockingQueue<GenericContainer<?>> engines = new ArrayBlockingQueue<>(workers);
        List<GenericContainer<?>> started = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            for (int i = 0; i < workers; i++) {
                GenericContainer<?> engine = OcrContainerFixture.engine(Map.of("OCR_PREPROCESS", "true"));
                engine.start();
                started.add(engine);
                engines.add(engine);
            }
            List<Future<?>> results = new ArrayList<>();
            AtomicInteger progress = new AtomicInteger();
            for (Job job : jobs) {
                results.add(pool.submit(() -> {
                    GenericContainer<?> engine = engines.take();
                    try {
                        ObjectNode line = readLine(job, engine);
                        int status = line.path("status").asInt();
                        if (status != OK) {
                            (refusedForGood(status, line.path("error").asText()) ? refused : failed)
                                .incrementAndGet();
                        }
                        write(out, line);
                    } finally {
                        engines.add(engine);
                    }
                    int count = progress.incrementAndGet();
                    if (count % PROGRESS_EVERY == 0) {
                        System.out.printf(Locale.ROOT, "Dataset: %d of %d%n", count, jobs.size());
                    }
                    return null;
                }));
            }
            for (Future<?> result : results) {
                result.get();
            }
        } finally {
            pool.shutdownNow();
            started.forEach(GenericContainer::stop);
        }
    }

    private static ObjectNode readLine(Job job, GenericContainer<?> engine) throws IOException, InterruptedException {
        ObjectNode line = job.line();
        DatasetCondition.Encoded encoded = job.encoded();
        HttpResponse<String> response = readOnce(engine, encoded);
        if (response == null) {
            response = readOnce(engine, encoded);
        }
        int status = response == null ? 0 : response.statusCode();
        line.put("status", status);
        line.set("answer", status == OK ? JSON.readTree(response.body()) : null);
        if (status != OK) {
            line.put("error", detail(response == null ? null : response.body()));
        }
        return line;
    }

    private static HttpResponse<String> readOnce(GenericContainer<?> engine, DatasetCondition.Encoded encoded)
            throws InterruptedException {
        try {
            return OcrContainerFixture.read(engine, encoded.type(), encoded.bytes());
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(BufferedWriter out, JsonNode line) throws IOException {
        String text = JSON.writeValueAsString(line);
        synchronized (out) {
            out.write(text);
            out.newLine();
            out.flush();
        }
    }

    private static Set<String> done(Path file) throws IOException {
        Set<String> done = new HashSet<>();
        if (!Files.exists(file)) {
            return done;
        }
        for (String text : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            JsonNode line = parsed(text);
            if (line != null && settled(line)) {
                done.add(line.path("document").asText());
            }
        }
        byte[] bytes = Files.readAllBytes(file);
        if (bytes.length > 0 && bytes[bytes.length - 1] != '\n') {
            Files.writeString(file, System.lineSeparator(), StandardOpenOption.APPEND);
        }
        return done;
    }

    /**
     * Tells whether a recorded line needs no new reading: the engine answered, or refused the file for good (an
     * unsupported type, or a page over its pixel budget by the recorded error detail), which a rerun would only
     * repeat; any other refusal is read again.
     *
     * @param line the parsed line
     * @return true when the document is read or refused for good
     */
    static boolean settled(JsonNode line) {
        return line.path("answer").isObject() || refusedForGood(line.path("status").asInt(),
            line.path("error").asText(""));
    }

    private static boolean refusedForGood(int status, String detail) {
        return status == UNSUPPORTED || status == UNPROCESSABLE && OVER_BUDGET.matcher(detail).find();
    }

    private static String detail(String body) {
        JsonNode error = parsed(body == null ? "" : body);
        return error == null ? "" : error.path("detail").asText("");
    }

    /**
     * Parses one line of a readings file; a line cut off by an interrupted run gives null.
     *
     * @param text the line
     * @return the parsed line, null when blank or cut off
     */
    static JsonNode parsed(String text) {
        if (text.isBlank()) {
            return null;
        }
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            return null;
        }
    }

    private static List<Job> synthetic(int count) {
        List<Job> jobs = new ArrayList<>();
        DatasetCondition[] conditions = DatasetCondition.values();
        for (int i = 0; i < count; i++) {
            int template = i % SyntheticCertificateFixture.TEMPLATES;
            int round = i / SyntheticCertificateFixture.TEMPLATES;
            DatasetCondition condition = conditions[(i + round) % conditions.length];
            jobs.add(new SyntheticJob(i, template, condition));
        }
        return jobs;
    }

    private static List<Job> personal(Path dir) throws IOException {
        List<Job> jobs = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        try (Stream<Path> people = Files.list(dir)) {
            for (Path person : people.filter(Files::isDirectory).sorted().toList()) {
                if (!person.getFileName().toString().matches("P\\d+")) {
                    continue;
                }
                try (Stream<Path> files = Files.walk(person)) {
                    for (Path path : files.filter(Files::isRegularFile).sorted().toList()) {
                        String name = dir.relativize(path).toString().replace('\\', '/');
                        if (PrivateJob.typeOf(path) == null) {
                            skipped.add(name);
                        } else {
                            jobs.add(new PrivateJob(name, path));
                        }
                    }
                }
            }
        }
        List<String> report = skippedReport(skipped);
        report.forEach(System.out::println);
        Path out = Files.createDirectories(dir.resolve("ml"));
        Files.write(out.resolve("skipped.txt"), report, StandardCharsets.UTF_8);
        return jobs;
    }

    /**
     * Lines naming the files of the private directory the engine does not read, for the log and the console.
     *
     * @param skipped the skipped files, relative to the private directory
     * @return the count line, then one line per file
     */
    static List<String> skippedReport(List<String> skipped) {
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "Dataset: %d files skipped, format not read by the engine",
            skipped.size()));
        skipped.forEach(name -> lines.add("Dataset: skipped " + name));
        return lines;
    }

    /**
     * One document to read.
     */
    private interface Job {

        String document();

        ObjectNode line();

        DatasetCondition.Encoded encoded() throws IOException;
    }

    /**
     * A synthetic certificate; the line carries its truth and its place in the set.
     *
     * @param index     the number of the document
     * @param template  the template
     * @param condition the capture condition
     */
    private record SyntheticJob(int index, int template, DatasetCondition condition) implements Job {

        @Override
        public String document() {
            return String.valueOf(index);
        }

        @Override
        public ObjectNode line() {
            SyntheticCertificateFixture.Sample sample = SyntheticCertificateFixture.sample(template, index);
            ObjectNode line = JSON.createObjectNode();
            line.put("document", document());
            line.put("template", template);
            line.put("kind", sample.kind());
            line.put("condition", condition.name());
            line.put("issuerGroup", sample.issuer().group());
            line.put("dateFormat", sample.dateFormat());
            line.put("pages", sample.pages().size());
            line.set("truth", JSON.valueToTree(sample.fields()));
            return line;
        }

        @Override
        public DatasetCondition.Encoded encoded() {
            return condition.encode(SyntheticCertificateFixture.sample(template, index).pages(), index);
        }
    }

    /**
     * A private file; its line carries only its path relative to the private directory, which stays there.
     *
     * @param document the relative path
     * @param path     the file
     */
    private record PrivateJob(String document, Path path) implements Job {

        @Override
        public ObjectNode line() {
            return JSON.createObjectNode().put("document", document);
        }

        @Override
        public DatasetCondition.Encoded encoded() throws IOException {
            return new DatasetCondition.Encoded(typeOf(path), Files.readAllBytes(path));
        }

        static String typeOf(Path file) {
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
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
    }
}

package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;
import ua.edu.chnu.awards.ocr.fixture.FakeRunnerFixture;

class OcrServerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final EngineInfo ENGINE = new EngineInfo("tesseract", "5.3.4", "ukr+eng", "test");

    @TempDir
    private Path work;

    private final HttpClient client = HttpClient.newHttpClient();
    private OcrServer server;
    private CertificateReader reader;
    private int port;

    @AfterEach
    void stop() {
        server.close();
        client.close();
    }

    @Test
    void ac11_image_answers_200_with_text_words_source_engine_and_time() throws Exception {
        start(Map.of(), new FakeRunnerFixture());

        HttpResponse<String> response = post("image/png", png(200, 100));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).contains("application/json; charset=utf-8");
        JsonNode body = JSON.readTree(response.body());
        assertThat(body.path("source").asText()).isEqualTo("OCR");
        assertThat(body.path("text").asText()).isEqualTo("ПОЧЕСНА ГРАМОТА");
        assertThat(body.path("engine").path("version").asText()).isEqualTo("5.3.4");
        assertThat(body.path("millis").isNumber()).isTrue();
        JsonNode word = body.path("pages").get(0).path("words").get(0);
        assertThat(word.path("confidence").asDouble()).isEqualTo(0.965);
        assertThat(word.path("box").path("width").asInt()).isEqualTo(200);
        try (var jobs = Files.list(work)) {
            assertThat(jobs).isEmpty();
        }
    }

    @Test
    void ac12_pdf_goes_through_the_pdf_reader() throws Exception {
        start(Map.of(), new FakeRunnerFixture()
                .on("pdfinfo", (command, dir) -> "Pages: 1\n")
                .on("pdftotext", (command, dir) -> "Текстовий шар документа з достатньою кількістю літер"));

        JsonNode body = JSON.readTree(post("application/pdf", "%PDF-1.7".getBytes(StandardCharsets.US_ASCII))
                .body());

        assertThat(body.path("source").asText()).isEqualTo("TEXT_LAYER");
        assertThat(body.path("confidence").asDouble()).isEqualTo(1.0);
    }

    @Test
    void ac13_limits_answer_413_415_and_422() throws Exception {
        start(Map.of("OCR_MAX_BYTES", "1000", "OCR_MAX_PIXELS", "10000"), new FakeRunnerFixture());

        assertThat(post("image/png", new byte[1001]).statusCode()).isEqualTo(413);
        assertThat(post("image/gif", png(10, 10)).statusCode()).isEqualTo(415);
        assertThat(post("image/jpeg", png(10, 10)).statusCode()).isEqualTo(415);
        assertThat(post("image/png", "GIF89a".getBytes(StandardCharsets.US_ASCII)).statusCode()).isEqualTo(415);
        HttpResponse<String> bomb = post("image/png", png(200, 100));
        assertThat(bomb.statusCode()).isEqualTo(422);
        assertThat(JSON.readTree(bomb.body()).path("code").asText()).isEqualTo("unreadable");
        assertThat(post("image/png", new byte[0]).statusCode()).isEqualTo(422);
    }

    @Test
    void ac13_a_chunked_body_over_the_limit_answers_413() throws Exception {
        start(Map.of("OCR_MAX_BYTES", "1000"), new FakeRunnerFixture());
        HttpRequest request = HttpRequest.newBuilder(uri("/v1/read")).header("Content-Type", "image/png")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(new byte[5000])))
                .build();

        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(413);
    }

    @Test
    void ac1_a_declared_body_over_the_limit_is_drained_and_answered_413() throws Exception {
        start(Map.of(), new FakeRunnerFixture());

        for (int attempt = 0; attempt < 10; attempt++) {
            assertThat(post("image/png", new byte[10 * 1024 * 1024 + 1]).statusCode()).isEqualTo(413);
        }
        assertThat(client.send(HttpRequest.newBuilder(uri("/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
    }

    @Test
    void ac2_a_body_declared_over_the_drain_cap_is_refused_without_reading_it() throws Exception {
        start(Map.of("OCR_MAX_BYTES", "1000"), new FakeRunnerFixture());

        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(5000);
            String head = "POST /v1/read HTTP/1.1\r\nHost: localhost\r\nContent-Type: image/png\r\n"
                    + "Content-Length: 1000000\r\n\r\n";
            socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            String status = new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);

            assertThat(status).startsWith("HTTP/1.1 413");
        }
    }

    @Test
    void ac13_engine_timeout_answers_504() throws Exception {
        start(Map.of(), new FakeRunnerFixture().on("tesseract", (command, dir) -> {
            throw ReadFailure.timeout();
        }));

        assertThat(post("image/png", png(20, 20)).statusCode()).isEqualTo(504);
    }

    @Test
    void ac13_with_the_queue_full_the_next_request_gets_503_at_once() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        start(Map.of("OCR_QUEUE", "1"), new FakeRunnerFixture().on("tesseract", (command, dir) -> {
            started.countDown();
            release.await(10, TimeUnit.SECONDS);
            throw ReadFailure.unreadable("released");
        }));
        List<CompletableFuture<HttpResponse<String>>> pending = new ArrayList<>();
        pending.add(postAsync(png(20, 20)));
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        pending.add(postAsync(png(20, 20)));
        while (reader.admitted() < 2) {
            Thread.onSpinWait();
        }

        HttpResponse<String> refused = post("image/png", png(20, 20));

        assertThat(refused.statusCode()).isEqualTo(503);
        assertThat(JSON.readTree(refused.body()).path("code").asText()).isEqualTo("busy");
        assertThat(post("image/png", new byte[10 * 1024 * 1024 + 1]).statusCode()).isEqualTo(413);
        release.countDown();
        for (CompletableFuture<HttpResponse<String>> request : pending) {
            assertThat(request.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(422);
        }
    }

    @Test
    void ac14_health_reports_ready_with_the_engine() throws Exception {
        start(Map.of(), new FakeRunnerFixture());

        HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.body());
        assertThat(body.path("status").asText()).isEqualTo("UP");
        assertThat(body.path("engine").path("languages").asText()).isEqualTo("ukr+eng");
        assertThat(body.path("jobs").asInt()).isZero();
    }

    @Test
    void read_only_accepts_post() throws Exception {
        start(Map.of(), new FakeRunnerFixture());

        HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/v1/read")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.headers().firstValue("Allow")).contains("POST");
    }

    @Test
    void other_paths_answer_404_and_health_only_accepts_get() throws Exception {
        start(Map.of(), new FakeRunnerFixture());

        assertThat(client.send(HttpRequest.newBuilder(uri("/v1/readx")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
        assertThat(client.send(HttpRequest.newBuilder(uri("/health/x")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(404);
        assertThat(client.send(HttpRequest.newBuilder(uri("/health")).POST(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(405);
    }

    @Test
    void an_unexpected_failure_answers_500_json() throws Exception {
        start(Map.of(), new FakeRunnerFixture().on("tesseract", (command, dir) -> {
            throw new NumberFormatException("bad cell");
        }));

        HttpResponse<String> response = post("image/png", png(20, 20));

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(JSON.readTree(response.body()).path("code").asText()).isEqualTo("internal");
    }

    @Test
    void a_missing_work_directory_answers_503() throws Exception {
        start(Map.of(), new FakeRunnerFixture(), work.resolve("missing"));

        assertThat(post("image/png", png(20, 20)).statusCode()).isEqualTo(503);
    }

    private void start(Map<String, String> env, CommandRunner runner) throws Exception {
        start(env, runner, work);
    }

    private void start(Map<String, String> env, CommandRunner runner, Path workRoot) throws Exception {
        EngineLimits limits = EngineLimits.fromEnvironment(env);
        reader = new CertificateReader(limits, runner, ENGINE, workRoot);
        server = new OcrServer(0, reader, ENGINE, limits.maxBytes());
        port = server.start();
    }

    private HttpResponse<String> post(String type, byte[] body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri("/v1/read")).timeout(Duration.ofSeconds(20))
                .header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private CompletableFuture<HttpResponse<String>> postAsync(byte[] body) {
        HttpRequest request = HttpRequest.newBuilder(uri("/v1/read")).header("Content-Type", "image/png")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static byte[] png(int width, int height) {
        return ConditionFixture.png(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB));
    }
}

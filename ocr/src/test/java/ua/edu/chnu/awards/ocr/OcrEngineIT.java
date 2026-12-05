package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.zip.CRC32;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.ocr.bench.CerMetric;
import ua.edu.chnu.awards.ocr.fixture.CertificateFixture;
import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;
import ua.edu.chnu.awards.ocr.fixture.OcrContainerFixture;
import ua.edu.chnu.awards.ocr.fixture.PdfFixture;

class OcrEngineIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static GenericContainer<?> engine;

    @BeforeAll
    static void start() {
        engine = OcrContainerFixture.engine();
        engine.start();
    }

    @AfterAll
    static void stop() {
        engine.stop();
    }

    @Test
    void ac11_png_certificate_is_read_with_words_confidence_and_engine() throws Exception {
        CertificateFixture.Rendered page = CertificateFixture.render(CertificateFixture.certificate(0, 1));
        byte[] png = ConditionFixture.png(ConditionFixture.scan(page.image(), 1));

        HttpResponse<String> response = OcrContainerFixture.read(engine, "image/png", png);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.body());
        assertThat(body.path("source").asText()).isEqualTo("OCR");
        assertThat(body.path("engine").path("name").asText()).isEqualTo("tesseract");
        assertThat(body.path("engine").path("version").asText()).startsWith("5.");
        assertThat(body.path("engine").path("languages").asText()).isEqualTo("ukr+eng");
        assertThat(body.path("engine").path("languageData").asText()).contains("ukr");
        assertThat(body.path("millis").asLong()).isPositive();
        JsonNode words = body.path("pages").get(0).path("words");
        assertThat(words.size()).isGreaterThan(10);
        assertThat(words.get(0).path("confidence").asDouble()).isBetween(0.0, 1.0);
        assertThat(words.get(0).path("box").path("width").asInt()).isPositive();
        assertThat(CerMetric.cer(page.truth(), body.path("text").asText())).isLessThan(0.1);
    }

    @Test
    void ac11_jpeg_photo_is_read() throws Exception {
        CertificateFixture.Rendered page = CertificateFixture.render(CertificateFixture.certificate(1, 2));
        byte[] jpeg = ConditionFixture.jpeg(ConditionFixture.photo(page.image(), 2), 0.8f);

        HttpResponse<String> response = OcrContainerFixture.read(engine, "image/jpeg", jpeg);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(response.body()).path("text").asText()).isNotBlank();
    }

    @Test
    void ac12_text_layer_pdf_is_taken_from_the_layer_with_confidence_one() throws Exception {
        byte[] pdf = PdfFixture.textPdf(List.of("ПОЧЕСНА ГРАМОТА", "Міністерство освіти і науки України",
                "нагороджується Коваленко Олена Петрівна", "15 березня 2024 р."));

        HttpResponse<String> response = OcrContainerFixture.read(engine, "application/pdf", pdf);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.body());
        assertThat(body.path("source").asText()).isEqualTo("TEXT_LAYER");
        assertThat(body.path("confidence").asDouble()).isEqualTo(1.0);
        assertThat(body.path("text").asText()).contains("ПОЧЕСНА ГРАМОТА").contains("Міністерство освіти");
    }

    @Test
    void ac12_scanned_pdf_reads_only_the_first_two_pages() throws Exception {
        List<BufferedImage> pages = List.of(
                CertificateFixture.render(CertificateFixture.certificate(2, 1)).image(),
                CertificateFixture.render(CertificateFixture.certificate(4, 1)).image(),
                CertificateFixture.render(CertificateFixture.certificate(5, 1)).image());

        HttpResponse<String> response = OcrContainerFixture.read(engine, "application/pdf",
                PdfFixture.scannedPdf(pages));

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.body());
        assertThat(body.path("source").asText()).isEqualTo("OCR");
        assertThat(body.path("pages").size()).isEqualTo(2);
        assertThat(body.path("pages").get(1).path("width").asInt()).isGreaterThan(2000);
    }

    @Test
    void ac13_decompression_bomb_is_refused_within_two_seconds_and_the_engine_stays_up() throws Exception {
        long started = System.nanoTime();

        HttpResponse<String> response = OcrContainerFixture.read(engine, "image/png", pngHeader(15_000, 15_000));

        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        assertThat(health().statusCode()).isEqualTo(200);
    }

    @Test
    void ac13_over_ten_megabytes_unknown_type_and_garbage_are_refused() throws Exception {
        assertThat(OcrContainerFixture.read(engine, "image/png", new byte[10 * 1024 * 1024 + 1]).statusCode())
                .isEqualTo(413);
        assertThat(OcrContainerFixture.read(engine, "text/plain", "hello".getBytes(StandardCharsets.UTF_8))
                .statusCode()).isEqualTo(415);
        byte[] broken = pngHeader(800, 600);
        assertThat(OcrContainerFixture.read(engine, "image/png", broken).statusCode()).isEqualTo(422);
        assertThat(OcrContainerFixture.read(engine, "application/pdf",
                "%PDF-1.7 not really".getBytes(StandardCharsets.US_ASCII)).statusCode()).isEqualTo(422);
        assertThat(health().statusCode()).isEqualTo(200);
    }

    @Test
    void ac14_container_runs_as_non_root_on_a_read_only_root() throws Exception {
        assertThat(engine.execInContainer("id", "-u").getStdout().strip()).isEqualTo("1000");
        assertThat(engine.execInContainer("touch", "/opt/ocr/probe").getExitCode()).isNotZero();
        assertThat(engine.execInContainer("touch", "/tmp/probe").getExitCode()).isZero();
        JsonNode health = JSON.readTree(health().body());
        assertThat(health.path("status").asText()).isEqualTo("UP");
    }

    @Test
    void ac3_the_answer_names_the_shipped_kind_model() throws Exception {
        CertificateFixture.Rendered page = CertificateFixture.render(CertificateFixture.certificate(0, 1));

        HttpResponse<String> response = OcrContainerFixture.read(engine, "image/png",
                ConditionFixture.png(ConditionFixture.scan(page.image(), 1)));

        JsonNode body = JSON.readTree(response.body());
        assertThat(body.path("engine").path("kindModel").asText()).matches("[0-9a-f]{16}");
        assertThat(JSON.readTree(health().body()).path("engine").path("kindModel").asText())
                .isEqualTo(body.path("engine").path("kindModel").asText());
        JsonNode kind = body.path("kind");
        if (!kind.isMissingNode()) {
            assertThat(kind.path("probability").asDouble()).isBetween(0.0, 1.0);
            assertThat(kind.path("page").asInt()).isEqualTo(1);
            assertThat(kind.path("box").path("height").asInt()).isPositive();
        }
    }

    private static HttpResponse<String> health() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(OcrContainerFixture.uri(engine, "/health")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    private static byte[] pngHeader(int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        ByteBuffer ihdr = ByteBuffer.allocate(17).put("IHDR".getBytes(StandardCharsets.US_ASCII))
                .putInt(width).putInt(height).put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        out.writeBytes(ByteBuffer.allocate(4).putInt(13).array());
        out.writeBytes(ihdr.array());
        CRC32 crc = new CRC32();
        crc.update(ihdr.array());
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
        out.writeBytes(new byte[] {0, 0, 0, 4, 'I', 'D', 'A', 'T', 1, 2, 3, 4, 0, 0, 0, 0});
        return out.toByteArray();
    }
}

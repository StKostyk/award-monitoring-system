package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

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

class PreprocessIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long DEADLINE_MILLIS = 25_000;
    private static GenericContainer<?> engine;

    @BeforeAll
    static void start() {
        engine = OcrContainerFixture.engine(Map.of("OCR_PREPROCESS", "true"));
        engine.start();
    }

    @AfterAll
    static void stop() {
        engine.stop();
    }

    @Test
    void ac11_a_certificate_skewed_by_10_degrees_is_straightened_before_reading() throws Exception {
        CertificateFixture.Rendered page = CertificateFixture.render(CertificateFixture.certificate(0, 1));
        byte[] jpeg = ConditionFixture.jpeg(ConditionFixture.skewedScan(page.image(), 10, 3), 0.85f);

        HttpResponse<String> response = OcrContainerFixture.read(engine, "image/jpeg", jpeg);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.body());
        assertThat(CerMetric.cer(page.truth(), body.path("text").asText())).isLessThan(0.1);
        assertThat(body.path("millis").asLong()).isLessThan(DEADLINE_MILLIS);
    }

    @Test
    void ac11_a_skewed_scanned_pdf_page_is_straightened_and_a_text_layer_is_untouched() throws Exception {
        CertificateFixture.Rendered page = CertificateFixture.render(CertificateFixture.certificate(2, 1));
        byte[] scanned = PdfFixture.scannedPdf(List.of(ConditionFixture.skewedScan(page.image(), -12, 4)));
        byte[] layer = PdfFixture.textPdf(List.of("ПОЧЕСНА ГРАМОТА", "Міністерство освіти і науки України"));

        JsonNode read = JSON.readTree(OcrContainerFixture.read(engine, "application/pdf", scanned).body());
        JsonNode text = JSON.readTree(OcrContainerFixture.read(engine, "application/pdf", layer).body());

        assertThat(CerMetric.cer(page.truth(), read.path("text").asText())).isLessThan(0.1);
        assertThat(text.path("source").asText()).isEqualTo("TEXT_LAYER");
        assertThat(text.path("text").asText()).contains("ПОЧЕСНА ГРАМОТА");
    }

    @Test
    void ac1_1_the_answer_names_the_applied_angle_and_gray_range_per_raster_page_only() throws Exception {
        CertificateFixture.Rendered page = CertificateFixture.render(CertificateFixture.certificate(0, 1));
        byte[] jpeg = ConditionFixture.jpeg(ConditionFixture.skewedScan(page.image(), 10, 3), 0.85f);
        byte[] layer = PdfFixture.textPdf(List.of("ПОЧЕСНА ГРАМОТА", "Міністерство освіти і науки України"));

        JsonNode scanned = JSON.readTree(OcrContainerFixture.read(engine, "image/jpeg", jpeg).body());
        JsonNode text = JSON.readTree(OcrContainerFixture.read(engine, "application/pdf", layer).body());

        JsonNode first = scanned.path("pages").get(0);
        assertThat(Math.abs(first.path("angle").asDouble())).isCloseTo(10, within(1.0));
        assertThat(first.path("grayRange").asDouble()).isBetween(0.0, 1.0);
        assertThat(text.path("pages").get(0).has("angle")).isFalse();
        assertThat(text.path("pages").get(0).has("grayRange")).isFalse();
    }
}

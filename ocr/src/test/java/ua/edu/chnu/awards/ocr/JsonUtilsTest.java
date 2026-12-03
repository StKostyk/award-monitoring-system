package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class JsonUtilsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void escapes_quotes_backslashes_and_control_characters() throws Exception {
        String raw = "a\"b\\c\nd\re\tf\fg\u0001h ї";

        assertThat(JSON.readTree(JsonUtils.quote(raw)).asText()).isEqualTo(raw);
    }

    @Test
    void ac11_result_has_text_pages_words_and_engine() throws Exception {
        OcrPage first = OcrPage.recognised(1, new PixelSize(10, 20), "один",
                List.of(new OcrWord("один", 0.5, 1, 2, 3, 4)));
        OcrPage second = new OcrPage(2, 0, 0, "два", 1, List.of());
        ReadResult result = ReadResult.of(ReadResult.SOURCE_OCR, List.of(first, second), 42,
                new EngineInfo("tesseract", "5.3.4", "ukr+eng", "1:4.1.0-2"));

        JsonNode json = JSON.readTree(JsonUtils.result(result));

        assertThat(json.path("text").asText()).isEqualTo("один\fдва");
        assertThat(json.path("confidence").asDouble()).isEqualTo(0.75);
        assertThat(json.path("millis").asLong()).isEqualTo(42);
        assertThat(json.path("pages").size()).isEqualTo(2);
        assertThat(json.path("pages").get(0).path("words").get(0).path("box").path("height").asInt()).isEqualTo(4);
        assertThat(json.path("engine").path("languageData").asText()).isEqualTo("1:4.1.0-2");
    }

    @Test
    void ac1_1_a_preprocessed_page_carries_angle_and_gray_range_and_a_text_layer_page_neither() throws Exception {
        OcrPage scanned = OcrPage.recognised(1, new PixelSize(10, 20), "один", List.of())
                .withFeatures(new PageFeatures(-9.25, 0.3137));
        OcrPage layer = new OcrPage(2, 0, 0, "два", 1, List.of());
        ReadResult result = ReadResult.of(ReadResult.SOURCE_OCR, List.of(scanned, layer), 1,
                new EngineInfo("tesseract", "5.3.4", "ukr+eng", "1:4.1.0-2"));

        JsonNode pages = JSON.readTree(JsonUtils.result(result)).path("pages");

        assertThat(pages.get(0).path("angle").asDouble()).isEqualTo(-9.25);
        assertThat(pages.get(0).path("grayRange").asDouble()).isEqualTo(0.3137);
        assertThat(pages.get(1).has("angle")).isFalse();
        assertThat(pages.get(1).has("grayRange")).isFalse();
    }

    @Test
    void error_has_status_code_and_detail() throws Exception {
        JsonNode json = JSON.readTree(JsonUtils.error(ReadFailure.tooLarge(10)));

        assertThat(json.path("status").asInt()).isEqualTo(413);
        assertThat(json.path("code").asText()).isEqualTo("too-large");
        assertThat(json.path("detail").asText()).contains("10 bytes");
    }

    @Test
    void a_page_without_words_has_confidence_zero() {
        assertThat(OcrPage.recognised(1, new PixelSize(1, 1), "", List.of()).confidence()).isZero();
        assertThat(ReadResult.of(ReadResult.SOURCE_OCR, List.of(), 0, null).confidence()).isZero();
    }
}

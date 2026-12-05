package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.support.FakeOcrEngineFixture;

class HttpOcrEngineTest {

    private static final byte[] PNG = "\u0089PNG".getBytes(StandardCharsets.ISO_8859_1);

    private final FakeOcrEngineFixture fake = new FakeOcrEngineFixture();
    private final HttpClient client = HttpClient.newHttpClient();
    private final HttpOcrEngine engine = engine(fake.url());

    @AfterEach
    void stop() {
        fake.close();
        client.close();
    }

    @Test
    void ac2_2_aReadingIsMappedWithItsTypeSent() {
        OcrReading reading = engine.read(PNG, "image/png");

        assertThat(reading.source()).isEqualTo("OCR");
        assertThat(reading.text()).startsWith("Міністерство освіти і науки України\nПОЧЕСНА ГРАМОТА");
        assertThat(reading.confidence()).isEqualTo(0.8612);
        assertThat(reading.pages()).isEqualTo(1);
        assertThat(reading.millis()).isEqualTo(6400);
        assertThat(reading.engine()).containsEntry("version", "5.3.4").containsEntry("languages", "ukr+eng");
        assertThat(fake.reads()).containsExactly("image/png");
    }

    @Test
    void ac3_4_eachLineCarriesTheMeanConfidenceOfItsWords() {
        fake.answer(HttpStatus.OK.value(), """
            {"source":"OCR","text":"ПОЧЕСНА ГРАМОТА\\n\\nНаказ від\\fдруга","confidence":0.8,"millis":1,
             "engine":{},"pages":[{"confidence":0.8,"words":[{"text":"ПОЧЕСНА","confidence":0.9},
             {"text":"ГРАМОТА","confidence":0.7},{"text":"Наказ","confidence":0.6}]},
             {"confidence":0.5,"words":[]}]}""");

        OcrReading reading = engine.read(PNG, "image/png");

        assertThat(reading.lines()).extracting(OcrReading.Line::text)
            .containsExactly("ПОЧЕСНА ГРАМОТА", "Наказ від", "друга");
        assertThat(reading.lines()).extracting(OcrReading.Line::confidence)
            .containsExactly(0.8, 0.7, 0.5);
        assertThat(reading.lines()).extracting(OcrReading.Line::page).containsExactly(1, 1, 2);
        assertThat(OcrReading.of("TEXT_LAYER", "a\fb\n\fc", 1, 3, 1, Map.of()).lines())
            .extracting(OcrReading.Line::page).containsExactly(1, 2, 3);
    }

    @Test
    void ac1_1_theAngleAndGrayRangeOfEachPreprocessedPageAreKept() {
        fake.answer(HttpStatus.OK.value(), """
            {"source":"OCR","text":"a\\fb\\fc","confidence":0.8,"millis":1,"engine":{},
             "pages":[{"confidence":0.8,"angle":-9.5,"grayRange":0.31,"words":[]},
             {"confidence":0.7,"words":[]},{"confidence":0.6,"angle":0.0,"grayRange":0.97,"words":[]}]}""");

        OcrReading reading = engine.read(PNG, "image/png");

        assertThat(reading.pageFeatures()).containsExactly(new OcrReading.PageFeatures(1, -9.5, 0.31),
            new OcrReading.PageFeatures(3, 0.0, 0.97));
        assertThat(OcrReading.of("TEXT_LAYER", "a", 1, 1, 1, Map.of()).pageFeatures()).isEmpty();
    }

    @Test
    void ac3_theKindFromTheImageAndTheModelVersionAreKept() {
        fake.answer(HttpStatus.OK.value(), """
            {"source":"OCR","text":"a","confidence":0.8,"millis":1,
             "engine":{"name":"tesseract","version":"5.3.4","languages":"ukr+eng","languageData":"best 4.1.0",
                       "kindModel":"0123456789abcdef"},
             "kind":{"value":"диплом","probability":0.97,"page":1,"box":{"left":1,"top":2,"width":3,"height":4}},
             "pages":[{"confidence":0.8,"words":[]}]}""");

        OcrReading reading = engine.read(PNG, "image/png");

        assertThat(reading.kind()).isEqualTo(new OcrReading.Kind("диплом", 0.97));
        assertThat(reading.engine()).containsEntry("kindModel", "0123456789abcdef")
            .containsEntry("languageData", "best 4.1.0");
        fake.answer(HttpStatus.OK.value(), """
            {"source":"OCR","text":"a","confidence":0.8,"millis":1,"engine":{},"kind":{"value":"x","probability":2},
             "pages":[]}""");
        OcrReading invalid = engine.read(PNG, "image/png");
        assertThat(invalid.kind()).isNull();
        assertThat(invalid.engine()).doesNotContainKeys("kindModel", "languageData");
    }

    @Test
    void ac2_4_busyAndTimeoutAreWorthARetryAndRefusalsAreNot() {
        fake.answer(HttpStatus.SERVICE_UNAVAILABLE.value(), "{\"code\":\"busy\"}");
        assertThatThrownBy(() -> engine.read(PNG, "image/png")).isInstanceOf(OcrUnavailableException.class)
            .hasMessageContaining("busy");
        fake.answer(HttpStatus.GATEWAY_TIMEOUT.value(), "{\"code\":\"timeout\"}");
        assertThatThrownBy(() -> engine.read(PNG, "image/png")).isInstanceOf(OcrUnavailableException.class);

        fake.answer(HttpStatus.UNPROCESSABLE_ENTITY.value(), "{\"code\":\"unreadable\"}");
        assertThatThrownBy(() -> engine.read(PNG, "image/png")).isInstanceOfSatisfying(OcrRejectedException.class,
            e -> assertThat(e.getCode()).isEqualTo("unreadable"));
        fake.answer(HttpStatus.PAYLOAD_TOO_LARGE.value(), "not json");
        assertThatThrownBy(() -> engine.read(PNG, "image/png")).isInstanceOfSatisfying(OcrRejectedException.class,
            e -> assertThat(e.getCode()).isEqualTo("unknown"));
        fake.answer(HttpStatus.OK.value(), "{broken");
        assertThatThrownBy(() -> engine.read(PNG, "image/png")).isInstanceOfSatisfying(OcrRejectedException.class,
            e -> assertThat(e.getCode()).isEqualTo("invalid-answer"));
    }

    @Test
    void ac2_4_ac2_9_anUnreachableEngineIsUnavailableAndNotReady() {
        HttpOcrEngine gone = engine(URI.create("http://127.0.0.1:1"));

        assertThatThrownBy(() -> gone.read(PNG, "image/png")).isInstanceOf(OcrUnavailableException.class);
        assertThat(gone.isReady()).isFalse();
    }

    @Test
    void ac2_9_theHealthComponentIsDegradedWhileTheEngineIsDownAndUpOtherwise() {
        OcrHealthIndicator indicator = new OcrHealthIndicator(engine);
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);

        fake.healthy(false);

        assertThat(indicator.health().getStatus()).isEqualTo(OcrHealthIndicator.DEGRADED);
    }

    private HttpOcrEngine engine(URI url) {
        return new HttpOcrEngine(client, OcrPropertiesHelper.at(true, url), new ObjectMapper());
    }
}

package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.offset;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.ocr.fixture.CertificateFixture;

class KindRecognitionTest {

    private static final int PAGE_WIDTH = 1240;
    private static final int PAGE_HEIGHT = 1754;
    private static final int KIND_TOP = 300;
    private static final int KIND_SIZE = 150;
    private static final double TOLERANCE = 1e-9;

    private final TextBands bands = new TextBands();
    private final KindFeatures features = new KindFeatures();

    @Test
    void ac2_the_tallest_band_is_the_large_kind_word_above_smaller_lines() {
        Page page = page(Color.BLACK, Color.WHITE);

        List<TextBands.Box> found = bands.find(page.image());

        assertThat(found).isNotEmpty().hasSizeLessThanOrEqualTo(TextBands.MAX_BANDS);
        TextBands.Box first = found.getFirst();
        Rectangle band = new Rectangle(first.left(), first.top(), first.width(), first.height());
        Rectangle word = page.word();
        Rectangle overlap = band.intersection(word);
        assertThat((double) overlap.width * overlap.height).isGreaterThan(0.7 * word.width * word.height);
        assertThat(first.height()).isLessThan(2 * word.height);
    }

    @Test
    void ac2_a_blank_or_tiny_page_has_no_bands() {
        BufferedImage blank = new BufferedImage(PAGE_WIDTH, PAGE_HEIGHT, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = blank.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, PAGE_WIDTH, PAGE_HEIGHT);
        g.dispose();

        assertThat(bands.find(blank)).isEmpty();
        assertThat(bands.find(new BufferedImage(5, 5, BufferedImage.TYPE_BYTE_GRAY))).isEmpty();
    }

    @Test
    void ac2_features_have_the_declared_length_and_ignore_the_text_polarity() {
        Page dark = page(Color.BLACK, Color.WHITE);
        Page light = page(Color.WHITE, Color.BLACK);
        TextBands.Box box = new TextBands.Box(dark.word().x, dark.word().y, dark.word().width, dark.word().height);

        double[] onLight = features.of(dark.image(), box);
        double[] onDark = features.of(light.image(), box);

        assertThat(onLight).hasSize(KindFeatures.LENGTH);
        assertThat(Arrays.stream(onLight).allMatch(Double::isFinite)).isTrue();
        for (int i = 0; i < KindFeatures.LENGTH; i++) {
            assertThat(onDark[i]).as("feature %d", i).isCloseTo(onLight[i], offset(1e-6));
        }
        assertThat(onLight[KindFeatures.LENGTH - KindFeatures.GEOMETRY])
                .isCloseTo(Math.log((double) box.width() / box.height()), offset(1e-12));
    }

    @Test
    void ac2_the_model_answers_the_most_probable_kind_over_the_bands_above_the_threshold() {
        KindModel model = KindModel.parse(modelJson(1, "logistic", KindFeatures.LENGTH, 0.6));
        double[] diploma = new double[KindFeatures.LENGTH];
        diploma[0] = 3;
        double[] other = new double[KindFeatures.LENGTH];
        other[1] = 3;

        KindModel.Answer answer = model.answer(List.of(other, diploma)).orElseThrow();

        assertThat(answer.band()).isEqualTo(1);
        assertThat(answer.kind()).isEqualTo("диплом");
        double[] p = model.probabilities(diploma);
        assertThat(p[0] + p[1] + p[2]).isCloseTo(1, offset(TOLERANCE));
        assertThat(answer.probability()).isCloseTo(model.calibrate(p[0]), offset(TOLERANCE));
        assertThat(model.answer(List.of(other))).isEmpty();
        assertThat(model.answer(List.of())).isEmpty();
        assertThat(model.fingerprint()).hasSize(16);
        assertThat(model.classes()).containsExactly("диплом", "грамота", "other");
    }

    @Test
    void ac2_a_model_file_that_does_not_match_the_code_is_refused() {
        assertThatThrownBy(() -> KindModel.parse(modelJson(2, "logistic", KindFeatures.LENGTH, 0.6)))
                .hasMessageContaining("version");
        assertThatThrownBy(() -> KindModel.parse(modelJson(1, "forest", KindFeatures.LENGTH, 0.6)))
                .hasMessageContaining("family");
        assertThatThrownBy(() -> KindModel.parse(modelJson(1, "logistic", KindFeatures.LENGTH - 1, 0.6)))
                .hasMessageContaining("features");
        assertThatThrownBy(() -> KindModel.parse(modelJson(1, "logistic", KindFeatures.LENGTH, 0)))
                .hasMessageContaining("threshold");
        assertThatThrownBy(() -> KindModel.parse("[1]")).hasMessageContaining("root");
        assertThatThrownBy(() -> KindModel.parse("{\"version\":")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ac2_the_recognizer_is_off_without_a_model_or_a_preprocessed_page() {
        Page page = page(Color.BLACK, Color.WHITE);

        assertThat(KindRecognizer.off().recognise(page.image())).isEmpty();
        assertThat(KindRecognizer.off().version()).isEqualTo(KindRecognizer.OFF);
        assertThat(KindRecognizer.fromClasspath(false).version()).isEqualTo(KindRecognizer.OFF);
        KindRecognizer recognizer = KindRecognizer.of(KindModel.parse(modelJson(1, "logistic", KindFeatures.LENGTH,
                0.01)));
        assertThat(recognizer.recognise(null)).isEmpty();
        KindFinding finding = recognizer.recognise(page.image()).orElseThrow();
        assertThat(finding.page()).isEqualTo(1);
        assertThat(recognizer.version()).hasSize(16);
    }

    @Test
    void ac5_the_shipped_model_loads_and_gives_the_probabilities_of_the_python_study() throws Exception {
        KindRecognizer shipped = KindRecognizer.fromClasspath(true);
        KindModel model;
        try (InputStream in = KindRecognizer.class.getResourceAsStream(KindRecognizer.RESOURCE)) {
            model = KindModel.parse(new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8));
        }
        Map<?, ?> fixed;
        try (InputStream in = getClass().getResourceAsStream("/kind/kind-fixed-rows.json")) {
            fixed = (Map<?, ?>) JsonReader.parse(new String(Objects.requireNonNull(in).readAllBytes(),
                    StandardCharsets.UTF_8));
        }

        assertThat(shipped.version()).isEqualTo(model.fingerprint()).matches("[0-9a-f]{16}");
        for (Object entry : (List<?>) fixed.get("rows")) {
            double[] values = ((List<?>) ((Map<?, ?>) entry).get("features")).stream()
                    .mapToDouble(value -> (Double) value).toArray();
            double[] expected = ((List<?>) ((Map<?, ?>) entry).get("probabilities")).stream()
                    .mapToDouble(value -> (Double) value).toArray();
            double[] actual = model.probabilities(values);
            for (int k = 0; k < expected.length; k++) {
                assertThat(actual[k]).isCloseTo(expected[k], offset(TOLERANCE));
            }
        }
    }

    @Test
    void ac2_the_preprocessor_answers_the_kind_of_a_straightened_page_and_none_when_off() throws Exception {
        Path dir = Files.createTempDirectory("kind-pre");
        Page page = page(Color.BLACK, Color.WHITE);
        ImageIO.write(page.image(), "png", dir.resolve("page.png").toFile());
        KindRecognizer recognizer = KindRecognizer.of(KindModel.parse(modelJson(1, "logistic", KindFeatures.LENGTH,
                0.01)));
        Instant deadline = Instant.now().plusSeconds(30);

        Preprocessor.Prepared on = new Preprocessor(true).prepare(dir, "page.png", deadline, recognizer);
        Preprocessor.Prepared off = new Preprocessor(true).prepare(dir, "page.png", deadline);

        assertThat(on.kind()).isNotNull();
        assertThat(off.kind()).isNull();
        assertThat(new Preprocessor(true).straightened(dir.resolve("page.png"))).isPresent();
        assertThat(new Preprocessor(true).straightened(dir.resolve("missing.webp"))).isEmpty();
    }

    @Test
    void json_reader_reads_objects_arrays_strings_numbers_and_literals() {
        Object value = JsonReader.parse(" {\"a\": [1, -2.5e1, true, false, null], \"b\": \"x\\\"y\\u0410\\n\","
                + " \"c\": {}, \"d\": []} ");

        assertThat(value).isEqualTo(Map.of("a", Arrays.asList(1.0, -25.0, true, false, null),
                "b", "x\"yА\n", "c", Map.of(), "d", List.of()));
        assertThatThrownBy(() -> JsonReader.parse("{\"a\":1} x")).hasMessageContaining("trailing");
        assertThatThrownBy(() -> JsonReader.parse("\"open")).hasMessageContaining("unterminated");
        assertThatThrownBy(() -> JsonReader.parse("tru")).hasMessageContaining("literal");
        assertThatThrownBy(() -> JsonReader.parse("{\"a\" 1}")).hasMessageContaining("expected");
        assertThatThrownBy(() -> JsonReader.parse("-")).hasMessageContaining("number");
        assertThatThrownBy(() -> JsonReader.parse("")).hasMessageContaining("end");
    }

    private static Page page(Color ink, Color paper) {
        BufferedImage image = new BufferedImage(PAGE_WIDTH, PAGE_HEIGHT, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(paper);
        g.fillRect(0, 0, PAGE_WIDTH, PAGE_HEIGHT);
        g.setColor(ink);
        Font kind = CertificateFixture.font("NotoSerif-Bold").deriveFont((float) KIND_SIZE);
        String word = "ДИПЛОМ";
        FontRenderContext context = g.getFontRenderContext();
        Rectangle bounds = kind.createGlyphVector(context, word).getPixelBounds(context, 0, 0);
        int x = (PAGE_WIDTH - bounds.width) / 2 - bounds.x;
        g.setFont(kind);
        g.drawString(word, x, KIND_TOP - bounds.y);
        Font body = CertificateFixture.font("NotoSerif-Regular").deriveFont(36f);
        g.setFont(body);
        for (int line = 0; line < 8; line++) {
            g.drawString("нагороджується за перше місце у змаганнях", 150, 700 + line * 70);
        }
        g.dispose();
        return new Page(image, new Rectangle(x + bounds.x, KIND_TOP, bounds.width, bounds.height));
    }

    private static String modelJson(int version, String family, int length, double threshold) {
        String zeros = IntStream.range(0, KindFeatures.LENGTH).mapToObj(i -> "0").collect(Collectors.joining(","));
        String ones = IntStream.range(0, KindFeatures.LENGTH).mapToObj(i -> "1").collect(Collectors.joining(","));
        String diploma = IntStream.range(0, KindFeatures.LENGTH).mapToObj(i -> i == 0 ? "2" : "0")
                .collect(Collectors.joining(","));
        String other = IntStream.range(0, KindFeatures.LENGTH).mapToObj(i -> i == 1 ? "2" : "0")
                .collect(Collectors.joining(","));
        return String.format(Locale.ROOT, "{\"version\":%d,\"family\":\"%s\",\"features\":{\"height\":32,"
                + "\"width\":128,\"cell\":8,\"bins\":9,\"block\":2,\"geometry\":4,\"length\":%d},\"bands\":3,"
                + "\"classes\":[\"диплом\",\"грамота\",\"other\"],\"other\":\"other\",\"mean\":[%s],"
                + "\"scale\":[%s],\"coefficients\":[[%s],[%s],[%s]],\"intercepts\":[0,0,0],"
                + "\"calibration\":{\"method\":\"platt\",\"a\":1.0,\"b\":0.0},\"threshold\":%s}",
                version, family, length, zeros, ones, diploma, zeros, other, threshold);
    }

    private record Page(BufferedImage image, Rectangle word) {
    }
}

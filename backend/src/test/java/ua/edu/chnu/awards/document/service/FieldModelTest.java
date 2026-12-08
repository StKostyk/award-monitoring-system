package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

class FieldModelTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FieldModel model = FieldModelFixture.shipped();

    @Test
    void ac4_1_title_probability_matches_the_python_evaluation_of_the_shipped_file() {
        assertThat(model.probability(FieldExtractor.TITLE, new BigDecimal("0.91"), FieldModelFixture.anchoredTitle()))
            .isEqualByComparingTo(FieldModelFixture.ANCHORED_TITLE);
    }

    @Test
    void ac4_1_issuer_and_date_probabilities_match_the_python_evaluation() {
        Map<String, Object> issuer = new LinkedHashMap<>();
        issuer.put("lineConfidence", 0.62);
        issuer.put("rule", "POSITIONAL");
        issuer.put("issuerSimilarity", 0.55);
        issuer.put("length", 40);
        issuer.put("letterShare", 0.875);
        issuer.putAll(document("TEXT_LAYER", 2, 30, 0.95));
        Map<String, Object> date = new LinkedHashMap<>();
        date.put("lineConfidence", 0.97);
        date.put("rule", "ANCHORED");
        date.put("length", 10);
        date.put("letterShare", 0.0);
        date.put("dateComplete", true);
        date.putAll(document("OCR", 1, 18, 0.9));
        date.put("angle", 0.05);
        date.put("grayRange", 0.9);

        assertThat(model.probability(FieldExtractor.ISSUER, new BigDecimal("0.62"), issuer))
            .isEqualByComparingTo(FieldModelFixture.POSITIONAL_ISSUER);
        assertThat(model.probability(FieldExtractor.DATE, new BigDecimal("0.97"), date))
            .isEqualByComparingTo(FieldModelFixture.ANCHORED_DATE);
    }

    @Test
    void ac4_1_reading_without_features_gets_the_fallback_calibration() {
        assertThat(model.probability(FieldExtractor.TITLE, new BigDecimal("0.75"), Map.of()))
            .isEqualByComparingTo(FieldModelFixture.FALLBACK_0_75);
        assertThat(model.probability(FieldExtractor.TITLE, BigDecimal.ONE, Map.of()))
            .isEqualByComparingTo("1.0000");
        assertThat(model.probability(FieldExtractor.TITLE, BigDecimal.ZERO, Map.of()))
            .isEqualByComparingTo(FieldModelFixture.FALLBACK_0_40);
    }

    @Test
    void ac4_1_features_of_another_version_get_the_fallback_calibration() {
        Map<String, Object> features = document("OCR", 1, 24, 0.88);
        features.put("featuresVersion", ReadingFeaturesUtils.VERSION + 1);

        assertThat(model.probability(FieldExtractor.TITLE, new BigDecimal("0.75"), features))
            .isEqualByComparingTo(FieldModelFixture.FALLBACK_0_75);
    }

    @Test
    void ac4_1_shipped_file_loads_with_a_fingerprint() {
        assertThat(model.active()).isTrue();
        assertThat(model.failure()).isEmpty();
        assertThat(model.version()).hasSize(FieldModel.FINGERPRINT_LENGTH).isNotEqualTo(FieldModel.OFF);
        assertThat(FieldModelFixture.shipped().version()).isEqualTo(model.version());
    }

    @Test
    void ac4_5_switched_off_model_gives_no_probability_and_shows_the_confidence() {
        FieldModel off = FieldModel.disabled();
        DocumentReadingUtils.ReadField read = new DocumentReadingUtils.ReadField("Грамота", new BigDecimal("0.8100"),
            null, Map.of());

        assertThat(off.active()).isFalse();
        assertThat(off.failure()).isEmpty();
        assertThat(off.version()).isEqualTo(FieldModel.OFF);
        assertThat(off.probability(FieldExtractor.TITLE, new BigDecimal("0.81"), Map.of())).isNull();
        assertThat(off.shown(FieldExtractor.TITLE, read)).isEqualByComparingTo("0.81");
    }

    @Test
    void ac4_4_shown_value_is_the_probability_while_the_model_is_on() {
        DocumentReadingUtils.ReadField read = new DocumentReadingUtils.ReadField("Грамота", new BigDecimal("0.7500"),
            null, Map.of());

        assertThat(model.shown(FieldExtractor.TITLE, read)).isEqualByComparingTo(FieldModelFixture.FALLBACK_0_75);
    }

    @Test
    void ac4_5_file_of_another_version_is_refused() {
        FieldModel refused = new FieldModel(changed(file -> file.put("version", 2)));

        assertThat(refused.active()).isFalse();
        assertThat(refused.version()).isEqualTo(FieldModel.OFF);
        assertThat(refused.failure()).hasValueSatisfying(reason -> assertThat(reason).contains("version"));
        assertThat(refused.probability(FieldExtractor.TITLE, BigDecimal.ONE, Map.of())).isNull();
    }

    @Test
    void ac4_5_newer_feature_version_is_refused() {
        FieldModel refused = new FieldModel(changed(file -> file.put("featuresVersion",
            ReadingFeaturesUtils.VERSION + 1)));

        assertThat(refused.failure()).hasValueSatisfying(reason -> assertThat(reason).contains("featuresVersion"));
    }

    @Test
    void ac4_5_unknown_feature_column_is_refused() {
        FieldModel refused = new FieldModel(changed(file -> ((ObjectNode) file.withArray("features").get(0))
            .put("column", "inkColour")));

        assertThat(refused.failure()).hasValueSatisfying(reason -> assertThat(reason).contains("inkColour"));
    }

    @Test
    void ac4_5_parameters_of_the_wrong_length_are_refused() {
        FieldModel refused = new FieldModel(changed(file -> ((ArrayNode) file.path("parameters")
            .path("coefficients")).remove(0)));

        assertThat(refused.failure()).hasValueSatisfying(reason -> assertThat(reason).contains("coefficients"));
    }

    @Test
    void ac4_5_unknown_family_and_unreadable_file_are_refused() {
        assertThat(new FieldModel(changed(file -> file.put("family", "trees"))).failure()).isPresent();
        assertThat(new FieldModel("not json".getBytes(StandardCharsets.UTF_8)).failure())
            .isPresent();
        assertThat(new FieldModel((byte[]) null).failure()).isPresent();
    }

    @Test
    void ac4_1_platt_calibration_is_applied_to_the_raw_probability() {
        FieldModel platt = new FieldModel(changed(file -> {
            ObjectNode calibration = file.putObject("calibration");
            calibration.put("method", "platt");
            calibration.put("a", 0.0);
            calibration.put("b", 0.0);
        }));
        Map<String, Object> features = document("OCR", 1, 24, 0.88);
        features.put("rule", "ANCHORED");

        assertThat(platt.failure()).isEmpty();
        assertThat(platt.probability(FieldExtractor.TITLE, new BigDecimal("0.9"), features))
            .isEqualByComparingTo("0.5000");
    }

    @Test
    void ac3_lookup_file_gives_the_wrong_share_of_the_field_and_rule_cell() {
        FieldModel lookup = new FieldModel(lookupFile(0.2, 0.1));
        Map<String, Object> anchored = document("OCR", 1, 24, 0.88);
        anchored.put("rule", "ANCHORED");
        Map<String, Object> positional = document("OCR", 1, 24, 0.88);
        positional.put("rule", "POSITIONAL");

        assertThat(lookup.failure()).isEmpty();
        assertThat(lookup.probability(FieldExtractor.TITLE, new BigDecimal("0.3"), anchored))
            .isEqualByComparingTo("0.8000");
        assertThat(lookup.probability(FieldExtractor.TITLE, new BigDecimal("0.3"), positional))
            .isEqualByComparingTo("0.9000");
        assertThat(lookup.probability(FieldExtractor.ISSUER, new BigDecimal("0.3"), anchored))
            .isEqualByComparingTo("0.7500");
    }

    @Test
    void ac3_lookup_file_with_a_share_outside_zero_to_one_is_refused() {
        assertThat(new FieldModel(lookupFile(1.2, 0.1)).failure()).isPresent();
        assertThat(new FieldModel(lookupFile(0.2, -0.1)).failure()).isPresent();
    }

    private static byte[] lookupFile(double titleAnchored, double overall) {
        return changed(file -> {
            file.put("family", "lookup");
            file.put("model", "field+rule");
            ArrayNode features = file.putArray("features");
            for (String column : new String[] {"field", "rule"}) {
                String[] values = "field".equals(column)
                    ? new String[] {FieldExtractor.TITLE, FieldExtractor.ISSUER, "awardDate"}
                    : new String[] {"ANCHORED", "POSITIONAL", "FALLBACK", "GUESSED"};
                for (String value : values) {
                    ObjectNode feature = features.addObject();
                    feature.put("name", column + "=" + value);
                    feature.put("column", column);
                    feature.put("transform", "oneHot");
                    feature.put("value", value);
                }
            }
            ObjectNode parameters = file.putObject("parameters");
            parameters.put("overall", overall);
            ArrayNode cells = parameters.putArray("cells");
            cells.addObject().put("field", FieldExtractor.TITLE).put("rule", "ANCHORED").put("wrong", titleAnchored)
                .put("rows", 40);
            cells.addObject().put("field", FieldExtractor.ISSUER).put("rule", "ANCHORED").put("wrong", 0.25)
                .put("rows", 30);
            file.putObject("calibration").put("method", "none");
        });
    }

    private static Map<String, Object> document(String source, int pages, int lines, double meanConfidence) {
        return FieldModelFixture.document(source, pages, lines, meanConfidence);
    }

    private static byte[] changed(Consumer<ObjectNode> change) {
        try {
            ObjectNode file = (ObjectNode) MAPPER.readTree(FieldModelFixture.file());
            change.accept(file);
            return MAPPER.writeValueAsBytes(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

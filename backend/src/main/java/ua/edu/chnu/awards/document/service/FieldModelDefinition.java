package ua.edu.chnu.awards.document.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A loaded field model file (3.4.4, ADR-026): the encoded features, the model of its family (the standardised
 * logistic model, or the (field, rule) lookup the retraining ships when it predicts better, 9.7.22) and the two
 * calibration maps. Building it refuses a file the application cannot evaluate.
 */
final class FieldModelDefinition {

    private static final int FILE_VERSION = 1;
    private static final String NO_CALIBRATION = "none";

    private final int featuresVersion;
    private final RawModel raw;
    private final DoubleUnaryOperator calibration;
    private final DoubleUnaryOperator fallback;
    private final List<LearnThenTestUtils.UnitBin> calibrationUnits;

    private FieldModelDefinition(JsonNode root, RawModel raw) {
        this.featuresVersion = FieldModelFileUtils.require(root, "featuresVersion", ReadingFeaturesUtils.VERSION);
        this.raw = raw;
        JsonNode calibrationNode = root.path("calibration");
        this.calibration = NO_CALIBRATION.equals(calibrationNode.path("method").asText())
            ? DoubleUnaryOperator.identity() : FieldModelFileUtils.calibration(calibrationNode, "calibration");
        this.fallback = FieldModelFileUtils.calibration(root.path("fallback"), "fallback");
        this.calibrationUnits = FieldModelFileUtils.units(root.path("calibrationUnits").path("bins"));
    }

    /**
     * Reads a model file.
     *
     * @param root the parsed file
     * @return the model
     * @throws IllegalArgumentException when the version, the feature version, the family, a feature or a parameter
     *                                  is not the one the application evaluates
     */
    static FieldModelDefinition of(JsonNode root) {
        FieldModelFileUtils.require(root, "version", FILE_VERSION);
        if (!root.path("features").isArray() || root.path("features").isEmpty()) {
            throw new IllegalArgumentException("features are missing");
        }
        List<Feature> features = new ArrayList<>();
        root.path("features").forEach(node -> features.add(FieldModelFileUtils.feature(node)));
        JsonNode parameters = root.path("parameters");
        RawModel raw = switch (root.path("family").asText()) {
            case "logistic" -> FieldLogistic.of(parameters, features);
            case "lookup" -> FieldLookup.of(parameters, features);
            default -> throw new IllegalArgumentException("family " + root.path("family") + " is not evaluated");
        };
        return new FieldModelDefinition(root, raw);
    }

    /**
     * The probability that a read field is right.
     *
     * @param field      the field key
     * @param confidence the confidence of the reading
     * @param values     the stored features; without the model's feature version the fallback map applies
     * @return the probability, not rounded
     */
    double right(String field, double confidence, Map<String, ?> values) {
        if (!(values.get("featuresVersion") instanceof Number version) || version.intValue() != featuresVersion) {
            return fallback.applyAsDouble(confidence);
        }
        return 1 - calibration.applyAsDouble(raw.wrong(field, confidence, values));
    }

    /**
     * The calibration documents of the real set grouped by their lowest field probability (AC-5.3).
     *
     * @return the bins; empty when the file has none
     */
    List<LearnThenTestUtils.UnitBin> calibrationUnits() {
        return calibrationUnits;
    }

    /**
     * The model of one family: the raw probability that a read field is wrong, before calibration.
     */
    interface RawModel {

        /**
         * The raw probability that a read field is wrong.
         *
         * @param field      the field key
         * @param confidence the confidence of the reading
         * @param values     the stored features
         * @return the probability
         */
        double wrong(String field, double confidence, Map<String, ?> values);
    }

    /**
     * One encoded feature.
     *
     * @param column    the stored key, {@code confidence} or {@code field}
     * @param transform identity, abs, log1p or oneHot
     * @param value     the category of a one-hot column; empty otherwise
     */
    record Feature(String column, String transform, String value) {
    }
}

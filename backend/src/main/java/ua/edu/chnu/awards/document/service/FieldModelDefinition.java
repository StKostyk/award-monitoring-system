package ua.edu.chnu.awards.document.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A loaded field model file (3.4.4, ADR-026): the encoded features, the standardised logistic model and the two
 * calibration maps. Building it refuses a file the application cannot evaluate.
 */
final class FieldModelDefinition {

    private static final int FILE_VERSION = 1;
    private static final String FAMILY = "logistic";

    private final int featuresVersion;
    private final List<Feature> features;
    private final double[] mean;
    private final double[] scale;
    private final double[] coefficients;
    private final double intercept;
    private final DoubleUnaryOperator calibration;
    private final DoubleUnaryOperator fallback;
    private final List<LearnThenTestUtils.UnitBin> calibrationUnits;

    private FieldModelDefinition(JsonNode root, List<Feature> features) {
        this.featuresVersion = FieldModelFileUtils.require(root, "featuresVersion", ReadingFeaturesUtils.VERSION);
        this.features = List.copyOf(features);
        JsonNode parameters = root.path("parameters");
        int size = features.size();
        this.mean = FieldModelFileUtils.numbers(parameters.path("mean"), "mean", size);
        this.scale = FieldModelFileUtils.numbers(parameters.path("scale"), "scale", size);
        this.coefficients = FieldModelFileUtils.numbers(parameters.path("coefficients"), "coefficients", size);
        if (!parameters.path("intercept").isNumber()) {
            throw new IllegalArgumentException("intercept must be a number");
        }
        this.intercept = parameters.path("intercept").doubleValue();
        this.calibration = FieldModelFileUtils.calibration(root.path("calibration"), "calibration");
        this.fallback = FieldModelFileUtils.calibration(root.path("fallback"), "fallback");
        this.calibrationUnits = FieldModelFileUtils.units(root.path("calibrationUnits").path("bins"));
        for (double value : scale) {
            if (value == 0) {
                throw new IllegalArgumentException("scale must not hold 0");
            }
        }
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
        if (!FAMILY.equals(root.path("family").asText())) {
            throw new IllegalArgumentException("family " + root.path("family") + " is not evaluated");
        }
        if (!root.path("features").isArray() || root.path("features").isEmpty()) {
            throw new IllegalArgumentException("features are missing");
        }
        List<Feature> features = new ArrayList<>();
        root.path("features").forEach(node -> features.add(FieldModelFileUtils.feature(node)));
        return new FieldModelDefinition(root, features);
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
        double z = intercept;
        for (int i = 0; i < features.size(); i++) {
            z += coefficients[i] * (transformed(features.get(i), field, confidence, values) - mean[i]) / scale[i];
        }
        return 1 - calibration.applyAsDouble(FieldModelFileUtils.sigmoid(z));
    }

    /**
     * The calibration documents of the real set grouped by their lowest field probability (AC-5.3).
     *
     * @return the bins; empty when the file has none
     */
    List<LearnThenTestUtils.UnitBin> calibrationUnits() {
        return calibrationUnits;
    }

    private static double transformed(Feature feature, String field, double confidence, Map<String, ?> values) {
        Object value = switch (feature.column()) {
            case "confidence" -> confidence;
            case "field" -> field;
            default -> values.get(feature.column());
        };
        if (FieldModelFileUtils.ONE_HOT.equals(feature.transform())) {
            return feature.value().equals(value) ? 1 : 0;
        }
        double number = number(value);
        return switch (feature.transform()) {
            case "abs" -> Math.abs(number);
            case "log1p" -> Math.log1p(Math.max(number, 0));
            default -> number;
        };
    }

    private static double number(Object value) {
        return switch (value) {
            case Number n -> n.doubleValue();
            case Boolean b -> b ? 1 : 0;
            case null, default -> 0;
        };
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

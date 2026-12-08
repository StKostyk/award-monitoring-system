package ua.edu.chnu.awards.document.service;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The standardised logistic model of a field model file (family {@code logistic}, 3.4.4).
 */
final class FieldLogistic implements FieldModelDefinition.RawModel {

    private final List<FieldModelDefinition.Feature> features;
    private final double[] mean;
    private final double[] scale;
    private final double[] coefficients;
    private final double intercept;

    private FieldLogistic(JsonNode parameters, List<FieldModelDefinition.Feature> features) {
        this.features = List.copyOf(features);
        int size = features.size();
        this.mean = FieldModelFileUtils.numbers(parameters.path("mean"), "mean", size);
        this.scale = FieldModelFileUtils.numbers(parameters.path("scale"), "scale", size);
        this.coefficients = FieldModelFileUtils.numbers(parameters.path("coefficients"), "coefficients", size);
        if (!parameters.path("intercept").isNumber()) {
            throw new IllegalArgumentException("intercept must be a number");
        }
        this.intercept = parameters.path("intercept").doubleValue();
        for (double value : scale) {
            if (value == 0) {
                throw new IllegalArgumentException("scale must not hold 0");
            }
        }
    }

    /**
     * Reads the parameters of a logistic file.
     *
     * @param parameters the parameters node
     * @param features   the encoded features
     * @return the model
     * @throws IllegalArgumentException when a parameter is missing or of the wrong length
     */
    static FieldLogistic of(JsonNode parameters, List<FieldModelDefinition.Feature> features) {
        return new FieldLogistic(parameters, features);
    }

    @Override
    public double wrong(String field, double confidence, Map<String, ?> values) {
        double z = intercept;
        for (int i = 0; i < features.size(); i++) {
            z += coefficients[i] * (transformed(features.get(i), field, confidence, values) - mean[i]) / scale[i];
        }
        return FieldModelFileUtils.sigmoid(z);
    }

    private static double transformed(FieldModelDefinition.Feature feature, String field, double confidence,
                                      Map<String, ?> values) {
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
}

package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleUnaryOperator;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Reading the parts of a field model file (3.4.4); every method refuses a part the application cannot evaluate.
 */
final class FieldModelFileUtils {

    /** The transform of a one-hot column. */
    static final String ONE_HOT = "oneHot";

    private static final double CLIP = 1e-6;
    private static final Set<String> NUMERIC = Set.of("pages", "angle", "grayRange", "meanConfidence", "lineCount",
        "lineConfidence", "issuerSimilarity", "length", "letterShare", "dateComplete", "confidence");
    private static final Set<String> CATEGORICAL = Set.of("field", "rule", "source");
    private static final Set<String> TRANSFORMS = Set.of("identity", "abs", "log1p");

    private FieldModelFileUtils() {
    }

    /**
     * The logistic function.
     *
     * @param z the log-odds
     * @return the probability
     */
    static double sigmoid(double z) {
        return 1 / (1 + Math.exp(-z));
    }

    /**
     * An integer the file must hold.
     *
     * @param root     the parsed file
     * @param name     the key
     * @param expected the only value evaluated
     * @return the value
     * @throws IllegalArgumentException when the file holds another value
     */
    static int require(JsonNode root, String name, int expected) {
        if (!root.path(name).isInt() || root.path(name).intValue() != expected) {
            throw new IllegalArgumentException(name + " must be " + expected + ", the file has " + root.path(name));
        }
        return expected;
    }

    /**
     * An array of numbers.
     *
     * @param node the array
     * @param name its name, for the refusal
     * @param size the length it must have
     * @return the numbers
     * @throws IllegalArgumentException when it is not an array of that many numbers
     */
    static double[] numbers(JsonNode node, String name, int size) {
        if (!node.isArray() || node.size() != size) {
            throw new IllegalArgumentException(name + " must hold " + size + " numbers");
        }
        double[] values = new double[size];
        for (int i = 0; i < size; i++) {
            if (!node.get(i).isNumber()) {
                throw new IllegalArgumentException(name + " must hold numbers");
            }
            values[i] = node.get(i).doubleValue();
        }
        return values;
    }

    /**
     * A calibration map: an isotonic step function interpolated linearly and clipped, or a Platt map.
     *
     * @param node the map
     * @param name its name, for the refusal
     * @return the map from a raw probability to a calibrated one
     * @throws IllegalArgumentException when it is neither
     */
    static DoubleUnaryOperator calibration(JsonNode node, String name) {
        String method = node.path("method").asText();
        if ("platt".equals(method) && node.path("a").isNumber() && node.path("b").isNumber()) {
            double a = node.path("a").doubleValue();
            double b = node.path("b").doubleValue();
            return p -> {
                double clipped = Math.clamp(p, CLIP, 1 - CLIP);
                return sigmoid(a * Math.log(clipped / (1 - clipped)) + b);
            };
        }
        if (!"isotonic".equals(method) || !node.path("x").isArray() || node.path("x").isEmpty()) {
            throw new IllegalArgumentException(name + " must be an isotonic or a Platt map");
        }
        double[] x = numbers(node.path("x"), name + ".x", node.path("x").size());
        double[] y = numbers(node.path("y"), name + ".y", x.length);
        return p -> interpolate(x, y, p);
    }

    /**
     * One encoded feature.
     *
     * @param node the feature
     * @return the feature
     * @throws IllegalArgumentException when its column or transform is unknown
     */
    static FieldModelDefinition.Feature feature(JsonNode node) {
        String column = node.path("column").asText();
        String transform = node.path("transform").asText();
        boolean known = ONE_HOT.equals(transform) ? CATEGORICAL.contains(column) && node.path("value").isTextual()
            : NUMERIC.contains(column) && TRANSFORMS.contains(transform);
        if (!known) {
            throw new IllegalArgumentException("Unknown feature " + column + " (" + transform + ")");
        }
        return new FieldModelDefinition.Feature(column, transform, node.path("value").asText());
    }

    /**
     * The shipped calibration bins.
     *
     * @param bins the bins node; missing gives no bins
     * @return the bins with the lowest probability floored to hundredths
     * @throws IllegalArgumentException when a bin is out of range
     */
    static List<LearnThenTestUtils.UnitBin> units(JsonNode bins) {
        List<LearnThenTestUtils.UnitBin> result = new ArrayList<>();
        for (JsonNode bin : bins) {
            BigDecimal lowest = bin.path("lowest").decimalValue().setScale(2, RoundingMode.FLOOR);
            int units = bin.path("units").asInt();
            int wrong = bin.path("wrong").asInt();
            if (lowest.signum() < 0 || lowest.compareTo(BigDecimal.ONE) > 0 || wrong < 0 || wrong > units) {
                throw new IllegalArgumentException("calibrationUnits bin out of range: " + bin);
            }
            result.add(new LearnThenTestUtils.UnitBin(lowest, units, wrong));
        }
        return List.copyOf(result);
    }

    private static double interpolate(double[] x, double[] y, double p) {
        if (p <= x[0]) {
            return y[0];
        }
        for (int i = 1; i < x.length; i++) {
            if (p <= x[i]) {
                double span = x[i] - x[i - 1];
                return span <= 0 ? y[i] : y[i - 1] + (y[i] - y[i - 1]) * (p - x[i - 1]) / span;
            }
        }
        return y[y.length - 1];
    }
}

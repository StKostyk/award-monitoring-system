package ua.edu.chnu.awards.ocr;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The kind word classifier fitted in Python ({@code ml/kind.py}) and evaluated here: standardised band features, a
 * multinomial logistic model over the kind words and "other", the highest kind probability over a page's bands,
 * Platt calibration and the shipped threshold (ADR-026, addendum 3.4.10). A file whose version, family, feature
 * layout or parameter lengths are not the expected ones is refused.
 */
public final class KindModel {

    /** The file version this code evaluates. */
    public static final int VERSION = 1;

    private static final int FINGERPRINT_LENGTH = 16;
    private static final double EDGE = 1e-6;
    private static final Map<String, Integer> LAYOUT = Map.of("height", KindFeatures.HEIGHT, "width",
            KindFeatures.WIDTH, "cell", KindFeatures.CELL, "bins", KindFeatures.BINS, "block", KindFeatures.BLOCK,
            "geometry", KindFeatures.GEOMETRY, "length", KindFeatures.LENGTH);

    private final List<String> classes;
    private final int other;
    private final double[] mean;
    private final double[] scale;
    private final double[][] coefficients;
    private final double[] intercepts;
    private final double plattA;
    private final double plattB;
    private final double threshold;
    private final String fingerprint;

    private KindModel(Map<String, Object> file, String fingerprint) {
        this.classes = strings(file.get("classes"));
        this.other = classes.indexOf(String.valueOf(file.get("other")));
        this.mean = vector(file.get("mean"));
        this.scale = vector(file.get("scale"));
        this.intercepts = vector(file.get("intercepts"));
        List<?> rows = list(file.get("coefficients"));
        this.coefficients = new double[rows.size()][];
        for (int i = 0; i < rows.size(); i++) {
            coefficients[i] = vector(rows.get(i));
        }
        Map<?, ?> calibration = map(file.get("calibration"));
        this.plattA = number(calibration.get("a"));
        this.plattB = number(calibration.get("b"));
        this.threshold = number(file.get("threshold"));
        this.fingerprint = fingerprint;
    }

    /**
     * Reads and checks a model file.
     *
     * @param text the file
     * @return the model
     * @throws IllegalArgumentException when the file is not one this code evaluates
     */
    public static KindModel parse(String text) {
        Object root = JsonReader.parse(text);
        Map<String, Object> file = castMap(root);
        require(number(file.get("version")) == VERSION, "version");
        require("logistic".equals(file.get("family")), "family");
        require("platt".equals(map(file.get("calibration")).get("method")), "calibration");
        Map<?, ?> features = map(file.get("features"));
        LAYOUT.forEach((key, expected) -> require(number(features.get(key)) == expected, "features"));
        KindModel model = new KindModel(file, digest(text));
        model.check();
        return model;
    }

    /**
     * Gives the kind of a page from the features of its bands.
     *
     * @param bands the features of each band, {@link KindFeatures#LENGTH} values each
     * @return the band index, kind and calibrated probability, when it reaches the threshold
     */
    public Optional<Answer> answer(List<double[]> bands) {
        int bestBand = -1;
        int bestClass = -1;
        double best = -1;
        for (int band = 0; band < bands.size(); band++) {
            double[] p = probabilities(bands.get(band));
            for (int k = 0; k < p.length; k++) {
                if (k != other && p[k] > best) {
                    best = p[k];
                    bestBand = band;
                    bestClass = k;
                }
            }
        }
        if (bestBand < 0) {
            return Optional.empty();
        }
        double calibrated = calibrate(best);
        return calibrated >= threshold
                ? Optional.of(new Answer(bestBand, classes.get(bestClass), calibrated)) : Optional.empty();
    }

    /**
     * Gives the class probabilities of one band.
     *
     * @param features {@link KindFeatures#LENGTH} values
     * @return one probability per class, in the file's class order
     */
    public double[] probabilities(double... features) {
        double[] z = new double[classes.size()];
        double max = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < z.length; k++) {
            double sum = intercepts[k];
            double[] row = coefficients[k];
            for (int i = 0; i < features.length; i++) {
                sum += (features[i] - mean[i]) / scale[i] * row[i];
            }
            z[k] = sum;
            max = Math.max(max, sum);
        }
        double total = 0;
        for (int k = 0; k < z.length; k++) {
            z[k] = Math.exp(z[k] - max);
            total += z[k];
        }
        for (int k = 0; k < z.length; k++) {
            z[k] /= total;
        }
        return z;
    }

    /**
     * Maps a raw kind probability to the probability that the answer is right.
     *
     * @param raw the highest kind probability over the bands
     * @return the calibrated probability
     */
    public double calibrate(double raw) {
        double clipped = Math.min(Math.max(raw, EDGE), 1 - EDGE);
        double logit = Math.log(clipped / (1 - clipped));
        return 1 / (1 + Math.exp(-(plattA * logit + plattB)));
    }

    /**
     * Returns the classes.
     *
     * @return the class names in the file's order
     */
    public List<String> classes() {
        return List.copyOf(classes);
    }

    /**
     * Returns the version of this file: the first 16 hex digits of its SHA-256.
     *
     * @return the fingerprint
     */
    public String fingerprint() {
        return fingerprint;
    }

    private void check() {
        int k = classes.size();
        require(other >= 0, "other class");
        require(mean.length == KindFeatures.LENGTH && scale.length == KindFeatures.LENGTH, "standardisation");
        require(intercepts.length == k && coefficients.length == k, "class count");
        for (double[] row : coefficients) {
            require(row.length == KindFeatures.LENGTH, "coefficient length");
        }
        for (double value : scale) {
            require(value > 0, "scale");
        }
        require(threshold > 0 && threshold <= 1, "threshold");
    }

    private static String digest(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, FINGERPRINT_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }

    private static void require(boolean condition, String part) {
        if (!condition) {
            throw new IllegalArgumentException("Kind model refused: " + part);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        require(value instanceof Map, "root");
        return (Map<String, Object>) value;
    }

    private static Map<?, ?> map(Object value) {
        require(value instanceof Map, "object");
        return (Map<?, ?>) value;
    }

    private static List<?> list(Object value) {
        require(value instanceof List, "array");
        return (List<?>) value;
    }

    private static List<String> strings(Object value) {
        return list(value).stream().map(String::valueOf).toList();
    }

    private static double number(Object value) {
        require(value instanceof Double, "number");
        return (Double) value;
    }

    private static double[] vector(Object value) {
        List<?> values = list(value);
        double[] vector = new double[values.size()];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = number(values.get(i));
        }
        return vector;
    }

    /**
     * The kind of a page.
     *
     * @param band the index of the band it was read from
     * @param kind the kind word
     * @param probability the calibrated probability that it is right
     */
    public record Answer(int band, String kind, double probability) {
    }
}

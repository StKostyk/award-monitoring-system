package ua.edu.chnu.awards.document.service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The numbers stored with each extracted field for the recognition models (3.4.4): what the field rule found and
 * what the reading of the whole document looked like. No value is text from the document.
 */
public final class ReadingFeaturesUtils {

    /** Key of the features inside a stored field. */
    public static final String FEATURES = "features";
    /** The version of the feature set; a model reads only the version it was trained on. */
    public static final int VERSION = 1;

    private static final double ROUNDING = 10_000;

    private ReadingFeaturesUtils() {
    }

    /**
     * The numbers of the whole reading, shared by every field of the document.
     *
     * @param reading what the engine read
     * @return the document numbers; {@code angle} and {@code grayRange} only when a raster page was preprocessed
     */
    public static Map<String, Object> document(OcrReading reading) {
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("featuresVersion", VERSION);
        numbers.put("source", reading.source());
        numbers.put("pages", reading.pages());
        reading.pageFeatures().stream()
            .max(Comparator.comparingDouble(page -> Math.abs(page.angle())))
            .ifPresent(page -> numbers.put("angle", rounded(page.angle())));
        reading.pageFeatures().stream()
            .mapToDouble(OcrReading.PageFeatures::grayRange)
            .min()
            .ifPresent(range -> numbers.put("grayRange", rounded(range)));
        numbers.put("meanConfidence", rounded(reading.lines().stream()
            .mapToDouble(OcrReading.Line::confidence).average().orElse(0)));
        numbers.put("lineCount", reading.lines().size());
        return numbers;
    }

    /**
     * The features of one field: its own numbers followed by the document numbers.
     *
     * @param key      the field key
     * @param field    the extracted field
     * @param document the document numbers from {@link #document(OcrReading)}
     * @return the features, empty when the field carries no evidence
     */
    public static Map<String, Object> field(String key, FieldExtractor.Field field, Map<String, Object> document) {
        Map<String, Object> features = new LinkedHashMap<>();
        FieldExtractor.Evidence evidence = field.evidence();
        if (evidence == null) {
            return features;
        }
        features.put("lineConfidence", rounded(evidence.lineConfidence()));
        features.put("rule", evidence.rule().name());
        if (evidence.issuerSimilarity() != null) {
            features.put("issuerSimilarity", rounded(evidence.issuerSimilarity()));
        }
        String value = field.value();
        int length = value.codePointCount(0, value.length());
        long letters = value.codePoints().filter(Character::isLetter).count();
        features.put("length", length);
        features.put("letterShare", length == 0 ? 0.0 : rounded((double) letters / length));
        if (FieldExtractor.DATE.equals(key)) {
            features.put("dateComplete", true);
        }
        features.putAll(document);
        return features;
    }

    private static double rounded(double value) {
        return Math.round(value * ROUNDING) / ROUNDING;
    }
}

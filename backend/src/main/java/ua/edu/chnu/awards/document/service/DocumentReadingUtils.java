package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

import ua.edu.chnu.awards.document.entity.Document;

/**
 * The fields a document's reading found, as its parsed metadata keeps them.
 */
public final class DocumentReadingUtils {

    /** Scale of a stored confidence. */
    public static final int CONFIDENCE_SCALE = 4;

    private static final String TEXT = "text";

    private DocumentReadingUtils() {
    }

    /**
     * The fields the document read with a non-blank value, in the order the reading stored them.
     *
     * @param document the document
     * @return field key to the reading; empty when nothing was read
     */
    public static Map<String, ReadField> fields(Document document) {
        Map<String, ReadField> read = new LinkedHashMap<>();
        Map<String, Object> metadata = document.getParsedMetadata();
        if (metadata == null || !(metadata.get("fields") instanceof Map<?, ?> fields)) {
            return read;
        }
        fields.forEach((key, entry) -> {
            if (key instanceof String field && entry instanceof Map<?, ?> values
                && values.get("value") instanceof String value && !value.isBlank()) {
                String recognised = values.get(CorrectionRecorder.RECOGNISED) instanceof String text ? text : null;
                read.put(field, new ReadField(value, confidence(values.get("confidence")), recognised,
                    features(values.get(ReadingFeaturesUtils.FEATURES))));
            }
        });
        return read;
    }

    private static Map<String, Object> features(Object stored) {
        Map<String, Object> features = new LinkedHashMap<>();
        if (stored instanceof Map<?, ?> values) {
            values.forEach((key, value) -> {
                if (key instanceof String name && value != null) {
                    features.put(name, value);
                }
            });
        }
        return features;
    }

    /**
     * The text the document's reading recognised.
     *
     * @param document the document
     * @return the text; null when none was kept
     */
    public static String text(Document document) {
        Map<String, Object> metadata = document.getParsedMetadata();
        return metadata != null && metadata.get(TEXT) instanceof String text && !text.isBlank() ? text : null;
    }

    /**
     * A value clamped to 0..1 and rounded half up to the stored confidence scale.
     *
     * @param value the value
     * @return the clamped value at the stored scale
     */
    public static BigDecimal unit(double value) {
        return BigDecimal.valueOf(value).max(BigDecimal.ZERO).min(BigDecimal.ONE)
            .setScale(CONFIDENCE_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal confidence(Object value) {
        return value instanceof Number number ? unit(number.doubleValue()) : BigDecimal.ZERO.setScale(CONFIDENCE_SCALE);
    }

    /**
     * One read field.
     *
     * @param value      the value the reading suggests
     * @param confidence the confidence of the reading, 0 to 1
     * @param recognised the text as recognised before matching; null when the reading kept none
     * @param features   the numbers stored for the field model; empty for a reading stored without them
     */
    public record ReadField(String value, BigDecimal confidence, String recognised, Map<String, Object> features) {

        /**
         * Keeps a copy of the features.
         */
        public ReadField {
            features = Map.copyOf(features);
        }
    }
}

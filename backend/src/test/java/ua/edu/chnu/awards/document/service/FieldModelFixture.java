package ua.edu.chnu.awards.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;

/**
 * The shipped field model and stored features for unit tests.
 */
public final class FieldModelFixture {

    /**
     * The probability of a title read at 0.91 with the features of {@link #anchoredTitle()}.
     */
    public static final BigDecimal ANCHORED_TITLE = new BigDecimal("0.9013");

    /**
     * The probability of a positional issuer read at 0.62 from a two-page text layer.
     */
    public static final BigDecimal POSITIONAL_ISSUER = new BigDecimal("0.0193");

    /**
     * The probability of a complete anchored date read at 0.97 from a one-page scan.
     */
    public static final BigDecimal ANCHORED_DATE = new BigDecimal("0.9699");

    /**
     * The fallback calibration of a reading without features at a confidence of 0 to 0.4.
     */
    public static final BigDecimal FALLBACK_0_40 = new BigDecimal("0.2174");

    /**
     * The fallback calibration of a reading without features at a confidence of 0.5.
     */
    public static final BigDecimal FALLBACK_0_50 = new BigDecimal("0.5000");

    /**
     * The fallback calibration of a reading without features at a confidence of 0.75 to 0.81.
     */
    public static final BigDecimal FALLBACK_0_75 = new BigDecimal("0.9306");

    /**
     * The fallback calibration of a reading without features at a confidence of 0.93.
     */
    public static final BigDecimal FALLBACK_0_93 = new BigDecimal("0.9704");

    private FieldModelFixture() {
    }

    /**
     * The content of the shipped model file.
     *
     * @return the file
     */
    public static byte[] file() {
        try (InputStream in = new ClassPathResource(FieldModel.RESOURCE).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The shipped model, switched on.
     *
     * @return the model
     */
    public static FieldModel shipped() {
        return new FieldModel(file());
    }

    /**
     * The features of a title found next to its anchor on a clean single-page scan; the shipped model gives a
     * title read at 0.91 the probability {@link #ANCHORED_TITLE}.
     *
     * @return the features as a reading stores them
     */
    public static Map<String, Object> anchoredTitle() {
        Map<String, Object> features = new LinkedHashMap<>();
        features.put("lineConfidence", 0.91);
        features.put("rule", "ANCHORED");
        features.put("length", 15);
        features.put("letterShare", 0.9333);
        features.putAll(document("OCR", 1, 24, 0.88));
        features.put("angle", -0.2);
        features.put("grayRange", 0.81);
        return features;
    }

    /**
     * The numbers of a whole reading.
     *
     * @param source         OCR or TEXT_LAYER
     * @param pages          the page count
     * @param lines          the line count
     * @param meanConfidence the mean line confidence
     * @return the numbers, with the current feature version
     */
    public static Map<String, Object> document(String source, int pages, int lines, double meanConfidence) {
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("featuresVersion", ReadingFeaturesUtils.VERSION);
        numbers.put("source", source);
        numbers.put("pages", pages);
        numbers.put("meanConfidence", meanConfidence);
        numbers.put("lineCount", lines);
        return numbers;
    }
}

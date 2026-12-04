package ua.edu.chnu.awards.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.document.config.OcrProperties;

import lombok.extern.slf4j.Slf4j;

/**
 * The calibrated probability that a read field is right (3.4.4, ADR-026), evaluated from
 * {@code ocr/field-model.json} without an ML runtime: a scaled dot product and a sigmoid give the raw probability
 * that the field is wrong, the calibration map corrects it, and the probability shown is one minus that. A reading
 * stored without features goes through the fallback calibration of its confidence. A file that does not load leaves
 * the model off, as {@code APP_OCR_MODEL_ENABLED=false} does.
 */
@Slf4j
@Component
public final class FieldModel {

    /** The version stored with a check computed while the model is off. */
    public static final String OFF = "off";
    /** Length of the file fingerprint used as the model version. */
    public static final int FINGERPRINT_LENGTH = 16;
    /** Classpath location of the model file. */
    public static final String RESOURCE = "ocr/field-model.json";

    private final FieldModelDefinition definition;
    private final String version;
    private final String failure;

    /**
     * Loads the model file when the switch is on.
     *
     * @param properties the OCR settings
     */
    @Autowired
    public FieldModel(OcrProperties properties) {
        this(properties.modelEnabled() ? read() : null, properties.modelEnabled());
    }

    /**
     * Loads a model file with the switch on.
     *
     * @param file the file content; null or empty when it could not be read
     */
    public FieldModel(byte[] file) {
        this(file, true);
    }

    private FieldModel(byte[] file, boolean enabled) {
        FieldModelDefinition loaded = null;
        String reason = null;
        if (enabled && (file == null || file.length == 0)) {
            reason = RESOURCE + " is missing";
        } else if (enabled) {
            try {
                loaded = FieldModelDefinition.of(new ObjectMapper().readTree(file));
            } catch (IOException | IllegalArgumentException e) {
                reason = e.getMessage();
            }
        }
        this.definition = loaded;
        this.failure = reason;
        this.version = loaded == null ? OFF : fingerprint(file);
        if (reason != null) {
            log.warn("Field model not loaded, the check uses the reading confidence: {}", reason);
        } else if (loaded != null) {
            log.info("Field model {} loaded", version);
        }
    }

    /**
     * A model switched off.
     *
     * @return the model
     */
    public static FieldModel disabled() {
        return new FieldModel(null, false);
    }

    /**
     * Whether the probability is computed.
     *
     * @return true when the switch is on and the file loaded
     */
    public boolean active() {
        return definition != null;
    }

    /**
     * The calibration documents shipped with the model, used while too few reviewer marks exist (AC-5.3).
     *
     * @return the bins by lowest field probability; empty while the model is off or not loaded
     */
    public List<LearnThenTestUtils.UnitBin> shippedUnits() {
        return definition == null ? List.of() : definition.calibrationUnits();
    }

    /**
     * The version the check is computed with, stored with it (AC-4.3).
     *
     * @return the fingerprint of the loaded file, {@link #OFF} while the model is off
     */
    public String version() {
        return version;
    }

    /**
     * Why the file did not load.
     *
     * @return the reason, empty when it loaded or the switch is off
     */
    public Optional<String> failure() {
        return Optional.ofNullable(failure);
    }

    /**
     * The calibrated probability that a read field is right (AC-4.1).
     *
     * @param field      the field key
     * @param confidence the confidence of the reading
     * @param features   the features stored with the field; empty for a reading stored without them
     * @return the probability, 0 to 1 at the stored scale; null while the model is off
     */
    public BigDecimal probability(String field, BigDecimal confidence, Map<String, ?> features) {
        if (definition == null) {
            return null;
        }
        return BigDecimal.valueOf(definition.right(field, confidence.doubleValue(), features))
            .max(BigDecimal.ZERO).min(BigDecimal.ONE)
            .setScale(DocumentReadingUtils.CONFIDENCE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * The value the check and the pane use for a read field (AC-4.4, AC-4.5).
     *
     * @param field the field key
     * @param read  the read field
     * @return the probability while the model is on, the confidence otherwise
     */
    public BigDecimal shown(String field, DocumentReadingUtils.ReadField read) {
        BigDecimal probability = probability(field, read.confidence(), read.features());
        return probability == null ? read.confidence() : probability;
    }

    private static byte[] read() {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    private static String fingerprint(byte[] file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file))
                .substring(0, FINGERPRINT_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

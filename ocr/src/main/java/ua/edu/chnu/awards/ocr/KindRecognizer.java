package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Recognises the kind word of the first page from the image (story 3.4.10): the tallest text bands are described
 * and classified by the shipped {@link KindModel}. Without a usable model file the engine answers without kinds.
 */
public final class KindRecognizer {

    /** The classpath location of the shipped model. */
    public static final String RESOURCE = "/kind/kind-model.json";

    /** The model version reported while no model is loaded. */
    public static final String OFF = "off";

    private static final Logger LOG = Logger.getLogger(KindRecognizer.class.getName());

    private final KindModel model;
    private final TextBands bands = new TextBands();
    private final KindFeatures features = new KindFeatures();

    private KindRecognizer(KindModel model) {
        this.model = model;
    }

    /**
     * Creates a recognizer on a model.
     *
     * @param model the model
     * @return the recognizer
     */
    public static KindRecognizer of(KindModel model) {
        return new KindRecognizer(model);
    }

    /**
     * Creates a recognizer without a model: it never answers.
     *
     * @return the recognizer
     */
    public static KindRecognizer off() {
        return new KindRecognizer(null);
    }

    /**
     * Loads the shipped model; a missing or refused file gives a recognizer that is off, logged once.
     *
     * @param enabled whether kind recognition is switched on ({@code OCR_KIND})
     * @return the recognizer
     */
    public static KindRecognizer fromClasspath(boolean enabled) {
        if (!enabled) {
            return off();
        }
        try (InputStream in = KindRecognizer.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                LOG.log(Level.WARNING, "No kind model on the classpath; kinds are off");
                return off();
            }
            return of(KindModel.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(Level.WARNING, "The kind model was refused; kinds are off: {0}", e.getMessage());
            return off();
        }
    }

    /**
     * Recognises the kind of a page.
     *
     * @param page the straightened gray page, or null when the page was not preprocessed
     * @return the kind, when the model is loaded and its answer reaches the threshold
     */
    public Optional<KindFinding> recognise(BufferedImage page) {
        if (model == null || page == null) {
            return Optional.empty();
        }
        try {
            List<TextBands.Box> found = bands.find(page);
            List<double[]> described = new ArrayList<>(found.size());
            for (TextBands.Box box : found) {
                described.add(features.of(page, box));
            }
            return model.answer(described).map(answer -> new KindFinding(answer.kind(), answer.probability(), 1,
                    found.get(answer.band())));
        } catch (Exception | OutOfMemoryError e) {
            LOG.log(Level.WARNING, "Kind recognition failed; the page is answered without a kind");
            return Optional.empty();
        }
    }

    /**
     * Returns the version of the loaded model.
     *
     * @return the model fingerprint, or {@link #OFF}
     */
    public String version() {
        return model == null ? OFF : model.fingerprint();
    }
}

package ua.edu.chnu.awards.document.service;

import java.util.Map;

/**
 * What the engine read from a file.
 *
 * @param source     {@code OCR} or {@code TEXT_LAYER}
 * @param text       the recognised text, pages separated by a form feed
 * @param confidence 0 to 1
 * @param pages      the pages read
 * @param millis     the time the engine took
 * @param engine     name, version and languages of the engine
 */
public record OcrReading(String source, String text, double confidence, int pages, long millis,
                         Map<String, String> engine) {

    /**
     * Copies the engine description.
     */
    public OcrReading {
        engine = Map.copyOf(engine);
    }
}

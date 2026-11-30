package ua.edu.chnu.awards.document.service;

import java.util.List;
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
 * @param lines      the non-blank lines of the text in reading order with the mean confidence of their words; used
 *                   for field extraction only, never stored
 */
public record OcrReading(String source, String text, double confidence, int pages, long millis,
                         Map<String, String> engine, List<Line> lines) {

    /**
     * Copies the engine description and the lines.
     */
    public OcrReading {
        engine = Map.copyOf(engine);
        lines = List.copyOf(lines);
    }

    /**
     * A reading without line confidences: every non-blank line of the text gets the document's confidence.
     *
     * @param source     the source
     * @param text       the text
     * @param confidence the confidence
     * @param pages      the pages
     * @param millis     the time
     * @param engine     the engine
     * @return the reading
     */
    public static OcrReading of(String source, String text, double confidence, int pages, long millis,
                                Map<String, String> engine) {
        List<Line> lines = text.lines().map(String::strip).filter(line -> !line.isEmpty())
            .map(line -> new Line(line, confidence)).toList();
        return new OcrReading(source, text, confidence, pages, millis, engine, lines);
    }

    /**
     * One line of recognised text.
     *
     * @param text       the line
     * @param confidence the mean confidence of its words, 0 to 1
     */
    public record Line(String text, double confidence) {
    }
}

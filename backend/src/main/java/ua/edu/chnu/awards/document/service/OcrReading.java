package ua.edu.chnu.awards.document.service;

import java.util.ArrayList;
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
 * @param pageFeatures what preprocessing measured on each preprocessed raster page; empty for a text layer
 * @param kind       the kind word the engine recognised from the image of the first page, or null
 */
public record OcrReading(String source, String text, double confidence, int pages, long millis,
                         Map<String, String> engine, List<Line> lines, List<PageFeatures> pageFeatures, Kind kind) {

    /**
     * Copies the engine description, the lines and the page features.
     */
    public OcrReading {
        engine = Map.copyOf(engine);
        lines = List.copyOf(lines);
        pageFeatures = List.copyOf(pageFeatures);
    }

    /**
     * A reading without page features.
     *
     * @param source     the source
     * @param text       the text
     * @param confidence the confidence
     * @param pages      the pages
     * @param millis     the time
     * @param engine     the engine
     * @param lines      the lines
     */
    public OcrReading(String source, String text, double confidence, int pages, long millis,
                      Map<String, String> engine, List<Line> lines) {
        this(source, text, confidence, pages, millis, engine, lines, List.of(), null);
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
        String[] pageTexts = text.split("\f", -1);
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < pageTexts.length; i++) {
            int page = i + 1;
            pageTexts[i].lines().map(String::strip).filter(line -> !line.isEmpty())
                .map(line -> new Line(line, confidence, page)).forEach(lines::add);
        }
        return new OcrReading(source, text, confidence, pages, millis, engine, lines);
    }

    /**
     * One line of recognised text.
     *
     * @param text       the line
     * @param confidence the mean confidence of its words, 0 to 1
     * @param page       the page it stands on, from 1
     */
    public record Line(String text, double confidence, int page) {

        /**
         * A line of the first page.
         *
         * @param text       the line
         * @param confidence the mean confidence of its words, 0 to 1
         */
        public Line(String text, double confidence) {
            this(text, confidence, 1);
        }

        /**
         * Joins consecutive lines into one of the first page.
         *
         * @param lines the lines
         * @return their stripped texts joined by a space, with their mean confidence
         */
        public static Line joined(List<Line> lines) {
            String text = String.join(" ", lines.stream().map(line -> line.text().strip()).toList());
            double confidence = lines.stream().mapToDouble(Line::confidence).average().orElse(0);
            return new Line(text, confidence);
        }
    }

    /**
     * What preprocessing measured on one raster page.
     *
     * @param page      the page, from 1
     * @param angle     the applied deskew in degrees, 0 when the page was not rotated
     * @param grayRange the gray range before the contrast stretch, 0 to 1
     */
    public record PageFeatures(int page, double angle, double grayRange) {
    }

    /**
     * The kind word the engine recognised from the image (story 3.4.10).
     *
     * @param value       the kind word in lower case, e.g. {@code диплом}
     * @param probability the calibrated probability that it is right, 0 to 1
     */
    public record Kind(String value, double probability) {
    }
}

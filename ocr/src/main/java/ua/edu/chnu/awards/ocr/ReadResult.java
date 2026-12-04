package ua.edu.chnu.awards.ocr;

import java.util.List;

/**
 * The answer of {@code POST /v1/read}.
 *
 * @param source {@code OCR} or {@code TEXT_LAYER}
 * @param text the text of all pages, pages separated by a form feed
 * @param confidence the mean confidence over the pages, 0 to 1
 * @param pages the pages
 * @param millis the time taken
 * @param engine the engine
 * @param kind the kind word recognised from the image of the first page, or null
 */
public record ReadResult(String source, String text, double confidence, List<OcrPage> pages, long millis,
                         EngineInfo engine, KindFinding kind) {

    public static final String SOURCE_OCR = "OCR";
    public static final String SOURCE_TEXT_LAYER = "TEXT_LAYER";

    /**
     * Copies the page list.
     */
    public ReadResult {
        pages = List.copyOf(pages);
    }

    /**
     * A result without a kind.
     *
     * @param source the source
     * @param text the text
     * @param confidence the confidence
     * @param pages the pages
     * @param millis the time taken
     * @param engine the engine
     */
    public ReadResult(String source, String text, double confidence, List<OcrPage> pages, long millis,
                      EngineInfo engine) {
        this(source, text, confidence, pages, millis, engine, null);
    }

    /**
     * Joins pages into a result.
     *
     * @param source the source
     * @param pages the pages
     * @param millis the time taken
     * @param engine the engine
     * @return the result
     */
    public static ReadResult of(String source, List<OcrPage> pages, long millis, EngineInfo engine) {
        String text = String.join("\f", pages.stream().map(OcrPage::text).toList());
        double confidence = pages.stream().mapToDouble(OcrPage::confidence).average().orElse(0);
        return new ReadResult(source, text, confidence, pages, millis, engine);
    }

    /**
     * Copies this result with a kind.
     *
     * @param found the kind, or null
     * @return the result
     */
    public ReadResult withKind(KindFinding found) {
        return new ReadResult(source, text, confidence, pages, millis, engine, found);
    }
}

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
 */
public record ReadResult(String source, String text, double confidence, List<OcrPage> pages, long millis,
                         EngineInfo engine) {

    public static final String SOURCE_OCR = "OCR";
    public static final String SOURCE_TEXT_LAYER = "TEXT_LAYER";

    /**
     * Copies the page list.
     */
    public ReadResult {
        pages = List.copyOf(pages);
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
}

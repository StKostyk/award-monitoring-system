package ua.edu.chnu.awards.ocr;

import java.util.List;

/**
 * The words of one page; a text-layer page has no words and confidence 1.
 *
 * @param number the page number from 1
 * @param width the page width in pixels, 0 for a text-layer page
 * @param height the page height in pixels, 0 for a text-layer page
 * @param text the text of the page
 * @param confidence the mean word confidence weighted by word length, 0 to 1
 * @param words the recognised words
 * @param features what preprocessing measured, or null when the page was not preprocessed
 */
public record OcrPage(int number, int width, int height, String text, double confidence, List<OcrWord> words,
                      PageFeatures features) {

    /**
     * Copies the word list.
     */
    public OcrPage {
        words = List.copyOf(words);
    }

    /**
     * Builds a page that was not preprocessed.
     *
     * @param number the page number from 1
     * @param width the page width in pixels
     * @param height the page height in pixels
     * @param text the text of the page
     * @param confidence the mean word confidence
     * @param words the recognised words
     */
    public OcrPage(int number, int width, int height, String text, double confidence, List<OcrWord> words) {
        this(number, width, height, text, confidence, words, null);
    }

    /**
     * Builds a page from its words, deriving the confidence.
     *
     * @param number the page number
     * @param size the page size
     * @param text the page text
     * @param words the words
     * @return the page
     */
    public static OcrPage recognised(int number, PixelSize size, String text, List<OcrWord> words) {
        long characters = words.stream().mapToLong(word -> word.text().length()).sum();
        double weighted = words.stream().mapToDouble(word -> word.confidence() * word.text().length()).sum();
        double confidence = characters == 0 ? 0 : weighted / characters;
        return new OcrPage(number, size.width(), size.height(), text, confidence, words);
    }

    /**
     * Returns this page with what preprocessing measured.
     *
     * @param measured the features, or null when the page was not preprocessed
     * @return the page
     */
    public OcrPage withFeatures(PageFeatures measured) {
        return new OcrPage(number, width, height, text, confidence, words, measured);
    }
}

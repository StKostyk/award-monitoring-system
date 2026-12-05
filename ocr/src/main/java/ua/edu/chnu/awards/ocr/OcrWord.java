package ua.edu.chnu.awards.ocr;

/**
 * One recognised word with its confidence and its box on the page.
 *
 * @param text the word
 * @param confidence 0 to 1
 * @param left the left edge in pixels
 * @param top the top edge in pixels
 * @param width the box width
 * @param height the box height
 */
public record OcrWord(String text, double confidence, int left, int top, int width, int height) {
}

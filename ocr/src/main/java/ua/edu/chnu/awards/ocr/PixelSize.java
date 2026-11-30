package ua.edu.chnu.awards.ocr;

/**
 * Width and height of an image or a rendered page.
 *
 * @param width width in pixels
 * @param height height in pixels
 */
public record PixelSize(int width, int height) {

    /**
     * Returns the pixel count.
     *
     * @return width times height
     */
    public long pixels() {
        return (long) width * height;
    }
}

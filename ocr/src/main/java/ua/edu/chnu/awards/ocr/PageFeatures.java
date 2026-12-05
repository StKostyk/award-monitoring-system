package ua.edu.chnu.awards.ocr;

/**
 * What preprocessing measured on a raster page; no image data.
 *
 * @param angle the applied deskew in degrees, 0 when the page was not rotated
 * @param grayRange the gray range between the 1st and 99th percentile before the stretch, 0 to 1
 */
public record PageFeatures(double angle, double grayRange) {
}

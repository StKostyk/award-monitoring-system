package ua.edu.chnu.awards.ocr;

/**
 * The kind word recognised from the image of a page.
 *
 * @param value the kind word in lower case, e.g. {@code диплом}
 * @param probability the calibrated probability that it is right
 * @param page the page number
 * @param box the band it was read from
 */
public record KindFinding(String value, double probability, int page, TextBands.Box box) {
}

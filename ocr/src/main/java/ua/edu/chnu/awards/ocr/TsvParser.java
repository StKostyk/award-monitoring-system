package ua.edu.chnu.awards.ocr;

import java.util.ArrayList;
import java.util.List;

/**
 * Parses the TSV output of Tesseract into words and the page size.
 */
public final class TsvParser {

    private static final int COLUMNS = 12;
    private static final int LEVEL = 0;
    private static final int LEFT = 6;
    private static final int TOP = 7;
    private static final int WIDTH = 8;
    private static final int HEIGHT = 9;
    private static final int CONFIDENCE = 10;
    private static final int TEXT = 11;
    private static final String PAGE_LEVEL = "1";
    private static final String WORD_LEVEL = "5";
    private static final double PERCENT = 100.0;

    /**
     * Parses one page of TSV output.
     *
     * @param tsv the TSV text with its header line
     * @return the words and the page size
     */
    public Parsed parse(String tsv) {
        List<OcrWord> words = new ArrayList<>();
        PixelSize size = new PixelSize(0, 0);
        for (String line : tsv.lines().skip(1).toList()) {
            String[] cells = line.split("\t", -1);
            if (cells.length < COLUMNS) {
                continue;
            }
            if (PAGE_LEVEL.equals(cells[LEVEL])) {
                size = new PixelSize(Integer.parseInt(cells[WIDTH]), Integer.parseInt(cells[HEIGHT]));
            } else if (WORD_LEVEL.equals(cells[LEVEL]) && !cells[TEXT].isBlank()) {
                double confidence = Double.parseDouble(cells[CONFIDENCE]);
                if (confidence >= 0) {
                    words.add(new OcrWord(cells[TEXT].strip(), Math.min(1, confidence / PERCENT),
                            Integer.parseInt(cells[LEFT]), Integer.parseInt(cells[TOP]),
                            Integer.parseInt(cells[WIDTH]), Integer.parseInt(cells[HEIGHT])));
                }
            }
        }
        return new Parsed(words, size);
    }

    /**
     * The parsed words and page size.
     *
     * @param words the words with a confidence
     * @param size the page size
     */
    public record Parsed(List<OcrWord> words, PixelSize size) {

        /**
         * Copies the word list.
         */
        public Parsed {
            words = List.copyOf(words);
        }
    }
}

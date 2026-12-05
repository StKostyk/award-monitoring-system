package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Finds the lines of the largest lettering in the upper part of a page from the image alone, without Tesseract's
 * layout, so a decorative heading that the layout analysis drops as a picture is still found. On a copy downscaled to
 * 1000 pixels, pixels darker than their neighbourhood (an adaptive threshold, robust to uneven light) form connected
 * components; components of letter size are chained into lines when they sit side by side with similar heights. The
 * lines with the tallest letters are returned.
 */
public final class TextBands {

    /** The lines returned at most. */
    public static final int MAX_BANDS = 3;

    private static final int SAMPLE_SIZE = 1000;
    private static final double TOP_SHARE = 0.7;
    private static final int WINDOW_PARTS = 8;
    private static final double DARKER = 0.85;
    private static final double MIN_LETTER = 0.012;
    private static final double MAX_LETTER = 0.25;
    private static final double MAX_LETTER_WIDTH = 0.6;
    private static final double MIN_FILL = 0.08;
    private static final int MIN_LETTER_PIXELS = 4;
    private static final double MIN_OVERLAP = 0.5;
    private static final double MAX_HEIGHT_RATIO = 2.0;
    private static final double MAX_GAP = 1.0;
    private static final double MAX_OVERLAP = 0.3;
    private static final int MIN_LETTERS = 3;
    private static final double MIN_WORD_ASPECT = 2.5;
    private static final double MIN_ASPECT = 1.5;

    /**
     * Finds the lines of a page.
     *
     * @param gray a {@code TYPE_BYTE_GRAY} page, straightened
     * @return up to {@link #MAX_BANDS} boxes in page pixels, tallest lettering first
     */
    public List<Box> find(BufferedImage gray) {
        int factor = Math.max(1, (int) Math.ceil(Math.max(gray.getWidth(), gray.getHeight()) / (double) SAMPLE_SIZE));
        int width = gray.getWidth() / factor;
        int height = gray.getHeight() / factor;
        int bottom = (int) (height * TOP_SHARE);
        if (width < MIN_LETTER_PIXELS * 2 || bottom < MIN_LETTER_PIXELS * 2) {
            return List.of();
        }
        byte[] sample = GrayUtils.downscaleMean(GrayUtils.pixels(gray), gray.getWidth(), factor, width, height);
        boolean[] ink = ink(sample, width, height, bottom);
        List<Letter> letters = letters(ink, width, height, bottom);
        return lines(letters).stream()
                .filter(Line::isText)
                .sorted(Comparator.comparingDouble(Line::letterHeight).reversed()
                        .thenComparingInt(line -> line.top))
                .limit(MAX_BANDS)
                .map(line -> new Box(line.left, line.top, line.right - line.left, line.bottom - line.top)
                        .scaled(factor, gray.getWidth(), gray.getHeight()))
                .toList();
    }

    private static boolean[] ink(byte[] sample, int width, int height, int bottom) {
        long[] integral = new long[(width + 1) * (height + 1)];
        for (int y = 0; y < height; y++) {
            long row = 0;
            for (int x = 0; x < width; x++) {
                row += sample[y * width + x] & GrayUtils.MAX_LEVEL;
                integral[(y + 1) * (width + 1) + x + 1] = integral[y * (width + 1) + x + 1] + row;
            }
        }
        int half = Math.max(1, Math.max(width, height) / WINDOW_PARTS / 2);
        boolean[] ink = new boolean[width * bottom];
        for (int y = 0; y < bottom; y++) {
            int y0 = Math.max(0, y - half);
            int y1 = Math.min(height, y + half + 1);
            for (int x = 0; x < width; x++) {
                int x0 = Math.max(0, x - half);
                int x1 = Math.min(width, x + half + 1);
                long sum = integral[y1 * (width + 1) + x1] - integral[y0 * (width + 1) + x1]
                        - integral[y1 * (width + 1) + x0] + integral[y0 * (width + 1) + x0];
                double mean = (double) sum / ((long) (x1 - x0) * (y1 - y0));
                ink[y * width + x] = (sample[y * width + x] & GrayUtils.MAX_LEVEL) < mean * DARKER;
            }
        }
        return ink;
    }

    private static List<Letter> letters(boolean[] ink, int width, int height, int bottom) {
        int minHeight = Math.max(MIN_LETTER_PIXELS, (int) (height * MIN_LETTER));
        int maxHeight = (int) (height * MAX_LETTER);
        int maxWidth = (int) (width * MAX_LETTER_WIDTH);
        boolean[] seen = new boolean[ink.length];
        int[] stack = new int[ink.length];
        List<Letter> letters = new ArrayList<>();
        for (int start = 0; start < ink.length; start++) {
            if (!ink[start] || seen[start]) {
                continue;
            }
            Component component = component(ink, seen, stack, start, width, bottom);
            if (component.isLetter(width, minHeight, maxHeight, maxWidth)) {
                letters.add(new Letter(component.left(), component.top(), component.right(), component.bottom()));
            }
        }
        return letters;
    }

    private static Component component(boolean[] ink, boolean[] seen, int[] stack, int start, int width,
            int bottom) {
        int left = width;
        int right = -1;
        int top = bottom;
        int lowest = -1;
        int count = 0;
        int size = 0;
        stack[size++] = start;
        seen[start] = true;
        while (size > 0) {
            int pixel = stack[--size];
            int x = pixel % width;
            int y = pixel / width;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            lowest = Math.max(lowest, y);
            count++;
            size = push(ink, seen, stack, size, x > 0 ? pixel - 1 : -1);
            size = push(ink, seen, stack, size, x < width - 1 ? pixel + 1 : -1);
            size = push(ink, seen, stack, size, y > 0 ? pixel - width : -1);
            size = push(ink, seen, stack, size, y < bottom - 1 ? pixel + width : -1);
        }
        return new Component(left, top, right + 1, lowest + 1, count);
    }

    private static int push(boolean[] ink, boolean[] seen, int[] stack, int size, int pixel) {
        if (pixel < 0 || !ink[pixel] || seen[pixel]) {
            return size;
        }
        seen[pixel] = true;
        stack[size] = pixel;
        return size + 1;
    }

    private static List<Line> lines(List<Letter> letters) {
        List<Letter> sorted = new ArrayList<>(letters);
        sorted.sort(Comparator.comparingInt(Letter::left));
        List<Line> lines = new ArrayList<>();
        for (Letter letter : sorted) {
            Line best = null;
            int bestGap = Integer.MAX_VALUE;
            for (Line line : lines) {
                int gap = line.gapTo(letter);
                if (gap < bestGap && line.accepts(letter)) {
                    best = line;
                    bestGap = gap;
                }
            }
            if (best == null) {
                lines.add(new Line(letter));
            } else {
                best.add(letter);
            }
        }
        return lines;
    }

    /**
     * A line in pixels.
     *
     * @param left the left edge
     * @param top the top edge
     * @param width the width
     * @param height the height
     */
    public record Box(int left, int top, int width, int height) {

        Box scaled(int factor, int pageWidth, int pageHeight) {
            int x = Math.min(left * factor, pageWidth - 1);
            int y = Math.min(top * factor, pageHeight - 1);
            return new Box(x, y, Math.min(width * factor, pageWidth - x), Math.min(height * factor, pageHeight - y));
        }
    }

    private record Component(int left, int top, int right, int bottom, int pixels) {

        boolean isLetter(int pageWidth, int minHeight, int maxHeight, int maxWidth) {
            int letterWidth = right - left;
            int letterHeight = bottom - top;
            boolean edge = left == 0 || top == 0 || right == pageWidth;
            return !edge && letterHeight >= minHeight && letterHeight <= maxHeight && letterWidth <= maxWidth
                    && pixels >= MIN_FILL * letterWidth * letterHeight;
        }
    }

    private record Letter(int left, int top, int right, int bottom) {

        int height() {
            return bottom - top;
        }
    }

    private static final class Line {

        private final List<Letter> letters = new ArrayList<>();
        private int left;
        private int top;
        private int right;
        private int bottom;
        private Letter last;

        Line(Letter first) {
            left = first.left();
            top = first.top();
            right = first.right();
            bottom = first.bottom();
            add(first);
        }

        void add(Letter letter) {
            letters.add(letter);
            left = Math.min(left, letter.left());
            top = Math.min(top, letter.top());
            right = Math.max(right, letter.right());
            bottom = Math.max(bottom, letter.bottom());
            last = letter;
        }

        int gapTo(Letter letter) {
            return Math.abs(letter.left() - last.right());
        }

        boolean accepts(Letter letter) {
            int overlap = Math.min(letter.bottom(), last.bottom()) - Math.max(letter.top(), last.top());
            int smaller = Math.min(letter.height(), last.height());
            int larger = Math.max(letter.height(), last.height());
            int gap = letter.left() - last.right();
            return overlap >= MIN_OVERLAP * smaller && larger <= MAX_HEIGHT_RATIO * smaller
                    && gap <= MAX_GAP * larger && gap >= -MAX_OVERLAP * smaller;
        }

        double letterHeight() {
            int[] heights = letters.stream().mapToInt(Letter::height).toArray();
            Arrays.sort(heights);
            return heights[heights.length / 2];
        }

        boolean isText() {
            int lineWidth = right - left;
            double letterHeight = letterHeight();
            boolean word = letters.size() >= MIN_LETTERS || lineWidth >= MIN_WORD_ASPECT * letterHeight;
            return word && lineWidth >= MIN_ASPECT * (bottom - top);
        }
    }
}

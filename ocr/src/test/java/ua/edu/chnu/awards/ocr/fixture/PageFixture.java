package ua.edu.chnu.awards.ocr.fixture;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.Random;

/**
 * Gray test pages made of word-like bars on lines, as a scan of printed text looks to a projection profile.
 */
public final class PageFixture {

    private PageFixture() {
    }

    /**
     * Draws a page of text lines.
     *
     * @param width the width
     * @param height the height
     * @param seed the seed of the word lengths
     * @return a {@code TYPE_BYTE_GRAY} page, black on white
     */
    public static BufferedImage lines(int width, int height, long seed) {
        BufferedImage page = blank(width, height, 255);
        Graphics2D g = page.createGraphics();
        g.setColor(Color.BLACK);
        Random random = new Random(seed);
        int lineHeight = Math.max(6, height / 60);
        for (int y = height / 8; y < height * 7 / 8; y += lineHeight * 2) {
            int x = width / 8;
            while (x < width * 7 / 8) {
                int word = lineHeight * (2 + random.nextInt(5));
                g.fillRect(x, y, Math.min(word, width * 7 / 8 - x), lineHeight);
                x += word + lineHeight;
            }
        }
        g.dispose();
        return page;
    }

    /**
     * Fills a page with one gray level.
     *
     * @param width the width
     * @param height the height
     * @param level the gray level
     * @return the page
     */
    public static BufferedImage blank(int width, int height, int level) {
        BufferedImage page = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = page.createGraphics();
        g.setColor(new Color(level, level, level));
        g.fillRect(0, 0, width, height);
        g.dispose();
        return page;
    }

    /**
     * Rotates a page clockwise about its centre on a white canvas of the same size.
     *
     * @param page the page
     * @param degrees the clockwise angle
     * @return the rotated page
     */
    public static BufferedImage rotated(BufferedImage page, double degrees) {
        BufferedImage rotated = blank(page.getWidth(), page.getHeight(), 255);
        Graphics2D g = rotated.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.rotate(Math.toRadians(degrees), page.getWidth() / 2.0, page.getHeight() / 2.0);
        g.drawImage(page, 0, 0, null);
        g.dispose();
        return rotated;
    }

    /**
     * Maps black to {@code low} and white to {@code high}, as a faded scan looks.
     *
     * @param page the page, changed in place
     * @param low the darkest level
     * @param high the lightest level
     * @return the page
     */
    public static BufferedImage faded(BufferedImage page, int low, int high) {
        byte[] pixels = pixels(page);
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = (byte) (low + (pixels[i] & 0xFF) * (high - low) / 255);
        }
        return page;
    }

    /**
     * Returns the pixels of a gray page.
     *
     * @param page a {@code TYPE_BYTE_GRAY} page
     * @return the backing array
     */
    public static byte[] pixels(BufferedImage page) {
        return ((DataBufferByte) page.getRaster().getDataBuffer()).getData();
    }
}

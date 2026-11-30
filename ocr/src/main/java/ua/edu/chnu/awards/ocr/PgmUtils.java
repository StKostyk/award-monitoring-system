package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads and writes 8-bit binary PGM ({@code P5}) pages, the format {@code pdftoppm -gray} renders and Tesseract
 * reads.
 */
public final class PgmUtils {

    private static final int MAX_LEVEL = 255;
    private static final int MAX_DIGITS = 9;

    private PgmUtils() {
    }

    /**
     * Reads the size from the header of a PGM page.
     *
     * @param file the page
     * @return the size
     * @throws IOException when the file is no 8-bit binary PGM
     */
    public static PixelSize size(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            return header(in);
        }
    }

    /**
     * Reads a PGM page.
     *
     * @param file the page
     * @return a {@code TYPE_BYTE_GRAY} image
     * @throws IOException when the file is no 8-bit binary PGM or is cut short
     */
    public static BufferedImage read(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            PixelSize size = header(in);
            BufferedImage image = new BufferedImage(size.width(), size.height(), BufferedImage.TYPE_BYTE_GRAY);
            byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
            if (in.readNBytes(pixels, 0, pixels.length) != pixels.length) {
                throw new IOException("The page is cut short");
            }
            return image;
        }
    }

    /**
     * Writes a gray image as a PGM page.
     *
     * @param image a {@code TYPE_BYTE_GRAY} image
     * @param file the target
     * @throws IOException when the file cannot be written
     */
    public static void write(BufferedImage image, Path file) throws IOException {
        byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            out.write(("P5\n" + image.getWidth() + " " + image.getHeight() + "\n" + MAX_LEVEL + "\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.write(pixels);
        }
    }

    private static PixelSize header(InputStream in) throws IOException {
        if (in.read() != 'P' || in.read() != '5') {
            throw new IOException("Not a binary PGM page");
        }
        int width = number(in);
        int height = number(in);
        if (number(in) != MAX_LEVEL || width < 1 || height < 1) {
            throw new IOException("Not an 8-bit PGM page");
        }
        return new PixelSize(width, height);
    }

    private static int number(InputStream in) throws IOException {
        int c = skipSpace(in);
        StringBuilder digits = new StringBuilder();
        while (c >= '0' && c <= '9' && digits.length() <= MAX_DIGITS) {
            digits.append((char) c);
            c = in.read();
        }
        if (digits.isEmpty() || digits.length() > MAX_DIGITS) {
            throw new IOException("A PGM header number is missing or too long");
        }
        return Integer.parseInt(digits.toString());
    }

    private static int skipSpace(InputStream in) throws IOException {
        int c = in.read();
        while (c == '#' || Character.isWhitespace(c)) {
            if (c == '#') {
                skipComment(in);
            }
            c = in.read();
        }
        return c;
    }

    private static void skipComment(InputStream in) throws IOException {
        int c = in.read();
        while (c != '\n' && c != -1) {
            c = in.read();
        }
    }
}

package ua.edu.chnu.awards.ocr;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Recognises the format from the leading bytes and reads image dimensions from the header only, so a
 * decompression bomb is refused before any pixel is decoded.
 */
public final class FormatSniffer {

    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] RIFF = "RIFF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] WEBP = "WEBP".getBytes(StandardCharsets.US_ASCII);
    private static final int WEBP_FOURCC_OFFSET = 8;

    /**
     * Recognises one of the four formats from the leading bytes.
     *
     * @param data the input
     * @return the format, or empty when the bytes match none of them
     */
    public Optional<InputFormat> detect(byte[] data) {
        if (ByteUtils.startsWith(data, PNG_MAGIC, 0)) {
            return Optional.of(InputFormat.PNG);
        }
        if (ByteUtils.startsWith(data, JPEG_MAGIC, 0)) {
            return Optional.of(InputFormat.JPEG);
        }
        if (ByteUtils.startsWith(data, RIFF, 0) && ByteUtils.startsWith(data, WEBP, WEBP_FOURCC_OFFSET)) {
            return Optional.of(InputFormat.WEBP);
        }
        if (ByteUtils.startsWith(data, PDF_MAGIC, 0)) {
            return Optional.of(InputFormat.PDF);
        }
        return Optional.empty();
    }

    /**
     * Reads the pixel dimensions of an image from its header.
     *
     * @param format the image format (not PDF)
     * @param data the input
     * @return width and height in pixels
     * @throws ReadFailure 422 when the header is truncated or malformed
     */
    public PixelSize imageSize(InputFormat format, byte[] data) throws ReadFailure {
        PixelSize size = switch (format) {
            case PNG -> ImageHeaderUtils.png(data);
            case JPEG -> ImageHeaderUtils.jpeg(data);
            case WEBP -> ImageHeaderUtils.webp(data);
            default -> throw ReadFailure.unreadable("Not an image format: " + format);
        };
        if (size.width() <= 0 || size.height() <= 0) {
            throw ReadFailure.unreadable("The image header gives no size");
        }
        return size;
    }
}

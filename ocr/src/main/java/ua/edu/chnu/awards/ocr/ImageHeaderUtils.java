package ua.edu.chnu.awards.ocr;

import java.nio.charset.StandardCharsets;

/**
 * Reads the pixel size of PNG, JPEG and WEBP images from their headers without decoding any pixel.
 */
public final class ImageHeaderUtils {

    private static final int INT_BYTES = 4;
    private static final int PNG_WIDTH_OFFSET = 16;
    private static final int PNG_HEADER_END = 24;
    private static final int WEBP_CHUNK_OFFSET = 12;
    private static final int WEBP_DATA_OFFSET = 20;
    private static final int WEBP_HEADER_END = 30;
    private static final int VP8_SIZE_MASK = 0x3FFF;
    private static final int VP8L_SIZE_BITS = 14;
    private static final int VP8L_SIGNATURE = 0x2F;
    private static final int VP8X_WIDTH_OFFSET = 24;
    private static final int VP8X_HEIGHT_OFFSET = 27;
    private static final int VP8_WIDTH_OFFSET = 26;
    private static final int VP8_HEIGHT_OFFSET = 28;
    private static final int JPEG_MARKER = 0xFF;
    private static final int JPEG_TEM = 0x01;
    private static final int JPEG_RST_FIRST = 0xD0;
    private static final int JPEG_SOI = 0xD8;
    private static final int JPEG_DHT = 0xC4;
    private static final int JPEG_JPG = 0xC8;
    private static final int JPEG_DAC = 0xCC;
    private static final int JPEG_SOF_FIRST = 0xC0;
    private static final int JPEG_SOF_LAST = 0xCF;
    private static final int JPEG_SOF_HEIGHT = 5;
    private static final int JPEG_SOF_WIDTH = 7;
    private static final int JPEG_SOF_LENGTH = 9;

    private ImageHeaderUtils() {
    }

    /**
     * Reads the size from the PNG IHDR chunk.
     *
     * @param data the image
     * @return the size
     * @throws ReadFailure 422 for a truncated header
     */
    public static PixelSize png(byte[] data) throws ReadFailure {
        if (data.length < PNG_HEADER_END) {
            throw ReadFailure.unreadable("The PNG header is truncated");
        }
        return new PixelSize(ByteUtils.bigEndian32(data, PNG_WIDTH_OFFSET),
                ByteUtils.bigEndian32(data, PNG_WIDTH_OFFSET + INT_BYTES));
    }

    /**
     * Reads the size from the first JPEG frame header.
     *
     * @param data the image
     * @return the size
     * @throws ReadFailure 422 for a broken marker sequence or no frame header
     */
    public static PixelSize jpeg(byte[] data) throws ReadFailure {
        int offset = 2;
        while (offset + INT_BYTES <= data.length) {
            if (ByteUtils.unsigned(data, offset) != JPEG_MARKER) {
                throw ReadFailure.unreadable("The JPEG marker sequence is broken");
            }
            int marker = ByteUtils.unsigned(data, offset + 1);
            if (isStartOfFrame(marker) && offset + JPEG_SOF_LENGTH <= data.length) {
                return new PixelSize(ByteUtils.bigEndian16(data, offset + JPEG_SOF_WIDTH),
                        ByteUtils.bigEndian16(data, offset + JPEG_SOF_HEIGHT));
            }
            offset = nextSegment(data, offset, marker);
        }
        throw ReadFailure.unreadable("The JPEG has no frame header");
    }

    /**
     * Reads the size from the VP8, VP8L or VP8X chunk.
     *
     * @param data the image
     * @return the size
     * @throws ReadFailure 422 for a truncated header or an unknown chunk
     */
    public static PixelSize webp(byte[] data) throws ReadFailure {
        if (data.length < WEBP_HEADER_END) {
            throw ReadFailure.unreadable("The WEBP header is truncated");
        }
        String chunk = new String(data, WEBP_CHUNK_OFFSET, INT_BYTES, StandardCharsets.US_ASCII);
        return switch (chunk) {
            case "VP8 " -> new PixelSize(ByteUtils.littleEndian16(data, VP8_WIDTH_OFFSET) & VP8_SIZE_MASK,
                    ByteUtils.littleEndian16(data, VP8_HEIGHT_OFFSET) & VP8_SIZE_MASK);
            case "VP8L" -> vp8l(data);
            case "VP8X" -> new PixelSize(ByteUtils.littleEndian24(data, VP8X_WIDTH_OFFSET) + 1,
                    ByteUtils.littleEndian24(data, VP8X_HEIGHT_OFFSET) + 1);
            default -> throw ReadFailure.unreadable("Unknown WEBP chunk");
        };
    }

    private static int nextSegment(byte[] data, int offset, int marker) throws ReadFailure {
        if (marker == JPEG_MARKER) {
            return offset + 1;
        }
        if (marker == JPEG_TEM || marker >= JPEG_RST_FIRST && marker <= JPEG_SOI) {
            return offset + 2;
        }
        int length = ByteUtils.bigEndian16(data, offset + 2);
        if (length < 2) {
            throw ReadFailure.unreadable("The JPEG segment length is invalid");
        }
        return offset + 2 + length;
    }

    private static boolean isStartOfFrame(int marker) {
        return marker >= JPEG_SOF_FIRST && marker <= JPEG_SOF_LAST
                && marker != JPEG_DHT && marker != JPEG_JPG && marker != JPEG_DAC;
    }

    private static PixelSize vp8l(byte[] data) throws ReadFailure {
        if (ByteUtils.unsigned(data, WEBP_DATA_OFFSET) != VP8L_SIGNATURE) {
            throw ReadFailure.unreadable("The lossless WEBP signature is missing");
        }
        long bits = ByteUtils.littleEndian32(data, WEBP_DATA_OFFSET + 1);
        int width = (int) (bits & VP8_SIZE_MASK) + 1;
        int height = (int) (bits >> VP8L_SIZE_BITS & VP8_SIZE_MASK) + 1;
        return new PixelSize(width, height);
    }
}

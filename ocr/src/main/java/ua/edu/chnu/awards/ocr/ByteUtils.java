package ua.edu.chnu.awards.ocr;

import java.util.Arrays;

/**
 * Reads integers from header bytes.
 */
public final class ByteUtils {

    /** Mask of one unsigned byte. */
    public static final int BYTE_MASK = 0xFF;

    private static final int BYTE_BITS = 8;
    private static final int SHORT_BITS = 16;

    private ByteUtils() {
    }

    /**
     * Tells whether the data has a prefix at an offset.
     *
     * @param data the data
     * @param prefix the expected bytes
     * @param offset where the prefix starts
     * @return true when the bytes match
     */
    public static boolean startsWith(byte[] data, byte[] prefix, int offset) {
        return data.length >= offset + prefix.length
                && Arrays.equals(data, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    /**
     * Reads an unsigned byte.
     *
     * @param data the data
     * @param offset the position
     * @return 0 to 255
     */
    public static int unsigned(byte[] data, int offset) {
        return data[offset] & BYTE_MASK;
    }

    /**
     * Reads a big-endian 16-bit value.
     *
     * @param data the data
     * @param offset the position
     * @return the value
     */
    public static int bigEndian16(byte[] data, int offset) {
        return unsigned(data, offset) << BYTE_BITS | unsigned(data, offset + 1);
    }

    /**
     * Reads a big-endian 32-bit value.
     *
     * @param data the data
     * @param offset the position
     * @return the value, or -1 when it does not fit an int
     */
    public static int bigEndian32(byte[] data, int offset) {
        long value = (long) bigEndian16(data, offset) << SHORT_BITS | bigEndian16(data, offset + 2);
        return value > Integer.MAX_VALUE ? -1 : (int) value;
    }

    /**
     * Reads a little-endian 16-bit value.
     *
     * @param data the data
     * @param offset the position
     * @return the value
     */
    public static int littleEndian16(byte[] data, int offset) {
        return unsigned(data, offset) | unsigned(data, offset + 1) << BYTE_BITS;
    }

    /**
     * Reads a little-endian 24-bit value.
     *
     * @param data the data
     * @param offset the position
     * @return the value
     */
    public static int littleEndian24(byte[] data, int offset) {
        return littleEndian16(data, offset) | unsigned(data, offset + 2) << SHORT_BITS;
    }

    /**
     * Reads a little-endian 32-bit value.
     *
     * @param data the data
     * @param offset the position
     * @return the value
     */
    public static long littleEndian32(byte[] data, int offset) {
        return littleEndian16(data, offset) | (long) littleEndian16(data, offset + 2) << SHORT_BITS;
    }
}

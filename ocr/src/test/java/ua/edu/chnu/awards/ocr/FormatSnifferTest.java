package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;

class FormatSnifferTest {

    private final FormatSniffer sniffer = new FormatSniffer();

    @Test
    void ac13_detects_the_four_formats_from_their_leading_bytes() {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        assertThat(sniffer.detect(ConditionFixture.png(image))).contains(InputFormat.PNG);
        assertThat(sniffer.detect(ConditionFixture.jpeg(image, 0.9f))).contains(InputFormat.JPEG);
        assertThat(sniffer.detect(webp("VP8 "))).contains(InputFormat.WEBP);
        assertThat(sniffer.detect("%PDF-1.7".getBytes(StandardCharsets.US_ASCII))).contains(InputFormat.PDF);
        assertThat(sniffer.detect("GIF89a....".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(sniffer.detect(new byte[] {1})).isEmpty();
        assertThat(sniffer.detect("RIFF....AVI ".getBytes(StandardCharsets.US_ASCII))).isEmpty();
    }

    @Test
    void ac13_reads_png_and_jpeg_sizes_from_the_header() throws ReadFailure {
        BufferedImage image = new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
        assertThat(sniffer.imageSize(InputFormat.PNG, ConditionFixture.png(image)))
                .isEqualTo(new PixelSize(640, 480));
        assertThat(sniffer.imageSize(InputFormat.JPEG, ConditionFixture.jpeg(image, 0.8f)))
                .isEqualTo(new PixelSize(640, 480));
    }

    @Test
    void ac13_reads_the_three_webp_variants() throws ReadFailure {
        byte[] lossy = webp("VP8 ");
        ByteBuffer.wrap(lossy).order(ByteOrder.LITTLE_ENDIAN).putShort(26, (short) 1200).putShort(28, (short) 900);
        assertThat(sniffer.imageSize(InputFormat.WEBP, lossy)).isEqualTo(new PixelSize(1200, 900));

        byte[] lossless = webp("VP8L");
        lossless[20] = 0x2F;
        int bits = 1199 | 899 << 14;
        ByteBuffer.wrap(lossless).order(ByteOrder.LITTLE_ENDIAN).putInt(21, bits);
        assertThat(sniffer.imageSize(InputFormat.WEBP, lossless)).isEqualTo(new PixelSize(1200, 900));

        byte[] extended = webp("VP8X");
        writeLittle24(extended, 24, 19_999);
        writeLittle24(extended, 27, 14_999);
        assertThat(sniffer.imageSize(InputFormat.WEBP, extended).pixels()).isEqualTo(300_000_000L);
    }

    @Test
    void ac13_malformed_headers_are_unreadable() {
        assertUnreadable(InputFormat.PNG, new byte[] {(byte) 0x89, 'P', 'N', 'G'});
        assertUnreadable(InputFormat.WEBP, "RIFF....WEBP".getBytes(StandardCharsets.US_ASCII));
        assertUnreadable(InputFormat.WEBP, webp("VP9 "));
        assertUnreadable(InputFormat.WEBP, webp("VP8L"));
        assertUnreadable(InputFormat.JPEG, new byte[] {(byte) 0xFF, (byte) 0xD8, 0x00, 0x00, 0x00});
        assertUnreadable(InputFormat.JPEG, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 1});
        assertUnreadable(InputFormat.JPEG, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9});
        assertUnreadable(InputFormat.PDF, "%PDF-".getBytes(StandardCharsets.US_ASCII));
        byte[] zeroSize = webp("VP8 ");
        assertUnreadable(InputFormat.WEBP, zeroSize);
    }

    @Test
    void jpeg_fill_bytes_between_markers_are_skipped() throws ReadFailure {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xFF, (byte) 0xC0, 0, 17, 8, 0, 50, 0, 70, 3};
        assertThat(sniffer.imageSize(InputFormat.JPEG, jpeg)).isEqualTo(new PixelSize(70, 50));
    }

    @Test
    void jpeg_standalone_markers_have_no_length() throws ReadFailure {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD0, (byte) 0xFF, 0x01,
            (byte) 0xFF, (byte) 0xC2, 0, 17, 8, 0, 40, 0, 30, 3};
        assertThat(sniffer.imageSize(InputFormat.JPEG, jpeg)).isEqualTo(new PixelSize(30, 40));
    }

    @Test
    void a_huge_png_width_reads_as_no_size() {
        byte[] png = new byte[24];
        ByteBuffer.wrap(png).putInt(16, -1).putInt(20, 10);
        assertUnreadable(InputFormat.PNG, png);
    }

    private void assertUnreadable(InputFormat format, byte[] data) {
        assertThatThrownBy(() -> sniffer.imageSize(format, data)).isInstanceOfSatisfying(ReadFailure.class,
                failure -> assertThat(failure.status()).isEqualTo(422));
    }

    private static byte[] webp(String chunk) {
        byte[] data = new byte[40];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, data, 0, 4);
        System.arraycopy("WEBP".getBytes(StandardCharsets.US_ASCII), 0, data, 8, 4);
        System.arraycopy(chunk.getBytes(StandardCharsets.US_ASCII), 0, data, 12, 4);
        return data;
    }

    private static void writeLittle24(byte[] data, int offset, int value) {
        data[offset] = (byte) value;
        data[offset + 1] = (byte) (value >> 8);
        data[offset + 2] = (byte) (value >> 16);
    }
}

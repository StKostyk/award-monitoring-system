package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.NodeList;

import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;
import ua.edu.chnu.awards.ocr.fixture.FakeRunnerFixture;
import ua.edu.chnu.awards.ocr.fixture.PageFixture;

class PreprocessorTest {

    @TempDir
    private Path dir;

    private final Preprocessor preprocessor = new Preprocessor(true);

    @Test
    void ac11_a_skewed_png_is_read_from_a_straightened_tiff_page() throws Exception {
        Files.write(dir.resolve("input.png"), ConditionFixture.png(skewedPage(8)));

        String prepared = preprocessor.prepare(dir, "input.png", later()).image();

        assertThat(prepared).isEqualTo("pre-input.tif");
        assertThat(new Deskew().angle(gray(dir.resolve(prepared)))).isCloseTo(0, within(0.5));
        assertThat(dpi(dir.resolve(prepared))).isZero();
    }

    @Test
    void ac11_the_prepared_page_keeps_the_resolution_the_source_declared() throws Exception {
        Files.write(dir.resolve("input.png"), pngWithDpi(skewedPage(8), 300));

        String prepared = preprocessor.prepare(dir, "input.png", later()).image();

        assertThat(dpi(dir.resolve("input.png"))).isCloseTo(300, within(1.0));
        assertThat(dpi(dir.resolve(prepared))).isCloseTo(300, within(1.0));
    }

    @Test
    void ac13_an_image_whose_decoded_size_is_over_the_budget_is_not_decoded() {
        ImageTypeSpecifier rgba = ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_4BYTE_ABGR);
        ImageTypeSpecifier gray = ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_BYTE_GRAY);
        ImageTypeSpecifier deep = ImageTypeSpecifier.createInterleaved(ColorSpace.getInstance(ColorSpace.CS_sRGB),
                new int[] {0, 1, 2}, DataBuffer.TYPE_USHORT, false, false);

        assertThat(Preprocessor.fits(4500L * 4500, rgba)).isFalse();
        assertThat(Preprocessor.fits(4500L * 4500, gray)).isTrue();
        assertThat(Preprocessor.fits(4500L * 4500, deep)).isFalse();
        assertThat(Preprocessor.fits(6000L * 6000, gray)).isFalse();
    }

    @Test
    void ac11_a_skewed_jpeg_and_a_rendered_pdf_page_are_straightened() throws Exception {
        Files.write(dir.resolve("input.jpg"), ConditionFixture.jpeg(skewedPage(-6), 0.9f));
        PgmUtils.write(skewedPage(12), dir.resolve("page-1.pgm"));

        assertThat(preprocessor.prepare(dir, "input.jpg", later()).image()).isEqualTo("pre-input.tif");
        assertThat(preprocessor.prepare(dir, "page-1.pgm", later()).image()).isEqualTo("pre-page-1.tif");
    }

    @Test
    void ac12_a_faded_straight_page_is_stretched_without_rotation() throws Exception {
        PgmUtils.write(PageFixture.faded(PageFixture.lines(600, 800, 4), 90, 170), dir.resolve("page-1.pgm"));

        String prepared = preprocessor.prepare(dir, "page-1.pgm", later()).image();

        byte[] pixels = PageFixture.pixels(gray(dir.resolve(prepared)));
        assertThat(pixels[0] & 0xFF).isEqualTo(255);
    }

    @Test
    void ac11_a_straight_clean_page_or_a_blank_page_is_read_as_it_came() throws Exception {
        Files.write(dir.resolve("input.png"), ConditionFixture.png(PageFixture.lines(600, 800, 9)));
        PgmUtils.write(PageFixture.blank(400, 400, 255), dir.resolve("page-1.pgm"));

        assertThat(preprocessor.prepare(dir, "input.png", later()).image()).isEqualTo("input.png");
        assertThat(preprocessor.prepare(dir, "page-1.pgm", later()).image()).isEqualTo("page-1.pgm");
        assertThat(dir.resolve("pre-input.tif")).doesNotExist();
    }

    @Test
    void ac13_switched_off_unknown_formats_oversized_pages_and_a_passed_deadline_read_the_page_as_it_came()
            throws Exception {
        Files.write(dir.resolve("input.png"), ConditionFixture.png(skewedPage(8)));
        Files.write(dir.resolve("input.webp"), new byte[] {1, 2, 3});
        Files.writeString(dir.resolve("page-1.pgm"), "P5\n6000 6000\n255\n", StandardCharsets.US_ASCII);

        assertThat(new Preprocessor(false).prepare(dir, "input.png", later()).image()).isEqualTo("input.png");
        assertThat(preprocessor.prepare(dir, "input.webp", later()).image()).isEqualTo("input.webp");
        assertThat(preprocessor.prepare(dir, "page-1.pgm", later()).image()).isEqualTo("page-1.pgm");
        assertThat(preprocessor.prepare(dir, "input.png", Instant.now().minusSeconds(1)).image())
                .isEqualTo("input.png");
    }

    @Test
    void ac1_1_a_skewed_page_reports_the_applied_angle_and_its_gray_range() throws Exception {
        Files.write(dir.resolve("input.png"), ConditionFixture.png(skewedPage(8)));

        Preprocessor.Prepared prepared = preprocessor.prepare(dir, "input.png", later());

        assertThat(Math.abs(prepared.features().angle())).isCloseTo(8, within(0.5));
        assertThat(prepared.features().grayRange()).isBetween(0.9, 1.0);
    }

    @Test
    void ac1_1_a_straight_faded_page_reports_no_angle_and_the_range_before_the_stretch() throws Exception {
        PgmUtils.write(PageFixture.faded(PageFixture.lines(600, 800, 4), 90, 170), dir.resolve("page-1.pgm"));

        Preprocessor.Prepared prepared = preprocessor.prepare(dir, "page-1.pgm", later());

        assertThat(prepared.features().angle()).isZero();
        assertThat(prepared.features().grayRange()).isCloseTo(80 / 255.0, within(0.02));
    }

    @Test
    void ac1_1_a_page_that_is_not_preprocessed_carries_no_features() throws Exception {
        Files.write(dir.resolve("input.png"), ConditionFixture.png(skewedPage(8)));
        Files.write(dir.resolve("input.webp"), new byte[] {1, 2, 3});

        assertThat(new Preprocessor(false).prepare(dir, "input.png", later()).features()).isNull();
        assertThat(preprocessor.prepare(dir, "input.webp", later()).features()).isNull();
        assertThat(preprocessor.prepare(dir, "input.png", Instant.now().minusSeconds(1)).features()).isNull();
    }

    @Test
    void ac13_a_hostile_or_broken_image_falls_back_to_the_page_as_it_came() throws Exception {
        Files.write(dir.resolve("input.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 0});
        Files.write(dir.resolve("input.jpg"), new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0});
        Files.writeString(dir.resolve("page-1.pgm"), "P5\n10 10\n255\nshort", StandardCharsets.US_ASCII);

        assertThat(preprocessor.prepare(dir, "input.png", later()).image()).isEqualTo("input.png");
        assertThat(preprocessor.prepare(dir, "input.jpg", later()).image()).isEqualTo("input.jpg");
        assertThat(preprocessor.prepare(dir, "page-1.pgm", later()).image()).isEqualTo("page-1.pgm");
        assertThat(preprocessor.prepare(dir, "missing.png", later()).image()).isEqualTo("missing.png");
    }

    @Test
    void ac13_the_scanned_pdf_reads_the_prepared_page_and_falls_back_per_page() throws Exception {
        BufferedImage skewed = skewedPage(9);
        FakeRunnerFixture runner = new FakeRunnerFixture()
                .on("pdfinfo", (command, workDir) -> "Pages: 2\n")
                .on("pdftotext", (command, workDir) -> "")
                .on("pdftoppm", (command, workDir) -> {
                    writePgm(skewed, workDir.resolve("page-1.pgm"));
                    FakeRunnerFixture.write(workDir.resolve("page-2.pgm"), "not a page");
                    return "";
                });
        EngineLimits limits = EngineLimits.fromEnvironment(Map.of("OCR_PREPROCESS", "true"));
        PdfReader reader = new PdfReader(runner, new TesseractReader(runner, "ukr"), preprocessor, limits);

        reader.read(dir, "input.pdf", later());

        assertThat(runner.calls().get(3)).contains("pre-page-1.tif");
        assertThat(runner.calls().get(4)).contains("page-2.pgm");
    }

    @Test
    void ac1_1_each_rendered_pdf_page_carries_the_features_of_its_own_preprocessing() throws Exception {
        BufferedImage skewed = skewedPage(9);
        FakeRunnerFixture runner = new FakeRunnerFixture()
                .on("pdfinfo", (command, workDir) -> "Pages: 2\n")
                .on("pdftotext", (command, workDir) -> "")
                .on("pdftoppm", (command, workDir) -> {
                    writePgm(skewed, workDir.resolve("page-1.pgm"));
                    FakeRunnerFixture.write(workDir.resolve("page-2.pgm"), "not a page");
                    return "";
                });
        EngineLimits limits = EngineLimits.fromEnvironment(Map.of("OCR_PREPROCESS", "true"));
        PdfReader reader = new PdfReader(runner, new TesseractReader(runner, "ukr"), preprocessor, limits);

        List<OcrPage> pages = reader.read(dir, "input.pdf", later()).pages();

        assertThat(Math.abs(pages.get(0).features().angle())).isCloseTo(9, within(0.5));
        assertThat(pages.get(1).features()).isNull();
    }

    @Test
    void pgm_pages_round_trip_with_header_comments_and_refuse_other_formats() throws Exception {
        Path file = dir.resolve("a.pgm");
        Files.write(file, concat("P5\n# pdftoppm\n2 1\n255\n".getBytes(StandardCharsets.US_ASCII),
                new byte[] {0, (byte) 200}));

        BufferedImage page = PgmUtils.read(file);

        assertThat(PageFixture.pixels(page)).containsExactly(0, (byte) 200);
        PgmUtils.write(page, dir.resolve("b.pgm"));
        assertThat(PgmUtils.size(dir.resolve("b.pgm"))).isEqualTo(new PixelSize(2, 1));
        assertRefused("P2\n2 1\n255\n");
        assertRefused("P5\n2 1\n65535\n");
        assertRefused("P5\n2 x\n255\n");
        assertRefused("P5\n1234567890 1\n255\n");
    }

    private static byte[] pngWithDpi(BufferedImage image, int dpi) throws IOException {
        String perMetre = String.valueOf(Math.round(dpi / 0.0254));
        IIOMetadataNode physical = new IIOMetadataNode("pHYs");
        physical.setAttribute("pixelsPerUnitXAxis", perMetre);
        physical.setAttribute("pixelsPerUnitYAxis", perMetre);
        physical.setAttribute("unitSpecifier", "meter");
        IIOMetadataNode tree = new IIOMetadataNode("javax_imageio_png_1.0");
        tree.appendChild(physical);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        IIOMetadata metadata = writer.getDefaultImageMetadata(new ImageTypeSpecifier(image), param);
        metadata.mergeTree("javax_imageio_png_1.0", tree);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, metadata), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static BufferedImage gray(Path file) throws IOException {
        return ImageIO.read(file.toFile());
    }

    private static double dpi(Path file) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            ImageReader reader = ImageIO.getImageReaders(in).next();
            reader.setInput(in);
            NodeList sizes = ((IIOMetadataNode) reader.getImageMetadata(0).getAsTree("javax_imageio_1.0"))
                    .getElementsByTagName("HorizontalPixelSize");
            return sizes.getLength() == 0 ? 0
                    : 25.4 / Double.parseDouble(((IIOMetadataNode) sizes.item(0)).getAttribute("value"));
        }
    }

    private void assertRefused(String header) throws IOException {
        Path file = dir.resolve("bad.pgm");
        Files.writeString(file, header, StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> PgmUtils.size(file)).isInstanceOf(IOException.class);
    }

    private static void writePgm(BufferedImage page, Path file) {
        try {
            PgmUtils.write(page, file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] concat(byte[] head, byte[] tail) {
        byte[] all = new byte[head.length + tail.length];
        System.arraycopy(head, 0, all, 0, head.length);
        System.arraycopy(tail, 0, all, head.length, tail.length);
        return all;
    }

    private static BufferedImage skewedPage(double degrees) {
        return PageFixture.rotated(PageFixture.lines(800, 1100, 6), degrees);
    }

    private static Instant later() {
        return Instant.now().plus(Duration.ofSeconds(30));
    }
}

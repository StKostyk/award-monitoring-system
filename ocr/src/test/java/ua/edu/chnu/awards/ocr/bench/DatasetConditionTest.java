package ua.edu.chnu.awards.ocr.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.ocr.fixture.CertificateFixture;
import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;
import ua.edu.chnu.awards.ocr.fixture.SyntheticCertificateFixture;

class DatasetConditionTest {

    private static final int ONE_PAGE = 0;
    private static final int TWO_PAGES = 3;

    @Test
    void ac21_seven_conditions_with_blur_low_quality_and_uneven_light() {
        assertThat(DatasetCondition.values()).extracting(Enum::name)
            .containsExactly("SCAN", "STAMPED", "PHOTO", "SKEWED", "BLUR", "LOW_QUALITY", "UNEVEN_LIGHT");
    }

    @Test
    void ac21_one_page_is_an_image_and_two_pages_a_pdf() throws IOException {
        List<CertificateFixture.Certificate> one = SyntheticCertificateFixture.sample(ONE_PAGE, 1).pages();
        assertThat(DatasetCondition.SCAN.encode(one, 1).type()).isEqualTo("image/png");
        DatasetCondition.Encoded blurred = DatasetCondition.BLUR.encode(one, 1);
        assertThat(blurred.type()).isEqualTo("image/jpeg");
        assertThat(ImageIO.read(new ByteArrayInputStream(blurred.bytes()))).isNotNull();
        List<CertificateFixture.Certificate> two = SyntheticCertificateFixture.sample(TWO_PAGES, 1).pages();
        assertThat(two).hasSize(2);
        DatasetCondition.Encoded pdf = DatasetCondition.UNEVEN_LIGHT.encode(two, 1);
        assertThat(pdf.type()).isEqualTo("application/pdf");
        assertThat(new String(pdf.bytes(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test
    void ac21_low_quality_is_smaller_than_a_normal_jpeg() {
        List<CertificateFixture.Certificate> one = SyntheticCertificateFixture.sample(ONE_PAGE, 2).pages();
        int low = DatasetCondition.LOW_QUALITY.encode(one, 2).bytes().length;
        int normal = ConditionFixture.jpeg(ConditionFixture.scan(CertificateFixture.render(one.get(0)).image(), 2),
            0.85f).length;
        assertThat(low).isLessThan(normal);
    }

    @Test
    void ac21_two_page_low_quality_pdf_is_smaller_than_a_scanned_one() {
        List<CertificateFixture.Certificate> two = SyntheticCertificateFixture.sample(TWO_PAGES, 2).pages();
        int low = DatasetCondition.LOW_QUALITY.encode(two, 2).bytes().length;
        int scan = DatasetCondition.SCAN.encode(two, 2).bytes().length;
        assertThat(low).isLessThan(scan);
    }

    @Test
    void ac21_uneven_light_darkens_one_corner_more_than_the_other() {
        BufferedImage white = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = white.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 400, 300);
        g.dispose();
        BufferedImage lit = ConditionFixture.unevenLight(white, 3);
        int[] corners = {lit.getRGB(2, 2) & 0xff, lit.getRGB(397, 297) & 0xff, lit.getRGB(397, 2) & 0xff,
            lit.getRGB(2, 297) & 0xff};
        int darkest = Arrays.stream(corners).min().orElseThrow();
        int brightest = Arrays.stream(corners).max().orElseThrow();
        assertThat(brightest - darkest).isGreaterThan(60);
    }

    @Test
    void ac21_blur_softens_a_sharp_edge() {
        BufferedImage edge = new BufferedImage(60, 20, BufferedImage.TYPE_INT_RGB);
        for (int x = 30; x < 60; x++) {
            for (int y = 0; y < 20; y++) {
                edge.setRGB(x, y, 0xffffff);
            }
        }
        BufferedImage blurred = ConditionFixture.blurredScan(edge, 4);
        int beside = blurred.getRGB(29, 10) & 0xff;
        assertThat(beside).isGreaterThan(30);
    }
}

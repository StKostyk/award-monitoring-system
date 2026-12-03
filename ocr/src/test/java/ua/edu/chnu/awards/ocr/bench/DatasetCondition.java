package ua.edu.chnu.awards.ocr.bench;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Random;

import ua.edu.chnu.awards.ocr.fixture.CertificateFixture;
import ua.edu.chnu.awards.ocr.fixture.ConditionFixture;
import ua.edu.chnu.awards.ocr.fixture.PdfFixture;

/**
 * The capture conditions of the labelled synthetic set (3.4.2, AC-2.1): the four benchmark conditions plus blur, a
 * low JPEG quality and uneven light.
 */
enum DatasetCondition {
    SCAN,
    STAMPED,
    PHOTO,
    SKEWED,
    BLUR,
    LOW_QUALITY,
    UNEVEN_LIGHT;

    private static final double[] SKEW_DEGREES = {5, 10, 15};
    private static final float JPEG_QUALITY = 0.85f;
    private static final float PDF_QUALITY = 0.9f;
    private static final float LOW_QUALITY_MIN = 0.2f;
    private static final float LOW_QUALITY_SPAN = 0.25f;

    /**
     * Renders the pages and encodes them under this condition: one page as an image, two pages as a scanned PDF.
     *
     * @param pages the pages
     * @param seed  the seed of the condition
     * @return the content type and the bytes
     */
    Encoded encode(List<CertificateFixture.Certificate> pages, long seed) {
        Random random = new Random(seed);
        float quality = this == LOW_QUALITY ? LOW_QUALITY_MIN + random.nextFloat() * LOW_QUALITY_SPAN : JPEG_QUALITY;
        double skew = (random.nextBoolean() ? 1 : -1) * SKEW_DEGREES[random.nextInt(SKEW_DEGREES.length)];
        List<BufferedImage> images = pages.stream()
            .map(page -> apply(CertificateFixture.render(page).image(), skew, seed))
            .toList();
        if (images.size() > 1) {
            return new Encoded("application/pdf",
                PdfFixture.scannedPdf(images, this == LOW_QUALITY ? quality : PDF_QUALITY));
        }
        return this == SCAN ? new Encoded("image/png", ConditionFixture.png(images.get(0)))
            : new Encoded("image/jpeg", ConditionFixture.jpeg(images.get(0), quality));
    }

    private BufferedImage apply(BufferedImage page, double skew, long seed) {
        return switch (this) {
            case SCAN, LOW_QUALITY -> ConditionFixture.scan(page, seed);
            case STAMPED -> ConditionFixture.stampedScan(page, seed);
            case PHOTO -> ConditionFixture.photo(page, seed);
            case SKEWED -> ConditionFixture.skewedScan(page, skew, seed);
            case BLUR -> ConditionFixture.blurredScan(page, seed);
            case UNEVEN_LIGHT -> ConditionFixture.unevenLight(page, seed);
        };
    }

    /**
     * An encoded document.
     *
     * @param type  the content type
     * @param bytes the file
     */
    record Encoded(String type, byte[] bytes) {
    }
}

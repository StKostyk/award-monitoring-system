package ua.edu.chnu.awards.ocr.fixture;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/**
 * Builds the PDFs of the tests: one with a text layer, and scans with images only.
 */
public final class PdfFixture {

    private static final float POINTS_PER_PIXEL = 72f / 300f;

    private PdfFixture() {
    }

    /**
     * A one-page A4 PDF with a text layer in Noto Sans.
     *
     * @param lines the lines
     * @return the PDF
     */
    public static byte[] textPdf(List<String> lines) {
        try (PDDocument document = new PDDocument();
             InputStream font = PdfFixture.class.getResourceAsStream("/fonts/NotoSans-Regular.ttf")) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDType0Font noto = PDType0Font.load(document, Objects.requireNonNull(font));
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(noto, 14);
                content.setLeading(20);
                content.newLineAtOffset(60, 760);
                for (String line : lines) {
                    content.showText(line);
                    content.newLine();
                }
                content.endText();
            }
            return save(document);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * A scanned PDF: each image on a page sized as at 300 DPI, no text layer.
     *
     * @param pages the page images
     * @return the PDF
     */
    public static byte[] scannedPdf(List<BufferedImage> pages) {
        return scannedPdf(pages, 0.9f);
    }

    /**
     * A scanned PDF with the page images stored at a given JPEG quality.
     *
     * @param pages   the page images
     * @param quality the JPEG quality, 0 to 1
     * @return the PDF
     */
    public static byte[] scannedPdf(List<BufferedImage> pages, float quality) {
        try (PDDocument document = new PDDocument()) {
            for (BufferedImage image : pages) {
                PDRectangle size = new PDRectangle(image.getWidth() * POINTS_PER_PIXEL,
                        image.getHeight() * POINTS_PER_PIXEL);
                PDPage page = new PDPage(size);
                document.addPage(page);
                PDImageXObject xobject = JPEGFactory.createFromImage(document, image, quality);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.drawImage(xobject, 0, 0, size.getWidth(), size.getHeight());
                }
            }
            return save(document);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] save(PDDocument document) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        document.save(out);
        return out.toByteArray();
    }
}

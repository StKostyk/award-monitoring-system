package ua.edu.chnu.awards.ocr;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Iterator;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;

import org.w3c.dom.NodeList;

/**
 * Straightens and stretches a raster page before Tesseract reads it and writes the result as an uncompressed TIFF
 * next to it, keeping the resolution the source declared; when it is switched off, the format cannot be decoded,
 * the page is too large or a step fails, the page is read as it came.
 */
public final class Preprocessor {

    /** The largest page that is preprocessed, kept below the pixel limit so the work fits the engine heap. */
    public static final long MAX_PIXELS = 25_000_000L;

    /** The largest decoded image (pixels times bytes per pixel) that is preprocessed. */
    public static final long MAX_DECODED_BYTES = 64L * 1024 * 1024;

    private static final Logger LOG = Logger.getLogger(Preprocessor.class.getName());
    private static final String PREFIX = "pre-";
    private static final String STANDARD_FORMAT = "javax_imageio_1.0";
    private static final double MM_PER_INCH = 25.4;
    private static final double MIN_DPI = 50;
    private static final double MAX_DPI = 2400;
    private static final int BITS_PER_BYTE = 8;

    private final boolean enabled;
    private final Deskew deskew = new Deskew();
    private final ContrastStretch contrast = new ContrastStretch();

    /**
     * Creates a preprocessor.
     *
     * @param enabled whether pages are preprocessed ({@code OCR_PREPROCESS})
     */
    public Preprocessor(boolean enabled) {
        this.enabled = enabled;
        ImageIO.setUseCache(false);
    }

    /**
     * Prepares a page for reading.
     *
     * @param workDir the job directory
     * @param image the page file name inside the job directory
     * @param deadline when the job must stop
     * @return the file name to read (the straightened page, or the page itself when nothing changed or a step
     *         failed) and what preprocessing measured, null when the page was not preprocessed
     */
    public Prepared prepare(Path workDir, String image, Instant deadline) {
        return prepare(workDir, image, deadline, KindRecognizer.off());
    }

    /**
     * Prepares a page for reading and recognises its kind word from the straightened image.
     *
     * @param workDir the job directory
     * @param image the page file name inside the job directory
     * @param deadline when the job must stop
     * @param kinds the kind recognizer, {@link KindRecognizer#off()} for pages after the first
     * @return the file name to read, what preprocessing measured and the kind, as for the other overload
     */
    public Prepared prepare(Path workDir, String image, Instant deadline, KindRecognizer kinds) {
        if (!enabled) {
            return new Prepared(image, null);
        }
        try {
            return process(workDir, image, deadline, kinds);
        } catch (Exception | OutOfMemoryError e) {
            LOG.log(Level.WARNING, "Preprocessing failed; the page is read as it came");
            return new Prepared(image, null);
        }
    }

    /**
     * Straightens and stretches a page as {@link #prepare} does, without writing it; for the kind study tools.
     *
     * @param file the page
     * @return the straightened gray page, empty when the page is not decoded
     * @throws IOException when the file cannot be read
     */
    public Optional<BufferedImage> straightened(Path file) throws IOException {
        Optional<Page> loaded = load(file);
        return loaded.map(page -> straighten(page.gray()).gray());
    }

    private Prepared process(Path workDir, String image, Instant deadline, KindRecognizer kinds) throws IOException {
        Optional<Page> loaded = load(workDir.resolve(image));
        if (loaded.isEmpty() || Instant.now().isAfter(deadline)) {
            return new Prepared(image, null);
        }
        Straight straight = straighten(loaded.get().gray());
        if (!straight.changed()) {
            return new Prepared(image, straight.features(), kinds.recognise(straight.gray()).orElse(null));
        }
        if (Instant.now().isAfter(deadline)) {
            return new Prepared(image, null);
        }
        String prepared = PREFIX + baseName(image) + ".tif";
        TiffUtils.write(straight.gray(), loaded.get().dpi(), workDir.resolve(prepared));
        return new Prepared(prepared, straight.features(), kinds.recognise(straight.gray()).orElse(null));
    }

    private Straight straighten(BufferedImage source) {
        BufferedImage gray = source;
        double grayRange = contrast.grayRange(gray);
        boolean stretched = contrast.apply(gray);
        double skew = deskew.angle(gray);
        boolean rotated = Math.abs(skew) > Deskew.MIN_ANGLE;
        if (rotated) {
            gray = deskew.rotate(gray, skew);
        }
        return new Straight(gray, new PageFeatures(rotated ? skew : 0, grayRange), rotated || stretched);
    }

    private static Optional<Page> load(Path file) throws IOException {
        String name = file.toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pgm")) {
            return PgmUtils.size(file).pixels() > MAX_PIXELS ? Optional.empty()
                    : Optional.of(new Page(PgmUtils.read(file), 0));
        }
        boolean decodable = name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg");
        return decodable ? decodeImage(file) : Optional.empty();
    }

    private static Optional<Page> decodeImage(Path file) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                return Optional.empty();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, false);
                if (!fits(reader)) {
                    return Optional.empty();
                }
                double dpi = resolution(reader.getImageMetadata(0));
                return Optional.of(new Page(gray(reader.read(0)), dpi));
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean fits(ImageReader reader) throws IOException {
        Iterator<ImageTypeSpecifier> types = reader.getImageTypes(0);
        return types != null && types.hasNext()
                && fits((long) reader.getWidth(0) * reader.getHeight(0), types.next());
    }

    /**
     * Tells whether an image fits the pixel and decoded-size budget.
     *
     * @param pixels the pixel count from the header
     * @param type the type the image decodes to
     * @return whether it may be decoded
     */
    static boolean fits(long pixels, ImageTypeSpecifier type) {
        if (pixels > MAX_PIXELS) {
            return false;
        }
        int bits = 0;
        for (int band = 0; band < type.getNumBands(); band++) {
            bits += type.getBitsPerBand(band);
        }
        long bytesPerPixel = Math.max(1, (bits + BITS_PER_BYTE - 1) / BITS_PER_BYTE);
        return pixels * bytesPerPixel <= MAX_DECODED_BYTES;
    }

    private static double resolution(IIOMetadata metadata) {
        if (metadata == null || !metadata.isStandardMetadataFormatSupported()) {
            return 0;
        }
        NodeList sizes = ((IIOMetadataNode) metadata.getAsTree(STANDARD_FORMAT))
                .getElementsByTagName("HorizontalPixelSize");
        if (sizes.getLength() == 0) {
            return 0;
        }
        double millimetres = Double.parseDouble(((IIOMetadataNode) sizes.item(0)).getAttribute("value"));
        double dpi = MM_PER_INCH / millimetres;
        return dpi >= MIN_DPI && dpi <= MAX_DPI ? dpi : 0;
    }

    private static BufferedImage gray(BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_BYTE_GRAY) {
            return image;
        }
        BufferedImage gray = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gray.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return gray;
    }

    private static String baseName(String image) {
        int dot = image.lastIndexOf('.');
        return dot < 0 ? image : image.substring(0, dot);
    }

    private record Page(BufferedImage gray, double dpi) {
    }

    private record Straight(BufferedImage gray, PageFeatures features, boolean changed) {
    }

    /**
     * A page ready for reading.
     *
     * @param image the file name to read inside the job directory
     * @param features what preprocessing measured, or null when the page was not preprocessed
     * @param kind the kind word recognised from the straightened page, or null
     */
    public record Prepared(String image, PageFeatures features, KindFinding kind) {

        /**
         * A page read as it came.
         *
         * @param image the file name to read inside the job directory
         * @param features null, or what preprocessing measured
         */
        public Prepared(String image, PageFeatures features) {
            this(image, features, null);
        }
    }
}

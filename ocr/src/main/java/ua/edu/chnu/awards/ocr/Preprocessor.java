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

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.plugins.tiff.TIFFTag;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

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
    private static final long RATIONAL_SCALE = 100;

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
     * @return the file name to read: the straightened page, or the page itself when nothing changed or a step
     *         failed
     */
    public String prepare(Path workDir, String image, Instant deadline) {
        if (!enabled) {
            return image;
        }
        try {
            return process(workDir, image, deadline);
        } catch (Exception | OutOfMemoryError e) {
            LOG.log(Level.WARNING, "Preprocessing failed; the page is read as it came");
            return image;
        }
    }

    private String process(Path workDir, String image, Instant deadline) throws IOException {
        Optional<Page> loaded = load(workDir.resolve(image));
        if (loaded.isEmpty() || Instant.now().isAfter(deadline)) {
            return image;
        }
        BufferedImage gray = loaded.get().gray();
        boolean stretched = contrast.apply(gray);
        double skew = deskew.angle(gray);
        if (Math.abs(skew) > Deskew.MIN_ANGLE) {
            gray = deskew.rotate(gray, skew);
        } else if (!stretched) {
            return image;
        }
        if (Instant.now().isAfter(deadline)) {
            return image;
        }
        String prepared = PREFIX + baseName(image) + ".tif";
        writeTiff(gray, loaded.get().dpi(), workDir.resolve(prepared));
        return prepared;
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

    private static void writeTiff(BufferedImage gray, double dpi, Path file) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("tiff").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            IIOMetadata metadata = writer.getDefaultImageMetadata(new ImageTypeSpecifier(gray), param);
            IIOMetadata written = dpi > 0 ? withResolution(metadata, dpi) : metadata;
            writer.write(null, new IIOImage(gray, null, written), param);
        } finally {
            writer.dispose();
        }
    }

    private static IIOMetadata withResolution(IIOMetadata metadata, double dpi) throws IOException {
        TIFFDirectory directory = TIFFDirectory.createFromMetadata(metadata);
        BaselineTIFFTagSet tags = BaselineTIFFTagSet.getInstance();
        long[][] rational = {{Math.round(dpi * RATIONAL_SCALE), RATIONAL_SCALE}};
        directory.addTIFFField(new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_X_RESOLUTION),
                TIFFTag.TIFF_RATIONAL, 1, rational));
        directory.addTIFFField(new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_Y_RESOLUTION),
                TIFFTag.TIFF_RATIONAL, 1, rational));
        directory.addTIFFField(new TIFFField(tags.getTag(BaselineTIFFTagSet.TAG_RESOLUTION_UNIT),
                BaselineTIFFTagSet.RESOLUTION_UNIT_INCH));
        return directory.getAsMetadata();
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
}

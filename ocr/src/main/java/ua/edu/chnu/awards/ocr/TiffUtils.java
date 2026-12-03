package ua.edu.chnu.awards.ocr;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.plugins.tiff.BaselineTIFFTagSet;
import javax.imageio.plugins.tiff.TIFFDirectory;
import javax.imageio.plugins.tiff.TIFFField;
import javax.imageio.plugins.tiff.TIFFTag;
import javax.imageio.stream.ImageOutputStream;

/**
 * Writes a prepared page as an uncompressed TIFF that keeps the resolution its source declared.
 */
public final class TiffUtils {

    private static final long RATIONAL_SCALE = 100;

    private TiffUtils() {
    }

    /**
     * Writes a gray page as an uncompressed TIFF.
     *
     * @param gray the page
     * @param dpi the resolution to declare, 0 to declare none
     * @param file the file to write
     * @throws IOException when the file cannot be written
     */
    public static void write(BufferedImage gray, double dpi, Path file) throws IOException {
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
}

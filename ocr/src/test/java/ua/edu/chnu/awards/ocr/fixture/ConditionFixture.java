package ua.edu.chnu.awards.ocr.fixture;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Random;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * The capture conditions of the benchmark applied to a rendered certificate, and the image encoders.
 */
public final class ConditionFixture {

    private ConditionFixture() {
    }

    /**
     * A flat scan: the page as rendered with light sensor noise.
     *
     * @param page the page
     * @param seed the noise seed
     * @return the scan
     */
    public static BufferedImage scan(BufferedImage page, long seed) {
        BufferedImage copy = copy(page);
        addNoise(copy, new Random(seed), 4);
        return copy;
    }

    /**
     * A skewed scan with a round blue stamp over the signature line and stronger noise.
     *
     * @param page the page
     * @param seed the seed of the skew, stamp position and noise
     * @return the stamped scan
     */
    public static BufferedImage stampedScan(BufferedImage page, long seed) {
        Random random = new Random(seed);
        BufferedImage stamped = copy(page);
        Graphics2D g = stamped.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int radius = page.getWidth() / 14;
        int cx = page.getWidth() * (55 + random.nextInt(20)) / 100;
        int cy = page.getHeight() * (74 + random.nextInt(10)) / 100;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.6f));
        g.setColor(new Color(40, 60, 170));
        g.setStroke(new BasicStroke(10f));
        g.drawOval(cx - radius, cy - radius, 2 * radius, 2 * radius);
        g.setStroke(new BasicStroke(5f));
        g.drawOval(cx - radius * 3 / 4, cy - radius * 3 / 4, radius * 3 / 2, radius * 3 / 2);
        g.setFont(CertificateFixture.font("NotoSans-Bold").deriveFont(Font.BOLD, radius / 4f));
        g.drawString("ПЕЧАТКА", cx - radius / 2, cy + radius / 10);
        g.dispose();
        double angle = Math.toRadians((random.nextBoolean() ? 1 : -1) * (1.5 + random.nextDouble() * 2));
        BufferedImage skewed = rotate(stamped, angle);
        addNoise(skewed, random, 14);
        return skewed;
    }

    /**
     * A scan fed in at a fixed skew (3.3.1): the page rotated by the given angle with scanner noise.
     *
     * @param page the page
     * @param degrees the clockwise skew
     * @param seed the noise seed
     * @return the skewed scan
     */
    public static BufferedImage skewedScan(BufferedImage page, double degrees, long seed) {
        BufferedImage skewed = rotate(copy(page), Math.toRadians(degrees));
        addNoise(skewed, new Random(seed), 8);
        return skewed;
    }

    /**
     * A phone-like photo: the page smaller, sheared, on a darker table, with uneven light and a slight blur.
     *
     * @param page the page
     * @param seed the seed of the shear and the light
     * @return the photo
     */
    public static BufferedImage photo(BufferedImage page, long seed) {
        int width = 2400;
        int height = page.getHeight() * width / page.getWidth() + 300;
        BufferedImage photo = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = photo.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(new Color(92, 78, 64));
        g.fillRect(0, 0, width, height);
        double scale = (width - 260.0) / page.getWidth();
        Random random = new Random(seed);
        AffineTransform transform = new AffineTransform();
        transform.translate(130, 150);
        transform.shear((random.nextDouble() - 0.5) * 0.06, (random.nextDouble() - 0.5) * 0.04);
        transform.rotate(Math.toRadians((random.nextDouble() - 0.5) * 3));
        transform.scale(scale, scale);
        g.drawImage(page, transform, null);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.28f));
        g.setPaint(new GradientPaint(0, 0, new Color(255, 250, 230), width, height, new Color(40, 40, 50)));
        g.fillRect(0, 0, width, height);
        g.dispose();
        float ninth = 1f / 9;
        float[] blur = {ninth, ninth, ninth, ninth, ninth, ninth, ninth, ninth, ninth};
        BufferedImage blurred = new ConvolveOp(new Kernel(3, 3, blur), ConvolveOp.EDGE_NO_OP, null)
                .filter(photo, null);
        addNoise(blurred, random, 8);
        return blurred;
    }

    /**
     * An out-of-focus scan (3.4.2): a box blur of 5 to 9 pixels at 300 DPI, applied twice, with scanner noise.
     *
     * @param page the page
     * @param seed the seed of the blur radius and the noise
     * @return the blurred scan
     */
    public static BufferedImage blurredScan(BufferedImage page, long seed) {
        Random random = new Random(seed);
        int size = 5 + 2 * random.nextInt(3);
        float[] weights = new float[size * size];
        Arrays.fill(weights, 1f / weights.length);
        ConvolveOp blur = new ConvolveOp(new Kernel(size, size, weights), ConvolveOp.EDGE_NO_OP, null);
        BufferedImage blurred = blur.filter(blur.filter(copy(page), null), null);
        addNoise(blurred, random, 6);
        return blurred;
    }

    /**
     * A scan under uneven light (3.4.2): one side of the page darkened by up to two thirds towards a random corner.
     *
     * @param page the page
     * @param seed the seed of the corner, the strength and the noise
     * @return the unevenly lit scan
     */
    public static BufferedImage unevenLight(BufferedImage page, long seed) {
        Random random = new Random(seed);
        BufferedImage lit = copy(page);
        int width = lit.getWidth();
        int height = lit.getHeight();
        Graphics2D g = lit.createGraphics();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f + random.nextFloat() * 0.2f));
        float x = random.nextBoolean() ? 0 : width;
        float y = random.nextBoolean() ? 0 : height;
        g.setPaint(new GradientPaint(x, y, new Color(30, 28, 25), width - x, height - y, new Color(255, 255, 255, 0)));
        g.fillRect(0, 0, width, height);
        g.dispose();
        addNoise(lit, random, 8);
        return lit;
    }

    /**
     * Encodes an image as PNG.
     *
     * @param image the image
     * @return the bytes
     */
    public static byte[] png(BufferedImage image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /**
     * Encodes an image as JPEG.
     *
     * @param image the image
     * @param quality 0 to 1
     * @return the bytes
     */
    public static byte[] jpeg(BufferedImage image, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static BufferedImage rotate(BufferedImage image, double angle) {
        BufferedImage rotated = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rotated.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.rotate(angle, image.getWidth() / 2.0, image.getHeight() / 2.0);
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return rotated;
    }

    private static BufferedImage copy(BufferedImage image) {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static void addNoise(BufferedImage image, Random random, int amplitude) {
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int x = 0; x < row.length; x++) {
                int delta = (int) (random.nextGaussian() * amplitude);
                int r = clamp((row[x] >> 16 & 0xFF) + delta);
                int gr = clamp((row[x] >> 8 & 0xFF) + delta);
                int b = clamp((row[x] & 0xFF) + delta);
                row[x] = r << 16 | gr << 8 | b;
            }
            image.setRGB(0, y, row.length, 1, row, 0, row.length);
        }
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}

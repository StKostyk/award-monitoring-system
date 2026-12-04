package ua.edu.chnu.awards.ocr.bench;

import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import ua.edu.chnu.awards.ocr.KindFeatures;
import ua.edu.chnu.awards.ocr.Preprocessor;
import ua.edu.chnu.awards.ocr.TextBands;

/**
 * Writes the kind classifier's inputs for a directory of page images (story 3.4.10): every PNG or JPEG under
 * {@code -Dkind.in} is straightened as the engine does, its text bands found and described. The bands go to
 * {@code <kind.out>/bands.csv} (file relative to the input, band number, box, page size) and their features, in the
 * same order, to {@code <kind.out>/features.f32} as little-endian 32-bit floats, {@link KindFeatures#LENGTH} per band.
 * A page that is not decoded has no bands; {@code timing.txt} gets the median and p95 time of the bands and features
 * per page. Run with
 * {@code mvnw test -Dtest=KindFeatureDump -Dkind.in=<dir> -Dkind.out=<dir>}.
 */
@EnabledIfSystemProperty(named = "kind.in", matches = ".+")
class KindFeatureDump {

    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final double P95 = 0.95;

    @Test
    void dump() throws IOException {
        Path in = Path.of(System.getProperty("kind.in"));
        Path out = Path.of(System.getProperty("kind.out", "build/kind"));
        Files.createDirectories(out);
        Preprocessor preprocessor = new Preprocessor(true);
        TextBands bands = new TextBands();
        KindFeatures features = new KindFeatures();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(in)) {
            files = walk.filter(KindFeatureDump::isImage).sorted().toList();
        }
        List<Long> millis = new ArrayList<>();
        ByteBuffer buffer = ByteBuffer.allocate(KindFeatures.LENGTH * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        try (BufferedWriter index = Files.newBufferedWriter(out.resolve("bands.csv"), StandardCharsets.UTF_8);
             OutputStream raw = Files.newOutputStream(out.resolve("features.f32"));
             DataOutputStream data = new DataOutputStream(new BufferedOutputStream(raw))) {
            index.write("file,band,left,top,width,height,pageWidth,pageHeight\n");
            for (Path file : files) {
                String name = in.relativize(file).toString().replace('\\', '/').replace(",", "_");
                BufferedImage page = preprocessor.straightened(file).orElse(null);
                long started = System.nanoTime();
                List<TextBands.Box> found = page == null ? List.of() : bands.find(page);
                List<double[]> described = found.stream().map(box -> features.of(page, box)).toList();
                millis.add((System.nanoTime() - started) / NANOS_PER_MILLI);
                for (int i = 0; i < found.size(); i++) {
                    TextBands.Box box = found.get(i);
                    index.write(String.format(Locale.ROOT, "%s,%d,%d,%d,%d,%d,%d,%d%n", name, i, box.left(),
                            box.top(), box.width(), box.height(), page.getWidth(), page.getHeight()));
                    buffer.clear();
                    for (double value : described.get(i)) {
                        buffer.putFloat((float) value);
                    }
                    data.write(buffer.array());
                }
            }
        }
        List<Long> sorted = millis.stream().sorted().toList();
        if (!sorted.isEmpty()) {
            Files.writeString(out.resolve("timing.txt"), String.format(Locale.ROOT,
                    "pages %d, bands and features per page: p50 %d ms, p95 %d ms%n", sorted.size(),
                    sorted.get(sorted.size() / 2), sorted.get((int) (sorted.size() * P95))));
        }
    }

    private static boolean isImage(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return Files.isRegularFile(file) && (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"));
    }
}

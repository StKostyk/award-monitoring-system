package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads a PDF: the text layer when it carries text, otherwise the first pages rendered and recognised.
 */
public final class PdfReader {

    /** The resolution scanned pages are rendered at. */
    public static final int RENDER_DPI = 300;

    private static final Pattern PAGES = Pattern.compile("(?m)^Pages:\\s+(\\d+)");
    private static final Pattern PAGE_SIZE = Pattern.compile(
            "(?m)^Page\\s+\\d+\\s+size:\\s+([\\d.]+)\\s+x\\s+([\\d.]+)\\s+pts");
    private static final double POINTS_PER_INCH = 72.0;
    private static final int MIN_TEXT_CHARACTERS = 32;
    private static final String RENDER_PREFIX = "page";

    private final CommandRunner runner;
    private final TesseractReader tesseract;
    private final Preprocessor preprocessor;
    private final EngineLimits limits;
    private final KindRecognizer kinds;

    /**
     * Creates a reader without kind recognition.
     *
     * @param runner the command runner
     * @param tesseract the image reader for scanned pages
     * @param preprocessor straightens rendered pages before reading
     * @param limits the page and pixel limits
     */
    public PdfReader(CommandRunner runner, TesseractReader tesseract, Preprocessor preprocessor, EngineLimits limits) {
        this(runner, tesseract, preprocessor, limits, KindRecognizer.off());
    }

    /**
     * Creates a reader.
     *
     * @param runner the command runner
     * @param tesseract the image reader for scanned pages
     * @param preprocessor straightens rendered pages before reading
     * @param limits the page and pixel limits
     * @param kinds recognises the kind word of the first rendered page
     */
    public PdfReader(CommandRunner runner, TesseractReader tesseract, Preprocessor preprocessor, EngineLimits limits,
                     KindRecognizer kinds) {
        this.runner = runner;
        this.tesseract = tesseract;
        this.preprocessor = preprocessor;
        this.limits = limits;
        this.kinds = kinds;
    }

    /**
     * Reads a PDF.
     *
     * @param workDir the job directory
     * @param name the PDF file name inside the job directory
     * @param deadline when the job must stop
     * @return the source and the pages
     * @throws ReadFailure 422 for an unreadable PDF or an oversized page, 504 at the deadline
     * @throws InterruptedException when the wait is interrupted
     */
    public Pages read(Path workDir, String name, Instant deadline) throws ReadFailure, InterruptedException {
        String last = String.valueOf(limits.maxPages());
        String info = runner.run(List.of("pdfinfo", "-f", "1", "-l", last, name), workDir, deadline);
        int pageCount = checkPages(info);
        String lastRead = String.valueOf(Math.min(pageCount, limits.maxPages()));
        String layer = runner.run(List.of("pdftotext", "-f", "1", "-l", lastRead, "-enc", "UTF-8", "-layout",
                name, "-"), workDir, deadline);
        if (layer.codePoints().filter(c -> !Character.isWhitespace(c)).count() >= MIN_TEXT_CHARACTERS) {
            return new Pages(ReadResult.SOURCE_TEXT_LAYER, textLayerPages(layer));
        }
        runner.run(List.of("pdftoppm", "-f", "1", "-l", lastRead, "-r", String.valueOf(RENDER_DPI), "-gray",
                name, RENDER_PREFIX), workDir, deadline);
        List<OcrPage> pages = new ArrayList<>();
        KindFinding kind = null;
        for (String image : renderedPages(workDir)) {
            Preprocessor.Prepared prepared = preprocessor.prepare(workDir, image, deadline,
                    pages.isEmpty() ? kinds : KindRecognizer.off());
            if (pages.isEmpty()) {
                kind = prepared.kind();
            }
            pages.add(tesseract.read(workDir, prepared.image(), pages.size() + 1, RENDER_DPI, deadline)
                    .withFeatures(prepared.features()));
        }
        if (pages.isEmpty()) {
            throw ReadFailure.unreadable("The PDF rendered no page");
        }
        return new Pages(ReadResult.SOURCE_OCR, pages, kind);
    }

    private int checkPages(String info) throws ReadFailure {
        Matcher pages = PAGES.matcher(info);
        if (!pages.find() || Integer.parseInt(pages.group(1)) < 1) {
            throw ReadFailure.unreadable("The PDF has no pages");
        }
        Matcher size = PAGE_SIZE.matcher(info);
        while (size.find()) {
            long width = Math.round(Double.parseDouble(size.group(1)) / POINTS_PER_INCH * RENDER_DPI);
            long height = Math.round(Double.parseDouble(size.group(2)) / POINTS_PER_INCH * RENDER_DPI);
            if (width * height > limits.maxPixels()) {
                throw ReadFailure.unreadable("A page is over " + limits.maxPixels() + " pixels at "
                        + RENDER_DPI + " DPI");
            }
        }
        return Integer.parseInt(pages.group(1));
    }

    private static List<OcrPage> textLayerPages(String layer) {
        List<OcrPage> pages = new ArrayList<>();
        String[] texts = layer.split("\f");
        for (int i = 0; i < texts.length; i++) {
            if (!texts[i].isBlank()) {
                pages.add(new OcrPage(i + 1, 0, 0, texts[i].strip(), 1, List.of()));
            }
        }
        return pages;
    }

    private static List<String> renderedPages(Path workDir) throws ReadFailure {
        try (Stream<Path> files = Files.list(workDir)) {
            return files.map(path -> path.toFile().getName())
                    .filter(file -> file.startsWith(RENDER_PREFIX + "-") && file.endsWith(".pgm"))
                    .sorted().toList();
        } catch (IOException e) {
            throw ReadFailure.unreadable("The rendered pages could not be listed", e);
        }
    }

    /**
     * The pages of a PDF and where their text came from.
     *
     * @param source {@code OCR} or {@code TEXT_LAYER}
     * @param pages the pages
     * @param kind the kind word recognised from the image of the first page, or null
     */
    public record Pages(String source, List<OcrPage> pages, KindFinding kind) {

        /**
         * Copies the page list.
         */
        public Pages {
            pages = List.copyOf(pages);
        }

        /**
         * Pages without a kind.
         *
         * @param source the source
         * @param pages the pages
         */
        public Pages(String source, List<OcrPage> pages) {
            this(source, pages, null);
        }
    }
}

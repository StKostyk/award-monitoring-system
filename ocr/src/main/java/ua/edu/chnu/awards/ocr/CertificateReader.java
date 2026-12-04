package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Checks an input against the limits, queues it and reads it in a job directory that is deleted afterwards.
 */
public final class CertificateReader {

    private static final Logger LOG = Logger.getLogger(CertificateReader.class.getName());

    private final FormatSniffer sniffer = new FormatSniffer();
    private final EngineLimits limits;
    private final JobGate gate;
    private final PdfReader pdfReader;
    private final ImageReader imageReader;
    private final EngineInfo engine;
    private final Path workRoot;

    /**
     * Creates a reader.
     *
     * @param limits the limits
     * @param runner the command runner
     * @param engine the engine description added to every result
     * @param workRoot the directory for job directories (a tmpfs in the container)
     */
    public CertificateReader(EngineLimits limits, CommandRunner runner, EngineInfo engine, Path workRoot) {
        this(limits, runner, engine, workRoot, KindRecognizer.off());
    }

    /**
     * Creates a reader that recognises the kind word of the first page.
     *
     * @param limits the limits
     * @param runner the command runner
     * @param engine the engine description added to every result
     * @param workRoot the directory for job directories (a tmpfs in the container)
     * @param kinds the kind recognizer
     */
    public CertificateReader(EngineLimits limits, CommandRunner runner, EngineInfo engine, Path workRoot,
                             KindRecognizer kinds) {
        this.limits = limits;
        this.gate = new JobGate(limits.waiting());
        TesseractReader tesseract = new TesseractReader(runner, limits.languages());
        Preprocessor preprocessor = new Preprocessor(limits.preprocess());
        this.pdfReader = new PdfReader(runner, tesseract, preprocessor, limits, kinds);
        this.imageReader = new ImageReader(tesseract, preprocessor, kinds);
        this.engine = engine;
        this.workRoot = workRoot;
    }

    /**
     * Reads an input already in memory.
     *
     * @param contentType the declared {@code Content-Type}
     * @param data the input
     * @return the result
     * @throws ReadFailure 415, 422, 503 or 504 as described in ADR-025
     * @throws InterruptedException when the job is interrupted
     */
    public ReadResult read(String contentType, byte[] data) throws ReadFailure, InterruptedException {
        try {
            return read(contentType, () -> data);
        } catch (IOException e) {
            throw ReadFailure.unreadable("The input could not be read", e);
        }
    }

    /**
     * Takes a place in the queue, then reads the body and the input, so a full queue is refused before the body
     * takes memory.
     *
     * @param contentType the declared {@code Content-Type}
     * @param body supplies the input
     * @return the result
     * @throws ReadFailure 413, 415, 422, 503 or 504 as described in ADR-025
     * @throws IOException when the body cannot be read
     * @throws InterruptedException when the job is interrupted
     */
    public ReadResult read(String contentType, Body body) throws ReadFailure, IOException, InterruptedException {
        gate.enter();
        try {
            byte[] data = body.read();
            InputFormat format = check(contentType, data);
            return gate.runAlone(() -> readInJob(format, data));
        } finally {
            gate.leave();
        }
    }

    private InputFormat check(String contentType, byte[] data) throws ReadFailure {
        InputFormat declared = InputFormat.fromContentType(contentType).orElseThrow(() -> new ReadFailure(
                ReadFailure.UNSUPPORTED_MEDIA_TYPE, "unsupported-type", "Send PNG, JPEG, WEBP or PDF"));
        InputFormat actual = sniffer.detect(data).orElseThrow(() -> new ReadFailure(
                ReadFailure.UNSUPPORTED_MEDIA_TYPE, "unsupported-type", "The content is none of the four formats"));
        if (actual != declared) {
            throw new ReadFailure(ReadFailure.UNSUPPORTED_MEDIA_TYPE, "type-mismatch",
                    "The content is " + actual.mediaType() + ", not " + declared.mediaType());
        }
        if (actual != InputFormat.PDF) {
            PixelSize size = sniffer.imageSize(actual, data);
            if (size.pixels() > limits.maxPixels()) {
                throw ReadFailure.unreadable("The image is over " + limits.maxPixels() + " pixels");
            }
        }
        return actual;
    }

    /**
     * Returns the jobs running or waiting.
     *
     * @return the admitted count
     */
    public int admitted() {
        return gate.admitted();
    }

    private ReadResult readInJob(InputFormat format, byte[] data) throws ReadFailure, InterruptedException {
        long started = System.nanoTime();
        Instant deadline = Instant.now().plus(limits.timeout());
        Path job = createJobDirectory();
        try {
            String input = "input." + format.extension();
            Files.write(job.resolve(input), data);
            PdfReader.Pages pages = format == InputFormat.PDF ? pdfReader.read(job, input, deadline)
                    : imageReader.read(job, input, deadline);
            return ReadResult.of(pages.source(), pages.pages(), elapsedMillis(started), engine)
                    .withKind(pages.kind());
        } catch (IOException e) {
            throw ReadFailure.unreadable("The input could not be stored for the job", e);
        } finally {
            deleteQuietly(job);
        }
    }

    private Path createJobDirectory() throws ReadFailure {
        try {
            return Files.createTempDirectory(workRoot, "job-");
        } catch (IOException e) {
            throw new ReadFailure(ReadFailure.SERVICE_UNAVAILABLE, "no-space", "No room for the job", e);
        }
    }

    private static long elapsedMillis(long started) {
        return Duration.ofNanos(System.nanoTime() - started).toMillis();
    }

    private static void deleteQuietly(Path job) {
        List<Path> paths;
        try (Stream<Path> files = Files.walk(job)) {
            paths = files.sorted(Comparator.reverseOrder()).toList();
        } catch (IOException | UncheckedIOException e) {
            LOG.log(Level.WARNING, "A job directory could not be listed for deletion");
            return;
        }
        for (Path path : paths) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException e) {
                LOG.log(Level.WARNING, "A file of a job directory could not be deleted");
            }
        }
    }

    /**
     * Supplies the request body once a place in the queue is taken.
     */
    @FunctionalInterface
    public interface Body {

        /**
         * Reads the body.
         *
         * @return the bytes
         * @throws IOException when the client is gone
         * @throws ReadFailure 413 or 422 for a body over the limit or empty
         */
        byte[] read() throws IOException, ReadFailure;
    }
}

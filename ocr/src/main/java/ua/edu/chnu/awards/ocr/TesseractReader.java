package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads one image with Tesseract, producing the plain text and the word boxes in one pass.
 */
public final class TesseractReader {

    private final CommandRunner runner;
    private final TsvParser parser = new TsvParser();
    private final String languages;

    /**
     * Creates a reader.
     *
     * @param runner the command runner
     * @param languages the Tesseract languages, e.g. {@code ukr+eng}
     */
    public TesseractReader(CommandRunner runner, String languages) {
        this.runner = runner;
        this.languages = languages;
    }

    /**
     * Reads an image.
     *
     * @param workDir the job directory
     * @param image the image file name inside the job directory
     * @param number the page number
     * @param dpi the resolution of a rendered PDF page, or 0 when unknown
     * @param deadline when the job must stop
     * @return the page
     * @throws ReadFailure 504 at the deadline, 422 when Tesseract cannot read the image
     * @throws InterruptedException when the wait is interrupted
     */
    public OcrPage read(Path workDir, String image, int number, int dpi, Instant deadline)
            throws ReadFailure, InterruptedException {
        String base = "ocr-" + number;
        List<String> command = new ArrayList<>(List.of("tesseract", image, base,
                "-l", languages));
        if (dpi > 0) {
            command.add("--dpi");
            command.add(String.valueOf(dpi));
        }
        command.add("txt");
        command.add("tsv");
        runner.run(command, workDir, deadline);
        try {
            String text = Files.readString(workDir.resolve(base + ".txt"), StandardCharsets.UTF_8).strip();
            TsvParser.Parsed parsed = parser.parse(
                    Files.readString(workDir.resolve(base + ".tsv"), StandardCharsets.UTF_8));
            return OcrPage.recognised(number, parsed.size(), text, parsed.words());
        } catch (IOException e) {
            throw ReadFailure.unreadable("Tesseract wrote no output", e);
        }
    }
}

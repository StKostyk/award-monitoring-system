package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads one image with Tesseract, producing the plain text and the word boxes in one pass; an image of unknown
 * resolution on which the automatic layout finds nothing is read again as one block, then as sparse text.
 */
public final class TesseractReader {

    private static final List<String> FALLBACK_MODES = List.of("6", "11");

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
        OcrPage page = pass(workDir, image, number, dpi, null, deadline);
        List<String> modes = dpi > 0 ? List.of() : FALLBACK_MODES;
        for (int i = 0; i < modes.size() && page.words().isEmpty() && page.text().isEmpty(); i++) {
            page = pass(workDir, image, number, dpi, modes.get(i), deadline);
        }
        return page;
    }

    private OcrPage pass(Path workDir, String image, int number, int dpi, String mode, Instant deadline)
            throws ReadFailure, InterruptedException {
        String base = mode == null ? "ocr-" + number : "ocr-" + number + "-psm" + mode;
        List<String> command = new ArrayList<>(List.of("tesseract", image, base,
                "-l", languages));
        if (dpi > 0) {
            command.add("--dpi");
            command.add(String.valueOf(dpi));
        }
        if (mode != null) {
            command.add("--psm");
            command.add(mode);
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

package ua.edu.chnu.awards.ocr;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * Runs an external program (tesseract, pdfinfo, pdftotext, pdftoppm) inside the job directory.
 */
@FunctionalInterface
public interface CommandRunner {

    /**
     * Runs a command and returns its standard output.
     *
     * @param command the program and its arguments
     * @param workDir the job directory
     * @param deadline when the job must stop
     * @return the standard output as UTF-8
     * @throws ReadFailure 504 at the deadline, 422 when the program fails
     * @throws InterruptedException when the wait is interrupted
     */
    String run(List<String> command, Path workDir, Instant deadline) throws ReadFailure, InterruptedException;
}

package ua.edu.chnu.awards.ocr.fixture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import ua.edu.chnu.awards.ocr.CommandRunner;
import ua.edu.chnu.awards.ocr.ReadFailure;

/**
 * A command runner for unit tests: each program answers from a script, and Tesseract writes its txt and tsv
 * output files like the real one.
 */
public final class FakeRunnerFixture implements CommandRunner {

    /** A TSV with one page of 1000 x 800 and two words. */
    public static final String TSV = String.join("\n",
            "level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext",
            "1\t1\t0\t0\t0\t0\t0\t0\t1000\t800\t-1\t",
            "2\t1\t1\t0\t0\t0\t10\t10\t500\t60\t-1\t",
            "5\t1\t1\t1\t1\t1\t10\t10\t200\t60\t96.5\tПОЧЕСНА",
            "5\t1\t1\t1\t1\t2\t220\t10\t250\t60\t80\tГРАМОТА",
            "5\t1\t1\t1\t1\t3\t480\t10\t20\t60\t-1\t ",
            "5\t1\t1\t1\t1\t4\t480\t10\t20\t60\t-1\tx",
            "short\tline");

    private final Map<String, Script> scripts = new ConcurrentHashMap<>();
    private final List<List<String>> calls = new ArrayList<>();

    /**
     * Creates a runner whose Tesseract writes {@link #TSV} and the text {@code ПОЧЕСНА ГРАМОТА}.
     */
    public FakeRunnerFixture() {
        scripts.put("tesseract", (command, dir) -> {
            String base = command.get(2);
            write(dir.resolve(base + ".txt"), "ПОЧЕСНА ГРАМОТА\n");
            write(dir.resolve(base + ".tsv"), TSV);
            return "";
        });
    }

    /**
     * Sets the answer of a program.
     *
     * @param program the program name
     * @param script the answer
     * @return this runner
     */
    public FakeRunnerFixture on(String program, Script script) {
        scripts.put(program, script);
        return this;
    }

    /**
     * Returns the commands run so far.
     *
     * @return the commands
     */
    public synchronized List<List<String>> calls() {
        return List.copyOf(calls);
    }

    @Override
    public String run(List<String> command, Path workDir, Instant deadline) throws ReadFailure, InterruptedException {
        synchronized (this) {
            calls.add(List.copyOf(command));
        }
        Script script = scripts.get(command.getFirst());
        if (script == null) {
            throw ReadFailure.unreadable("no script for " + command.getFirst());
        }
        return script.answer(command, workDir);
    }

    /**
     * Writes a UTF-8 file.
     *
     * @param path the file
     * @param text the content
     */
    public static void write(Path path, String text) {
        try {
            Files.writeString(path, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The scripted answer of one program.
     */
    @FunctionalInterface
    public interface Script {

        /**
         * Answers a command.
         *
         * @param command the command
         * @param workDir the job directory
         * @return the standard output
         * @throws ReadFailure to simulate a failure
         * @throws InterruptedException to simulate an interruption
         */
        String answer(List<String> command, Path workDir) throws ReadFailure, InterruptedException;
    }
}

package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds the Tesseract version and checks that the configured languages are installed.
 */
public final class EngineProbe {

    private static final Pattern VERSION = Pattern.compile("tesseract\\s+v?([\\w.\\-]+)");
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(10);
    private static final String UNKNOWN = "unknown";

    private final CommandRunner runner;
    private final Path workDir;
    private final Path versionsFile;

    /**
     * Creates a probe.
     *
     * @param runner the command runner
     * @param workDir a writable directory for the probe output
     * @param versionsFile the package versions written at image build time
     */
    public EngineProbe(CommandRunner runner, Path workDir, Path versionsFile) {
        this.runner = runner;
        this.workDir = workDir;
        this.versionsFile = versionsFile;
    }

    /**
     * Probes the engine.
     *
     * @param languages the languages that must be installed, e.g. {@code ukr+eng}
     * @return the engine description
     * @throws ReadFailure when Tesseract does not run or a language is missing
     * @throws InterruptedException when the probe is interrupted
     */
    public EngineInfo probe(String languages) throws ReadFailure, InterruptedException {
        Instant deadline = Instant.now().plus(PROBE_TIMEOUT);
        String versionOutput = runner.run(List.of("tesseract", "--version"), workDir, deadline);
        Matcher matcher = VERSION.matcher(versionOutput);
        String version = matcher.find() ? matcher.group(1) : UNKNOWN;
        Set<String> installed = runner.run(List.of("tesseract", "--list-langs"), workDir, deadline).lines()
                .map(String::strip).collect(Collectors.toSet());
        List<String> missing = Arrays.stream(languages.split("\\+")).filter(lang -> !installed.contains(lang))
                .toList();
        if (!missing.isEmpty()) {
            throw ReadFailure.unreadable("Language data missing: " + String.join(", ", missing));
        }
        return new EngineInfo("tesseract", version, languages, languageData());
    }

    private String languageData() {
        if (!Files.isReadable(versionsFile)) {
            return UNKNOWN;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(versionsFile)) {
            properties.load(in);
        } catch (IOException e) {
            return UNKNOWN;
        }
        return properties.getProperty("tessdata", UNKNOWN);
    }
}

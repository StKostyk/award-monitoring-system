package ua.edu.chnu.awards.ocr;

import java.time.Duration;
import java.util.Map;

/**
 * Limits and settings of the engine, read from the environment with the defaults of ADR-025.
 *
 * @param port the HTTP port
 * @param maxBytes the largest accepted input
 * @param maxPixels the largest image or rendered page
 * @param maxPages the PDF pages that are read
 * @param timeout the time limit of one job
 * @param waiting the jobs that may wait while one runs
 * @param languages the Tesseract languages
 * @param preprocess whether raster pages are deskewed and stretched before reading (on by default)
 * @param kind whether the kind word of the first page is recognised from the image (on by default)
 */
public record EngineLimits(int port, long maxBytes, long maxPixels, int maxPages, Duration timeout, int waiting,
                           String languages, boolean preprocess, boolean kind) {

    private static final int DEFAULT_PORT = 8090;
    private static final long DEFAULT_MAX_BYTES = 10L * 1024 * 1024;
    private static final long DEFAULT_MAX_PIXELS = 40_000_000L;
    private static final int DEFAULT_MAX_PAGES = 2;
    private static final long DEFAULT_TIMEOUT_SECONDS = 25;
    private static final int DEFAULT_WAITING = 8;

    /**
     * Reads the limits from environment variables ({@code OCR_PORT}, {@code OCR_MAX_BYTES}, {@code OCR_MAX_PIXELS},
     * {@code OCR_MAX_PAGES}, {@code OCR_TIMEOUT_SECONDS}, {@code OCR_QUEUE}, {@code OCR_LANGUAGES},
     * {@code OCR_PREPROCESS}, {@code OCR_KIND}).
     *
     * @param env the environment
     * @return the limits
     */
    public static EngineLimits fromEnvironment(Map<String, String> env) {
        return new EngineLimits(
                Integer.parseInt(env.getOrDefault("OCR_PORT", String.valueOf(DEFAULT_PORT))),
                Long.parseLong(env.getOrDefault("OCR_MAX_BYTES", String.valueOf(DEFAULT_MAX_BYTES))),
                Long.parseLong(env.getOrDefault("OCR_MAX_PIXELS", String.valueOf(DEFAULT_MAX_PIXELS))),
                Integer.parseInt(env.getOrDefault("OCR_MAX_PAGES", String.valueOf(DEFAULT_MAX_PAGES))),
                Duration.ofSeconds(Long.parseLong(
                        env.getOrDefault("OCR_TIMEOUT_SECONDS", String.valueOf(DEFAULT_TIMEOUT_SECONDS)))),
                Integer.parseInt(env.getOrDefault("OCR_QUEUE", String.valueOf(DEFAULT_WAITING))),
                env.getOrDefault("OCR_LANGUAGES", "ukr+eng"),
                Boolean.parseBoolean(env.getOrDefault("OCR_PREPROCESS", "true")),
                Boolean.parseBoolean(env.getOrDefault("OCR_KIND", "true")));
    }
}

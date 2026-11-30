package ua.edu.chnu.awards.ocr;

/**
 * The engine that produced a result.
 *
 * @param name the engine name
 * @param version the engine version
 * @param languages the languages, e.g. {@code ukr+eng}
 * @param languageData the version of the language data packages
 */
public record EngineInfo(String name, String version, String languages, String languageData) {
}

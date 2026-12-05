package ua.edu.chnu.awards.ocr;

/**
 * The engine that produced a result.
 *
 * @param name the engine name
 * @param version the engine version
 * @param languages the languages, e.g. {@code ukr+eng}
 * @param languageData the version of the language data packages
 * @param kindModel the version of the kind model, or {@code off}
 */
public record EngineInfo(String name, String version, String languages, String languageData, String kindModel) {

    /**
     * An engine without a kind model.
     *
     * @param name the engine name
     * @param version the engine version
     * @param languages the languages
     * @param languageData the version of the language data packages
     */
    public EngineInfo(String name, String version, String languages, String languageData) {
        this(name, version, languages, languageData, KindRecognizer.OFF);
    }

    /**
     * Copies this description with a kind model version.
     *
     * @param model the model version
     * @return the description
     */
    public EngineInfo withKindModel(String model) {
        return new EngineInfo(name, version, languages, languageData, model);
    }
}

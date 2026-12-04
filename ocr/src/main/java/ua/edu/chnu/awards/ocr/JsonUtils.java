package ua.edu.chnu.awards.ocr;

import java.util.Locale;

/**
 * Writes the few JSON documents of the engine without a JSON library.
 */
public final class JsonUtils {

    private static final int CONTROL_LIMIT = 0x20;
    private static final int INITIAL_CAPACITY = 16_384;
    private static final String CONFIDENCE_FORMAT = "%.4f";

    private JsonUtils() {
    }

    /**
     * Writes a read result.
     *
     * @param result the result
     * @return the JSON document
     */
    public static String result(ReadResult result) {
        StringBuilder json = new StringBuilder(INITIAL_CAPACITY);
        json.append("{\"source\":").append(quote(result.source()))
                .append(",\"text\":").append(quote(result.text()))
                .append(",\"confidence\":").append(number(result.confidence()))
                .append(",\"millis\":").append(result.millis())
                .append(",\"engine\":").append(engine(result.engine()));
        if (result.kind() != null) {
            kind(json, result.kind());
        }
        json.append(",\"pages\":[");
        for (int i = 0; i < result.pages().size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            page(json, result.pages().get(i));
        }
        return json.append("]}").toString();
    }

    /**
     * Writes the engine description.
     *
     * @param engine the engine
     * @return the JSON object
     */
    public static String engine(EngineInfo engine) {
        return "{\"name\":" + quote(engine.name()) + ",\"version\":" + quote(engine.version())
                + ",\"languages\":" + quote(engine.languages())
                + ",\"languageData\":" + quote(engine.languageData())
                + ",\"kindModel\":" + quote(engine.kindModel()) + "}";
    }

    private static void kind(StringBuilder json, KindFinding kind) {
        TextBands.Box box = kind.box();
        json.append(",\"kind\":{\"value\":").append(quote(kind.value()))
                .append(",\"probability\":").append(number(kind.probability()))
                .append(",\"page\":").append(kind.page())
                .append(",\"box\":{\"left\":").append(box.left()).append(",\"top\":").append(box.top())
                .append(",\"width\":").append(box.width()).append(",\"height\":").append(box.height()).append("}}");
    }

    /**
     * Writes an error answer.
     *
     * @param failure the failure
     * @return the JSON document
     */
    public static String error(ReadFailure failure) {
        return "{\"status\":" + failure.status() + ",\"code\":" + quote(failure.code())
                + ",\"detail\":" + quote(failure.getMessage()) + "}";
    }

    /**
     * Quotes and escapes a string.
     *
     * @param value the string
     * @return the JSON string literal
     */
    public static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < CONTROL_LIMIT) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    private static void page(StringBuilder json, OcrPage page) {
        json.append("{\"number\":").append(page.number())
                .append(",\"width\":").append(page.width())
                .append(",\"height\":").append(page.height())
                .append(",\"confidence\":").append(number(page.confidence()));
        if (page.features() != null) {
            json.append(",\"angle\":").append(number(page.features().angle()))
                    .append(",\"grayRange\":").append(number(page.features().grayRange()));
        }
        json.append(",\"text\":").append(quote(page.text()))
                .append(",\"words\":[");
        for (int i = 0; i < page.words().size(); i++) {
            OcrWord word = page.words().get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"text\":").append(quote(word.text()))
                    .append(",\"confidence\":").append(number(word.confidence()))
                    .append(",\"box\":{\"left\":").append(word.left())
                    .append(",\"top\":").append(word.top())
                    .append(",\"width\":").append(word.width())
                    .append(",\"height\":").append(word.height()).append("}}");
        }
        json.append("]}");
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, CONFIDENCE_FORMAT, value);
    }
}

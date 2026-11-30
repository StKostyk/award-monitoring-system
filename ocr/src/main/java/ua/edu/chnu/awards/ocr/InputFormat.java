package ua.edu.chnu.awards.ocr;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The four input formats the engine accepts, with their media type and the file extension of the working copy.
 */
public enum InputFormat {
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg"),
    WEBP("image/webp", "webp"),
    PDF("application/pdf", "pdf");

    private final String mediaType;
    private final String extension;

    InputFormat(String mediaType, String extension) {
        this.mediaType = mediaType;
        this.extension = extension;
    }

    /**
     * Finds the format declared by a {@code Content-Type} header, ignoring parameters such as a charset.
     *
     * @param contentType the header value, may be null
     * @return the format, or empty when the type is not one of the four
     */
    public static Optional<InputFormat> fromContentType(String contentType) {
        if (contentType == null) {
            return Optional.empty();
        }
        String type = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(format -> format.mediaType.equals(type)).findFirst();
    }

    /**
     * Returns the media type.
     *
     * @return the media type, e.g. {@code image/png}
     */
    public String mediaType() {
        return mediaType;
    }

    /**
     * Returns the extension used for the working copy.
     *
     * @return the extension without a dot
     */
    public String extension() {
        return extension;
    }
}

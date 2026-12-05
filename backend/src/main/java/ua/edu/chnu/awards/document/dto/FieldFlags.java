package ua.edu.chnu.awards.document.dto;

import java.util.List;

/**
 * The fields of a document a reviewer marked as read wrong (AC-4.4).
 *
 * @param fields the flagged field keys
 */
public record FieldFlags(List<String> fields) {

    /**
     * Keeps a copy of the fields.
     */
    public FieldFlags {
        fields = List.copyOf(fields);
    }
}

package ua.edu.chnu.awards.document.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The fields of a document a reviewer names as read wrong; the set replaces the earlier marks (AC-4.4).
 *
 * @param fields the field keys; an empty list removes every mark, null is refused
 */
public record FieldFlagsRequest(List<String> fields) {

    /**
     * Copies the field keys; a null list stays null (refused as missing), null keys stay (refused as not read).
     *
     * @param fields the field keys
     */
    public FieldFlagsRequest {
        if (fields != null) {
            fields = Collections.unmodifiableList(new ArrayList<>(fields));
        }
    }
}

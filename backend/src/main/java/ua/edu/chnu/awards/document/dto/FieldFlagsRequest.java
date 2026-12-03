package ua.edu.chnu.awards.document.dto;

import java.util.List;

/**
 * The fields of a document a reviewer names as read wrong; the set replaces the earlier marks (AC-4.4).
 *
 * @param fields the field keys; an empty list removes every mark, null is refused
 */
public record FieldFlagsRequest(List<String> fields) {
}

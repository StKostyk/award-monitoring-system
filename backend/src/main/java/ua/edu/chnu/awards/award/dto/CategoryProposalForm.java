package ua.edu.chnu.awards.award.dto;

import ua.edu.chnu.awards.award.entity.RecognitionLevel;

/**
 * A new category proposed for the caller's draft.
 *
 * @param name    the proposed name, up to 100 characters
 * @param level   the closest recognition level, whose root category the draft takes meanwhile
 * @param note    optional note to the administrator, up to 500 characters
 * @param version version of the draft last read
 */
public record CategoryProposalForm(String name, RecognitionLevel level, String note, Long version) {
}

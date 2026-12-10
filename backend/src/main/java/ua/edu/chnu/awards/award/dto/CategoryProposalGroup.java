package ua.edu.chnu.awards.award.dto;

import java.util.List;

import ua.edu.chnu.awards.award.entity.RecognitionLevel;

/**
 * Awards waiting with the same proposed category: one name, compared without case, at one level.
 *
 * @param name   the proposed name as first entered
 * @param level  the level the awards are counted at meanwhile
 * @param awards how many awards wait for it
 * @param notes  the distinct notes sent with it
 */
public record CategoryProposalGroup(String name, RecognitionLevel level, long awards, List<String> notes) {

    public CategoryProposalGroup {
        notes = List.copyOf(notes);
    }
}

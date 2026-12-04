package ua.edu.chnu.awards.award.dto;

import java.time.LocalDate;

import ua.edu.chnu.awards.award.entity.AwardStatus;

/**
 * An award of the same block that may be the one being entered (story 3.4.6).
 *
 * @param id               identifier
 * @param title            English title
 * @param titleUk          Ukrainian title
 * @param awardDate        when it was granted
 * @param status           status of the award
 * @param matchProbability the probability that both are the same award, rounded to three digits
 */
public record DuplicateMatch(Long id, String title, String titleUk, LocalDate awardDate, AwardStatus status,
                             double matchProbability) {
}

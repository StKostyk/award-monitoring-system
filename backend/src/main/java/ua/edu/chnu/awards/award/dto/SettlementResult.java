package ua.edu.chnu.awards.award.dto;

/**
 * Outcome of a settled proposal.
 *
 * @param category the category the awards now have
 * @param awards   how many awards moved to it
 */
public record SettlementResult(CategoryRef category, int awards) {
}

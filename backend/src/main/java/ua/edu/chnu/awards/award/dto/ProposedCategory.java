package ua.edu.chnu.awards.award.dto;

/**
 * A category proposed for an award when none of the catalogue fits; the award keeps the root category of the
 * closest level until an administrator settles the proposal.
 *
 * @param name the proposed name
 * @param note optional note to the administrator
 */
public record ProposedCategory(String name, String note) {
}

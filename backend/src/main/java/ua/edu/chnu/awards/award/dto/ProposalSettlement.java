package ua.edu.chnu.awards.award.dto;

import ua.edu.chnu.awards.award.entity.RecognitionLevel;

/**
 * How a proposed category is settled: mapped to an existing category when {@code categoryId} is given, otherwise
 * added under the root category of its level with the names given.
 *
 * @param name       the proposed name, compared without case
 * @param level      the level of the waiting awards
 * @param categoryId the existing active category to map to, null to add a new one
 * @param newName    English name of the new category, required when adding
 * @param newNameUk  Ukrainian name of the new category
 */
public record ProposalSettlement(String name, RecognitionLevel level, Long categoryId, String newName,
                                 String newNameUk) {
}

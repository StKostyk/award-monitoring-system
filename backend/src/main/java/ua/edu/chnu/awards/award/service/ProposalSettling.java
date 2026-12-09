package ua.edu.chnu.awards.award.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.award.dto.CategoryRef;
import ua.edu.chnu.awards.award.dto.ProposalSettlement;
import ua.edu.chnu.awards.award.dto.SettlementResult;
import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardCategory;
import ua.edu.chnu.awards.award.repository.AwardCategoryRepository;
import ua.edu.chnu.awards.award.repository.AwardRepository;
import ua.edu.chnu.awards.common.web.ApiProblemException;
import ua.edu.chnu.awards.common.web.FieldViolation;

import lombok.RequiredArgsConstructor;

/**
 * An administrator settles a proposed category: adds it to the catalogue or maps it to an existing category, and
 * every award waiting with it moves to that category.
 */
@Service
@RequiredArgsConstructor
public class ProposalSettling {

    private final AwardRepository awards;
    private final AwardCategoryRepository categories;
    private final CategoryProposals proposals;
    private final AwardHistory history;

    /**
     * Settles a proposal: maps its awards to an existing active category, or adds a new category under the root
     * category of the level and moves its awards there. Each award gets a version noting the change, and the
     * impact score of a submitted award follows the level of its new category.
     *
     * @param settlement the proposal and what it becomes
     * @return the category and how many awards moved
     * @throws ApiProblemException 404 {@code proposal-not-found} when no award waits with it; 422
     *                             {@code validation-failed} for an unknown category or a missing or taken name
     */
    @Transactional
    public SettlementResult settle(ProposalSettlement settlement) {
        List<Award> waiting = settlement.name() == null || settlement.level() == null ? List.of()
            : locked(settlement);
        if (waiting.isEmpty()) {
            throw new ApiProblemException(HttpStatus.NOT_FOUND, "proposal-not-found",
                "No award waits with this proposed category");
        }
        AwardCategory target = settlement.categoryId() == null ? added(settlement) : existing(settlement.categoryId());
        String comment = "Proposed category «" + waiting.get(0).getProposedCategory() + "» settled as «"
            + target.getName() + "»";
        for (Award award : waiting) {
            award.setCategory(target);
            award.setProposedCategory(null);
            award.setProposedCategoryNote(null);
            if (award.getImpactScore() != null) {
                award.setImpactScore(target.getLevel().baseScore());
            }
            history.proposalSettled(awards.saveAndFlush(award), comment);
        }
        return new SettlementResult(new CategoryRef(target.getId(), target.getName(), target.getNameUk(),
            target.getLevel()), waiting.size());
    }

    private List<Award> locked(ProposalSettlement settlement) {
        List<Long> ids = awards.findIdsByProposal(settlement.name(), settlement.level());
        if (ids.isEmpty()) {
            return List.of();
        }
        String name = settlement.name().strip();
        return awards.findAllForUpdate(ids).stream()
            .filter(award -> name.equalsIgnoreCase(award.getProposedCategory())
                && award.getCategory().getLevel() == settlement.level())
            .toList();
    }

    private AwardCategory existing(long categoryId) {
        return categories.findById(categoryId).filter(AwardCategory::isActive)
            .orElseThrow(() -> ApiProblemException.validationFailed("The category is not available",
                List.of(new FieldViolation("categoryId", "invalid", "Choose an active category"))));
    }

    private AwardCategory added(ProposalSettlement settlement) {
        String name = CategoryProposals.clean(settlement.newName());
        String nameUk = CategoryProposals.clean(settlement.newNameUk());
        List<FieldViolation> errors = new ArrayList<>();
        CategoryProposals.textError("newName", name, CategoryProposals.NAME_MAX, true).ifPresent(errors::add);
        CategoryProposals.textError("newNameUk", nameUk, CategoryProposals.NAME_MAX, false)
            .ifPresent(errors::add);
        if (errors.isEmpty() && categories.existsByNameIgnoreCase(name)) {
            errors.add(new FieldViolation("newName", "taken", "A category with this name already exists"));
        }
        if (!errors.isEmpty()) {
            throw ApiProblemException.validationFailed("The new category has invalid fields", errors);
        }
        AwardCategory root = proposals.rootOf(settlement.level())
            .orElseThrow(() -> ApiProblemException.validationFailed("The level has no category",
                List.of(new FieldViolation(CategoryProposals.LEVEL, "invalid", "The level has no category"))));
        return categories.saveAndFlush(AwardCategory.builder()
            .name(name)
            .nameUk(nameUk)
            .level(root.getLevel())
            .parent(root)
            .sortOrder(categories.lastSortOrderUnder(root).orElse(root.getSortOrder()) + 1)
            .active(true)
            .system(false)
            .build());
    }
}

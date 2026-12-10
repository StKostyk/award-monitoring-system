package ua.edu.chnu.awards.award.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.edu.chnu.awards.award.dto.AwardResponse;
import ua.edu.chnu.awards.award.dto.CategoryProposalForm;
import ua.edu.chnu.awards.award.dto.CategoryProposalGroup;
import ua.edu.chnu.awards.award.dto.ProposalSettlement;
import ua.edu.chnu.awards.award.dto.SettlementResult;
import ua.edu.chnu.awards.award.service.CategoryProposals;
import ua.edu.chnu.awards.award.service.ProposalSettling;

import lombok.RequiredArgsConstructor;

/**
 * Categories proposed when none of the catalogue fits: proposed on a draft by whoever enters it, settled by an
 * administrator.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CategoryProposalController {

    private static final String CAN_SETTLE = "@access.require('system:configure')";

    private final CategoryProposals proposals;
    private final ProposalSettling settling;

    /**
     * Proposes a new category for the caller's draft.
     *
     * @param id   the draft
     * @param form name, closest level, optional note and the version last read
     * @return the draft with the root category of the level and its new version
     */
    @PutMapping("/awards/{id}/category-proposal")
    @PreAuthorize(AwardPermissionConstants.CAN_UPDATE)
    public AwardResponse propose(@PathVariable long id, @RequestBody CategoryProposalForm form) {
        return proposals.propose(id, form);
    }

    /**
     * Proposals still waiting, grouped by name and level.
     *
     * @return the groups, oldest first
     */
    @GetMapping("/category-proposals")
    @PreAuthorize(CAN_SETTLE)
    public List<CategoryProposalGroup> waiting() {
        return proposals.waiting();
    }

    /**
     * Adds the proposed category or maps it to an existing one; its awards follow.
     *
     * @param settlement the proposal and what it becomes
     * @return the category and how many awards moved
     */
    @PostMapping("/category-proposals/settlement")
    @PreAuthorize(CAN_SETTLE)
    public SettlementResult settle(@RequestBody ProposalSettlement settlement) {
        return settling.settle(settlement);
    }
}

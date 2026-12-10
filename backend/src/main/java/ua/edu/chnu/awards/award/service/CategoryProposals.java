package ua.edu.chnu.awards.award.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.award.dto.AwardResponse;
import ua.edu.chnu.awards.award.dto.CategoryProposalForm;
import ua.edu.chnu.awards.award.dto.CategoryProposalGroup;
import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardCategory;
import ua.edu.chnu.awards.award.entity.RecognitionLevel;
import ua.edu.chnu.awards.award.mapper.AwardMapper;
import ua.edu.chnu.awards.award.repository.AwardCategoryRepository;
import ua.edu.chnu.awards.award.repository.AwardRepository;
import ua.edu.chnu.awards.common.web.ApiProblemException;
import ua.edu.chnu.awards.common.web.FieldViolation;

import lombok.RequiredArgsConstructor;

/**
 * Categories proposed when none of the catalogue fits: the draft takes the root category of the closest level,
 * so it can be submitted and is counted at that level until an administrator settles the proposal.
 */
@Service
@RequiredArgsConstructor
public class CategoryProposals {

    static final int NAME_MAX = 100;
    static final int NOTE_MAX = 500;
    private static final String NAME = "name";
    static final String LEVEL = "level";
    private static final String REQUIRED = "required";
    private static final String TOO_LONG = "too-long";

    private final AwardRepository awards;
    private final AwardCategoryRepository categories;
    private final AwardOwnership ownership;
    private final AwardHistory history;
    private final AwardWarnings warnings;
    private final AwardMapper mapper;

    /**
     * Proposes a new category for the caller's draft, replacing an earlier proposal; the draft's category becomes
     * the root category of the level.
     *
     * @param awardId the draft
     * @param form    name, level, note and the version last read
     * @return the draft with its new version
     * @throws ApiProblemException 422 {@code validation-failed} for a missing or too long name or note, or a level
     *                             without an active root category; 409 when stale or submitted
     */
    @Transactional
    public AwardResponse propose(long awardId, CategoryProposalForm form) {
        Award award = ownership.lockedDraft(awardId);
        ownership.requireVersion(award, form.version());
        String name = clean(form.name());
        String note = clean(form.note());
        List<FieldViolation> errors = new ArrayList<>();
        textError(NAME, name, NAME_MAX, true).ifPresent(errors::add);
        textError("note", note, NOTE_MAX, false).ifPresent(errors::add);
        Optional<AwardCategory> root = Optional.ofNullable(form.level()).flatMap(this::rootOf);
        if (root.isEmpty()) {
            errors.add(new FieldViolation(LEVEL, form.level() == null ? REQUIRED : "invalid",
                "Choose the closest recognition level"));
        }
        if (!errors.isEmpty()) {
            throw ApiProblemException.validationFailed("The proposed category has invalid fields", errors);
        }
        award.setCategory(root.orElseThrow());
        award.setProposedCategory(name);
        award.setProposedCategoryNote(note);
        Award saved = awards.saveAndFlush(award);
        history.updated(saved);
        return mapper.toResponse(saved, null, warnings.of(saved));
    }

    /**
     * Proposals still waiting, one entry per name and level, oldest first.
     *
     * @return the waiting proposals
     */
    @Transactional(readOnly = true)
    public List<CategoryProposalGroup> waiting() {
        Map<String, List<Award>> groups = new LinkedHashMap<>();
        for (Award award : awards.findWithProposedCategory()) {
            groups.computeIfAbsent(key(award.getProposedCategory(), award.getCategory().getLevel()),
                k -> new ArrayList<>()).add(award);
        }
        return groups.values().stream().map(CategoryProposals::group).toList();
    }

    Optional<AwardCategory> rootOf(RecognitionLevel level) {
        return categories.findFirstByParentIsNullAndLevelAndActiveTrueOrderBySortOrderAsc(level);
    }

    private static CategoryProposalGroup group(List<Award> members) {
        Award first = members.get(0);
        Set<String> notes = new LinkedHashSet<>();
        members.stream().map(Award::getProposedCategoryNote).filter(Objects::nonNull).forEach(notes::add);
        return new CategoryProposalGroup(first.getProposedCategory(), first.getCategory().getLevel(), members.size(),
            List.copyOf(notes));
    }

    private static String key(String name, RecognitionLevel level) {
        return name.strip().toLowerCase(Locale.ROOT) + '\u0000' + level.name();
    }

    static Optional<FieldViolation> textError(String field, String value, int max, boolean required) {
        if (value == null) {
            return required ? Optional.of(new FieldViolation(field, REQUIRED, "A name is required")) : Optional.empty();
        }
        return value.length() > max
            ? Optional.of(new FieldViolation(field, TOO_LONG, "At most " + max + " characters"))
            : Optional.empty();
    }

    static String clean(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}

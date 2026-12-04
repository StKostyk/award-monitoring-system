package ua.edu.chnu.awards.award.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.award.config.DuplicateProperties;
import ua.edu.chnu.awards.award.dto.DuplicateMatch;
import ua.edu.chnu.awards.award.entity.AwardStatus;

import lombok.RequiredArgsConstructor;

/**
 * Finds possible duplicates by the Fellegi-Sunter model (story 3.4.6): among the candidate pairs of the same block
 * (personal awards among the personal awards of the same owner, unit awards among the awards of the same unit,
 * whoever entered them, leaving out the drafts of other people, which only their owner may see), those with a title
 * similarity of at least 0.5 whose duplicate probability reaches the configured value. Personal and unit awards are
 * never compared with each other.
 */
@Component
@RequiredArgsConstructor
public class DuplicateFinder {

    /**
     * The title similarity of the import screening of past awards, which keeps the rule before 3.4.6.
     */
    static final double THRESHOLD = 0.6;

    private static final int REPORTED_TITLE_LEVEL = 2;
    private static final double ROUNDING = 1000.0;
    private static final String QUERY = DuplicateSqlUtils.pairs(
        "a.award_id as award_id, b.award_id as match_id, b.title, b.title_uk, b.award_date, b.status",
        "a.award_id in (:ids) and (b.user_id = a.user_id or b.status <> 'DRAFT') order by a.award_id, b.award_id");

    private final NamedParameterJdbcTemplate jdbc;
    private final DuplicateModel model;
    private final DuplicateProperties properties;

    /**
     * The possible duplicates of each award.
     *
     * @param awardIds the awards to check
     * @return the matches by award id; awards without matches are absent
     */
    public Map<Long, List<DuplicateMatch>> matches(Collection<Long> awardIds) {
        Map<Long, List<DuplicateMatch>> found = new LinkedHashMap<>();
        if (awardIds.isEmpty()) {
            return found;
        }
        jdbc.query(QUERY, Map.of("ids", awardIds), row -> {
            double probability = model.probability(List.of(row.getInt("title_level"), row.getInt("date_level"),
                row.getInt("issuer_level"), row.getInt("category_level"), row.getInt("file_level")));
            if (row.getInt("title_level") <= REPORTED_TITLE_LEVEL && probability >= properties.probability()) {
                found.computeIfAbsent(row.getLong("award_id"), id -> new ArrayList<>()).add(new DuplicateMatch(
                    row.getLong("match_id"), row.getString("title"), row.getString("title_uk"),
                    row.getObject("award_date", LocalDate.class), AwardStatus.valueOf(row.getString("status")),
                    Math.round(probability * ROUNDING) / ROUNDING));
            }
        });
        return found;
    }
}

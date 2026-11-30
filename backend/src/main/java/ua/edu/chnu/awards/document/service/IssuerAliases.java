package ua.edu.chnu.awards.document.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Issuer names learned from corrections (AC-5.2, AC-5.3): an owner's own vote applies at once, another owner's
 * value once at least two owners voted for it (the caller accepts that value only when it names a known issuer).
 */
@Component
@RequiredArgsConstructor
public class IssuerAliases {

    /** The field the votes are about. */
    public static final String FIELD = "AWARDING_ORGANIZATION";
    /** Owners needed before a value applies to everyone. */
    public static final int SHARED_VOTES = 2;

    private static final String OWN = """
        select value from ocr_alias_votes
         where field = :field and recognised = :recognised and user_id = :userId
        """;
    private static final String SHARED = """
        select value from ocr_alias_votes
         where field = :field and recognised = :recognised
         group by value
        having count(distinct user_id) >= :votes
         order by count(distinct user_id) desc, max(created_at) desc, value
         limit 1
        """;
    private static final String VOTE = """
        insert into ocr_alias_votes (field, recognised, value, user_id)
        values (:field, :recognised, :value, :userId)
        on conflict (field, recognised, user_id)
        do update set value = excluded.value, created_at = now()
        """;

    private final NamedParameterJdbcTemplate jdbc;

    /**
     * The learned name for a recognised issuer.
     *
     * @param ownerId    the owner of the award being read
     * @param recognised the suggestion as read, normalised with {@link SimilarityUtils#normalise(String)}
     * @return the owner's own vote, else the value most owners voted for when at least two did
     */
    public Optional<Alias> lookup(long ownerId, String recognised) {
        Map<String, Object> params = Map.of("field", FIELD, "recognised", recognised, "userId", ownerId,
            "votes", SHARED_VOTES);
        List<String> own = jdbc.queryForList(OWN, params, String.class);
        if (!own.isEmpty()) {
            return Optional.of(new Alias(own.getFirst(), true));
        }
        return jdbc.queryForList(SHARED, params, String.class).stream().findFirst()
            .map(value -> new Alias(value, false));
    }

    /**
     * Records or replaces the owner's vote.
     *
     * @param ownerId    the owner
     * @param recognised the suggestion as read, normalised
     * @param value      the submitted value
     */
    public void vote(long ownerId, String recognised, String value) {
        jdbc.update(VOTE, Map.of("field", FIELD, "recognised", recognised, "value", value, "userId", ownerId));
    }

    /**
     * A learned name.
     *
     * @param value the name voted for
     * @param own   whether the owner cast the vote; another owner's value applies only when it names a known issuer
     */
    public record Alias(String value, boolean own) {
    }
}

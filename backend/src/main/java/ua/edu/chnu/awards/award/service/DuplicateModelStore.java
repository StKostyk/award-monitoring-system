package ua.edu.chnu.awards.award.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.award.dto.DuplicateFit;
import ua.edu.chnu.awards.award.dto.DuplicateParameters;
import ua.edu.chnu.awards.award.service.DuplicateModelUtils.Pattern;

import lombok.RequiredArgsConstructor;

/**
 * The stored fits of the duplicate model and the candidate pairs of the database (story 3.4.6, AC-6.3).
 */
@Component
@RequiredArgsConstructor
public class DuplicateModelStore {

    static final int PER_BLOCK = 200;

    private static final String LOCK =
        "select count(*) from (select pg_advisory_xact_lock(hashtext('duplicate-fit'))) l";
    private static final String LATEST = """
        select parameters::text from duplicate_model_fits order by fitted_at desc, fit_id desc limit 1
        """;
    private static final String PATTERNS = """
        select title_level, date_level, issuer_level, category_level, file_level, count(*) as pairs
          from (select p.*, row_number() over (partition by p.unit_id, p.owner_id
                                               order by p.award_id, p.match_id) as taken
                  from (:pairs) p) q
         where q.taken <= :perBlock
         group by 1, 2, 3, 4, 5
         order by 1, 2, 3, 4, 5
        """.replace(":pairs", DuplicateSqlUtils.pairs("a.award_id, b.award_id as match_id,"
            + " a.recipient_org_id as unit_id, case when a.recipient_org_id is null then a.user_id end as owner_id",
            "a.award_id < b.award_id"));
    private static final String INSERT = """
        insert into duplicate_model_fits (source, pairs, match_share, parameters, iterations, log_likelihood)
        values (:source, :pairs, :matchShare, cast(:parameters as jsonb), :iterations, :logLikelihood)
        returning fit_id
        """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;

    /**
     * Takes the transaction-scoped advisory lock of the fit, so two instances fit one after the other.
     */
    public void lock() {
        jdbc.queryForObject(LOCK, Map.of(), Long.class);
    }

    /**
     * The parameters of the latest fit.
     *
     * @return the parameters, empty before the first run of the job
     */
    public Optional<DuplicateParameters> latest() {
        return jdbc.queryForList(LATEST, Map.of(), String.class).stream().findFirst().map(this::read);
    }

    /**
     * The comparison vectors of the candidate pairs of the database, each pair once and at most 200 per block, so
     * one owner or unit cannot shape the fit.
     *
     * @return the distinct vectors with their pair counts
     */
    public List<Pattern> patterns() {
        return jdbc.query(PATTERNS, Map.of("perBlock", PER_BLOCK), (rs, row) -> new Pattern(List.of(
            rs.getInt("title_level"), rs.getInt("date_level"), rs.getInt("issuer_level"), rs.getInt("category_level"),
            rs.getInt("file_level")), rs.getLong("pairs")));
    }

    /**
     * Stores a fit.
     *
     * @param fit the fit, its source and counts
     * @return the fit identifier
     */
    public long insert(DuplicateFit fit) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
            .addValue("source", fit.source())
            .addValue("pairs", fit.pairs())
            .addValue("matchShare", fit.matchShare())
            .addValue("parameters", json(fit.parameters()))
            .addValue("iterations", fit.iterations())
            .addValue("logLikelihood", fit.logLikelihood());
        return Objects.requireNonNull(jdbc.queryForObject(INSERT, parameters, Long.class));
    }

    private DuplicateParameters read(String json) {
        try {
            return mapper.readValue(json, DuplicateParameters.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored duplicate model is not readable", e);
        }
    }

    private String json(DuplicateParameters parameters) {
        try {
            return mapper.writeValueAsString(parameters);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Duplicate model is not writable", e);
        }
    }
}

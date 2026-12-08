package ua.edu.chnu.awards.document.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.common.AdvisoryLockUtils;
import ua.edu.chnu.awards.document.dto.ErrorStep;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;
import ua.edu.chnu.awards.document.dto.RiskCurvePoint;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.UnitBin;

import lombok.RequiredArgsConstructor;

/**
 * The stored document check thresholds and the reviewer-marked calibration documents (story 3.4.5).
 */
@Component
@RequiredArgsConstructor
public class RiskThresholdStore {

    private static final TypeReference<List<RiskCurvePoint>> CURVE = new TypeReference<>() {
    };
    private static final TypeReference<List<ErrorStep>> STEPS = new TypeReference<>() {
    };
    private static final String LOCK = AdvisoryLockUtils.transactionLock(AdvisoryLockUtils.OCR_RISK);
    private static final String LATEST = """
        select threshold, epsilon, delta, guarantee, source, units, errors, computed_at, curve::text as curve
          from ocr_risk_thresholds
         order by computed_at desc, computation_id desc
         limit 1
        """;
    private static final String LATEST_STEPS = """
        select error_steps::text as steps
          from ocr_risk_thresholds
         order by computed_at desc, computation_id desc
         limit 1
        """;
    private static final String MARKS = """
        select floor(u.lowest * 100) / 100 as lowest, count(*) as units, count(*) filter (where u.wrong) as wrong
          from (select r.document_id, min(r.confidence) as lowest, bool_or(r.flagged) as wrong
                  from ocr_field_reviews r
                  join documents d on d.document_id = r.document_id
                 where d.processing_status = 'VERIFIED'
                   and d.audit_sample
                   and r.field in ('titleUk', 'awardingOrganization', 'awardDate')
                 group by r.document_id
                having max(r.reviewed_at) >= :since) u
         group by 1
         order by 1
        """;
    private static final String INSERT = """
        insert into ocr_risk_thresholds (threshold, epsilon, delta, guarantee, source, units, errors, curve,
                                         error_steps, computed_at)
        values (:threshold, :epsilon, :delta, :guarantee, :source, :units, :errors, cast(:curve as jsonb),
                cast(:steps as jsonb), :computedAt)
        returning computation_id
        """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;

    /**
     * Takes the transaction-scoped advisory lock of the computation, so two instances store one change once.
     */
    public void lock() {
        jdbc.queryForObject(LOCK, Map.of(), Long.class);
    }

    /**
     * The latest stored threshold.
     *
     * @return the threshold, empty before the first run of the job
     */
    public Optional<OcrRiskThreshold> latest() {
        return jdbc.query(LATEST, Map.of(), (rs, row) -> threshold(rs)).stream().findFirst();
    }

    /**
     * The monotone estimate of document error stored with the latest threshold (story 9.7.20).
     *
     * @return the steps, lowest probability first; empty before the first run or when that run stored none
     */
    public Optional<List<ErrorStep>> latestSteps() {
        return jdbc.query(LATEST_STEPS, Map.of(), (rs, row) -> rs.getString("steps")).stream()
            .filter(Objects::nonNull)
            .findFirst()
            .map(this::steps);
    }

    /**
     * The verified documents of the audit sample with reviewer marks, grouped by their lowest field probability
     * (AC-5.3, 3.4.18).
     *
     * @param since the earliest mark that counts
     * @return the bins, lowest first
     */
    public List<UnitBin> marks(Instant since) {
        return jdbc.query(MARKS, Map.of("since", Timestamp.from(since)), (rs, row) ->
            new UnitBin(rs.getBigDecimal("lowest"), rs.getInt("units"), rs.getInt("wrong")));
    }

    /**
     * Stores a computed threshold.
     *
     * @param threshold the threshold, its guarantee, source and curve
     * @param steps     the monotone estimate of document error over the same calibration documents
     * @return the computation identifier
     */
    public long insert(OcrRiskThreshold threshold, List<ErrorStep> steps) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
            .addValue("threshold", threshold.threshold())
            .addValue("epsilon", threshold.epsilon())
            .addValue("delta", threshold.delta())
            .addValue("guarantee", threshold.guarantee())
            .addValue("source", threshold.source())
            .addValue("units", threshold.units())
            .addValue("errors", threshold.errors())
            .addValue("curve", json(threshold.curve()))
            .addValue("steps", json(steps))
            .addValue("computedAt", Timestamp.from(threshold.computedAt()));
        return Objects.requireNonNull(jdbc.queryForObject(INSERT, parameters, Long.class));
    }

    private OcrRiskThreshold threshold(ResultSet rs) throws SQLException {
        try {
            return new OcrRiskThreshold(rs.getBigDecimal("threshold"), rs.getBigDecimal("epsilon"),
                rs.getBigDecimal("delta"), rs.getString("guarantee"), rs.getString("source"), rs.getInt("units"),
                rs.getInt("errors"),
                rs.getTimestamp("computed_at").toInstant(), mapper.readValue(rs.getString("curve"), CURVE));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored threshold curve is not readable", e);
        }
    }

    private List<ErrorStep> steps(String json) {
        try {
            return mapper.readValue(json, STEPS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored error steps are not readable", e);
        }
    }

    private String json(List<?> values) {
        try {
            return mapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Threshold run is not writable", e);
        }
    }
}

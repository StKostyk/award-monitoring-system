package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.document.dto.ErrorStep;
import ua.edu.chnu.awards.document.dto.OcrMatchingShare;
import ua.edu.chnu.awards.document.dto.OcrRiskBound;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;

class RiskThresholdsTest {

    private static final int SHIPPED_UNITS = 206;

    private final RiskThresholdStore store = mock(RiskThresholdStore.class);
    private final FieldModel shipped = FieldModelFixture.shipped();

    @Test
    void ac5_3_the_model_file_ships_the_calibration_counts() {
        assertThat(shipped.shippedUnits()).isNotEmpty();
        assertThat(shipped.shippedUnits().stream().mapToInt(LearnThenTestUtils.UnitBin::units).sum())
            .isEqualTo(SHIPPED_UNITS);
        assertThat(FieldModel.disabled().shippedUnits()).isEmpty();
    }

    @Test
    void ac3_without_stored_steps_the_error_estimate_comes_from_the_shipped_counts() {
        when(store.latestSteps()).thenReturn(Optional.empty());
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        List<ErrorStep> steps = thresholds.errorSteps();

        assertThat(steps).isEqualTo(IsotonicErrorUtils.fit(shipped.shippedUnits()));
        assertThat(steps.stream().mapToInt(ErrorStep::units).sum()).isEqualTo(SHIPPED_UNITS);
        assertThat(steps.getFirst().error()).isEqualTo(1.0);
    }

    @Test
    void ac1_stored_steps_take_precedence_and_the_model_off_gives_none() {
        List<ErrorStep> stored = List.of(new ErrorStep(BigDecimal.ZERO, 3, 1));
        when(store.latestSteps()).thenReturn(Optional.of(stored));

        assertThat(new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true), OcrPropertiesHelper.risk())
            .errorSteps()).isEqualTo(stored);
        assertThat(new RiskThresholds(store, FieldModel.disabled(), OcrPropertiesHelper.reading(false),
            OcrPropertiesHelper.risk()).errorSteps()).isEmpty();
    }

    @Test
    void ac5_3_without_a_stored_run_the_shipped_counts_give_the_threshold() {
        when(store.latest()).thenReturn(Optional.empty());
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        OcrRiskThreshold current = thresholds.current();

        assertThat(current.source()).isEqualTo(OcrRiskThreshold.SHIPPED);
        assertThat(current.threshold()).isEqualByComparingTo("0.96");
        assertThat(current.units()).isEqualTo(SHIPPED_UNITS);
        assertThat(current.computedAt()).isNull();
        assertThat(current.curve()).isNotEmpty();
        assertThat(thresholds.inForce().value()).isEqualByComparingTo("0.96");
        assertThat(current.guarantee()).isEqualTo(OcrRiskThreshold.JOINT);
        assertThat(thresholds.bound()).isEqualTo(new OcrRiskBound(true, new BigDecimal("0.02"),
            new BigDecimal("0.10"), OcrRiskThreshold.JOINT, current.matching()));
        assertThat(current.matching().upper()).isGreaterThanOrEqualTo(current.matching().share());
    }

    @Test
    void ac4_5_with_the_model_off_the_reading_threshold_applies_and_no_bound_holds() {
        when(store.latest()).thenReturn(Optional.empty());
        RiskThresholds thresholds = new RiskThresholds(store, FieldModel.disabled(), OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        assertThat(thresholds.inForce().value()).isEqualByComparingTo("0.7");
        assertThat(thresholds.inForce().passes(new BigDecimal("0.7"))).isTrue();
        assertThat(thresholds.bound().guaranteed()).isFalse();
    }

    @Test
    void ac2_while_no_threshold_passed_nothing_matches_and_no_bound_is_shown() {
        RiskThresholds thresholds = OcrPropertiesHelper.thresholds(shipped, "1.00");

        assertThat(thresholds.current().found()).isFalse();
        assertThat(thresholds.inForce().value()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(thresholds.inForce().passes(BigDecimal.ONE)).isFalse();
        assertThat(thresholds.inForce().passes(new BigDecimal("1.0000"))).isFalse();
        assertThat(thresholds.bound().guaranteed()).isFalse();
    }

    @Test
    void ac3_a_found_threshold_passes_values_at_or_above_it() {
        RiskThresholds thresholds = OcrPropertiesHelper.thresholds(shipped, "0.96");

        assertThat(thresholds.current().found()).isTrue();
        assertThat(thresholds.inForce().passes(new BigDecimal("0.9600"))).isTrue();
        assertThat(thresholds.inForce().passes(new BigDecimal("0.9599"))).isFalse();
        assertThat(thresholds.inForce().passes(BigDecimal.ONE)).isTrue();
    }

    @Test
    void ac2_a_computation_without_a_threshold_is_stored_as_one_with_no_errors() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        OcrRiskThreshold none = thresholds.compute(List.of(new LearnThenTestUtils.UnitBin(BigDecimal.ONE, 10, 5)),
            OcrRiskThreshold.MARKS, null);

        assertThat(none.found()).isFalse();
        assertThat(none.threshold()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(none.errors()).isZero();
    }

    @Test
    void ac1_marks_of_the_configured_size_switch_to_the_conditional_guarantee() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());
        List<LearnThenTestUtils.UnitBin> bins = List.of(
            new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"), OcrPropertiesHelper.CONDITIONAL_MIN_UNITS, 10));

        OcrRiskThreshold computed = thresholds.compute(bins, OcrRiskThreshold.MARKS, null);

        assertThat(computed.guarantee()).isEqualTo(OcrRiskThreshold.CONDITIONAL);
        assertThat(computed.threshold()).isEqualByComparingTo("0.50");
        assertThat(computed.curve()).hasSize(LearnThenTestUtils.GRID);
    }

    @Test
    void ac1_the_conditional_guarantee_uses_its_own_epsilon() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());
        int wrong = OcrPropertiesHelper.CONDITIONAL_MIN_UNITS * 3 / 100;
        List<LearnThenTestUtils.UnitBin> threePercentWrong = List.of(new LearnThenTestUtils.UnitBin(
            new BigDecimal("0.99"), OcrPropertiesHelper.CONDITIONAL_MIN_UNITS, wrong));

        OcrRiskThreshold computed = thresholds.compute(threePercentWrong, OcrRiskThreshold.MARKS, null);

        assertThat(computed.guarantee()).isEqualTo(OcrRiskThreshold.CONDITIONAL);
        assertThat(computed.epsilon()).isEqualByComparingTo(OcrPropertiesHelper.CONDITIONAL_EPSILON);
        assertThat(computed.found()).isTrue();
        assertThat(computed.threshold()).isEqualByComparingTo("0.50");
    }

    @Test
    void ac1_the_joint_guarantee_keeps_the_joint_epsilon() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());
        List<LearnThenTestUtils.UnitBin> bins = List.of(new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"),
            OcrPropertiesHelper.CONDITIONAL_MIN_UNITS - 1, 0));

        OcrRiskThreshold computed = thresholds.compute(bins, OcrRiskThreshold.MARKS, null);

        assertThat(computed.guarantee()).isEqualTo(OcrRiskThreshold.JOINT);
        assertThat(computed.epsilon()).isEqualByComparingTo("0.02");
    }

    @Test
    void ac2_fewer_marks_and_the_shipped_counts_keep_the_joint_guarantee() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());
        List<LearnThenTestUtils.UnitBin> bins = List.of(new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"),
            OcrPropertiesHelper.CONDITIONAL_MIN_UNITS - 1, 10));

        assertThat(thresholds.compute(bins, OcrRiskThreshold.MARKS, null).guarantee())
            .isEqualTo(OcrRiskThreshold.JOINT);
        assertThat(thresholds.compute(List.of(new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"),
            OcrPropertiesHelper.CONDITIONAL_MIN_UNITS, 10)), OcrRiskThreshold.SHIPPED, null).guarantee())
            .isEqualTo(OcrRiskThreshold.JOINT);
    }

    @Test
    void ac3_the_switch_ignores_the_errors_of_the_marks() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());
        List<LearnThenTestUtils.UnitBin> allWrong = List.of(new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"),
            OcrPropertiesHelper.CONDITIONAL_MIN_UNITS, OcrPropertiesHelper.CONDITIONAL_MIN_UNITS));

        OcrRiskThreshold computed = thresholds.compute(allWrong, OcrRiskThreshold.MARKS, null);

        assertThat(computed.guarantee()).isEqualTo(OcrRiskThreshold.CONDITIONAL);
        assertThat(computed.found()).isFalse();
    }

    @Test
    void ac1_the_threshold_reports_the_wrong_share_among_matching_documents_with_an_exact_upper_bound() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        OcrRiskThreshold computed = thresholds.compute(List.of(
                new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"), 200, 2),
                new LearnThenTestUtils.UnitBin(new BigDecimal("0.50"), 300, 100)),
            OcrRiskThreshold.MARKS, null);

        assertThat(computed.threshold()).isEqualByComparingTo("0.51");
        assertThat(computed.matching()).isEqualTo(new OcrMatchingShare(200, 2, new BigDecimal("0.0100"),
            new BigDecimal("0.0264"), new BigDecimal("0.90")));
    }

    @Test
    void ac1_without_a_threshold_there_is_no_matching_share() {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        OcrRiskThreshold none = thresholds.compute(List.of(new LearnThenTestUtils.UnitBin(BigDecimal.ONE, 10, 5)),
            OcrRiskThreshold.MARKS, null);

        assertThat(none.matching()).isNull();
        assertThat(OcrPropertiesHelper.thresholds(shipped, "1.00").bound().matching()).isNull();
    }

    @Test
    void ac2_the_threshold_json_carries_the_matching_share() throws Exception {
        RiskThresholds thresholds = new RiskThresholds(store, shipped, OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());
        OcrRiskThreshold computed = thresholds.compute(List.of(
                new LearnThenTestUtils.UnitBin(new BigDecimal("0.99"), 200, 2),
                new LearnThenTestUtils.UnitBin(new BigDecimal("0.50"), 300, 100)),
            OcrRiskThreshold.MARKS, null);

        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(computed);

        assertThat(json).contains("\"matching\":{\"units\":200,\"wrong\":2,\"share\":0.0100,\"upper\":0.0264,"
            + "\"confidence\":0.90}");
    }

    @Test
    void ac5_3_a_bin_out_of_range_is_refused() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String wrongAboveUnits = "[{\"lowest\":0.5,\"units\":1,\"wrong\":2}]";

        assertThatThrownBy(() -> FieldModelFileUtils.units(mapper.readTree(wrongAboveUnits)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(FieldModelFileUtils.units(mapper.readTree("[{\"lowest\":0.987,\"units\":3,\"wrong\":1}]")))
            .containsExactly(new LearnThenTestUtils.UnitBin(new BigDecimal("0.98"), 3, 1));
        assertThat(FieldModelFileUtils.units(mapper.missingNode())).isEmpty();
    }
}

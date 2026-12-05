package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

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
        assertThat(thresholds.inForce()).isEqualByComparingTo("0.96");
        assertThat(thresholds.bound()).isEqualTo(new OcrRiskBound(true, new BigDecimal("0.02"),
            new BigDecimal("0.10")));
    }

    @Test
    void ac4_5_with_the_model_off_the_reading_threshold_applies_and_no_bound_holds() {
        when(store.latest()).thenReturn(Optional.empty());
        RiskThresholds thresholds = new RiskThresholds(store, FieldModel.disabled(), OcrPropertiesHelper.reading(true),
            OcrPropertiesHelper.risk());

        assertThat(thresholds.inForce()).isEqualByComparingTo("0.7");
        assertThat(thresholds.bound().guaranteed()).isFalse();
    }

    @Test
    void ac5_5_no_bound_is_shown_while_no_threshold_passed() {
        RiskThresholds thresholds = OcrPropertiesHelper.thresholds(shipped, "1.00");

        assertThat(thresholds.inForce()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(thresholds.bound().guaranteed()).isFalse();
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

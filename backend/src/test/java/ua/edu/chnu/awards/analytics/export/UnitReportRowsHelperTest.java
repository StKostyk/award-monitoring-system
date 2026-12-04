package ua.edu.chnu.awards.analytics.export;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.edu.chnu.awards.analytics.export.UnitAnalyticsFixture.messages;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.analytics.dto.UnitHighlight;
import ua.edu.chnu.awards.organization.dto.OrganizationRef;
import ua.edu.chnu.awards.organization.entity.OrganizationType;

class UnitReportRowsHelperTest {

    private static final ReportLabels LABELS = new ReportLabels(messages(), ReportLanguage.EN);

    @Test
    void ac3_aPosteriorThatRoundsToOneIsShownAsAboveNinetyNinePercent() {
        assertThat(UnitReportRowsHelper.evidence(below(0.998), LABELS)).isEqualTo("> 0.99");
        assertThat(UnitReportRowsHelper.evidence(below(0.93), LABELS)).isEqualTo("0.93");
    }

    @Test
    void ac1_aPValueIsShownWithThreeDecimalsOrAsBelowOnePerMille() {
        assertThat(UnitReportRowsHelper.evidence(growth(0.012), LABELS)).isEqualTo("p = 0.012");
        assertThat(UnitReportRowsHelper.evidence(growth(0.0004), LABELS)).isEqualTo("p < 0.001");
    }

    private static UnitHighlight below(double posterior) {
        return new UnitHighlight(UnitHighlight.Type.BELOW_AVERAGE, unit(), 10, 8, null, posterior);
    }

    private static UnitHighlight growth(double pValue) {
        return new UnitHighlight(UnitHighlight.Type.GROWTH, unit(), 20, 5, pValue, null);
    }

    private static OrganizationRef unit() {
        return new OrganizationRef(1L, "Faculty 1", "Факультет 1", "F1", OrganizationType.FACULTY);
    }
}

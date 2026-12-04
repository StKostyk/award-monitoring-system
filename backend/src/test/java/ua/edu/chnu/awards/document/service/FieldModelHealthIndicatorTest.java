package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;

class FieldModelHealthIndicatorTest {

    @Test
    void ac4_5_a_file_that_did_not_load_reports_degraded_with_the_model_down() {
        Health health = new FieldModelHealthIndicator(new FieldModel("{}".getBytes(StandardCharsets.UTF_8)))
            .health();

        assertThat(health.getStatus()).isEqualTo(FieldModelHealthIndicator.DEGRADED);
        assertThat(health.getDetails()).containsEntry("state", "DOWN").containsKey("reason");
    }

    @Test
    void ac4_5_a_loaded_model_is_up_with_its_version_and_a_switched_off_one_is_up_and_off() {
        FieldModel shipped = FieldModelFixture.shipped();

        assertThat(new FieldModelHealthIndicator(shipped).health().getDetails())
            .containsEntry("state", "UP").containsEntry("version", shipped.version());
        Health off = new FieldModelHealthIndicator(FieldModel.disabled()).health();
        assertThat(off.getStatus()).isEqualTo(Status.UP);
        assertThat(off.getDetails()).containsEntry("state", "OFF");
    }
}

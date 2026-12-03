package ua.edu.chnu.awards.ocr.bench;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MlDatasetTest {

    @Test
    void ac21_a_line_cut_off_by_an_interrupted_run_is_skipped() {
        assertThat(MlDataset.parsed("{\"document\": \"7\", \"answer\": {\"te")).isNull();
        assertThat(MlDataset.parsed("   ")).isNull();
        assertThat(MlDataset.parsed("{\"document\": \"7\", \"answer\": {}}").path("document").asText()).isEqualTo("7");
    }
}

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

    @Test
    void ac1_a_document_the_engine_refuses_for_good_is_not_read_again() {
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 200, \"answer\": {}}")))
            .isTrue();
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 422, \"answer\": null, "
            + "\"error\": \"A page is over 40000000 pixels at 300 dpi\"}"))).isTrue();
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 415, \"answer\": null}")))
            .isTrue();
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 422, \"answer\": null, "
            + "\"error\": \"Language data missing: ukr\"}"))).isFalse();
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 422, \"answer\": null}")))
            .isFalse();
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 503, \"answer\": null}")))
            .isFalse();
        assertThat(MlDataset.settled(MlDataset.parsed("{\"document\": \"7\", \"status\": 0, \"answer\": null}")))
            .isFalse();
    }
}

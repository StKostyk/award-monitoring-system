package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.organization.service.OrganizationLookup;

/**
 * 3.4.2 AC-2.5: the Java label comparison on the fixture that {@code ml/tests/test_compare.py} reads too, so the
 * Python labels of the dataset follow the document check.
 */
class DatasetComparisonTest {

    private static final Path FIXTURE = Path.of("..", "ml", "tests", "fixtures", "comparison.json");
    private static final List<IssuerMatcher.Issuer> ISSUERS = new IssuerMatcher(mock(OrganizationLookup.class))
        .issuers();

    static List<JsonNode> cases() throws IOException {
        JsonNode cases = new ObjectMapper().readTree(FIXTURE.toFile());
        return StreamSupport.stream(cases.spliterator(), false).toList();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void ac25_java_label_matches_the_shared_fixture(JsonNode example) {
        int wrong = DatasetRows.wrong(example.path("field").asText(), text(example, "value"),
            text(example, "recognised"), text(example, "truth"), ISSUERS);
        assertThat(wrong).as(example.path("case").asText()).isEqualTo(example.path("wrong").asInt());
    }

    private static String text(JsonNode example, String name) {
        JsonNode value = example.path(name);
        return value.isNull() || value.isMissingNode() ? null : value.asText();
    }
}

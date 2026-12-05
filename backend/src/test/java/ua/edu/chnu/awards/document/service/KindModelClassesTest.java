package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 3.4.16 AC-2: every class of the shipped kind model is a kind word the title rules spell, so a class added to the
 * model without its backend word fails here instead of reaching the title as the raw class name.
 */
class KindModelClassesTest {

    private static final Path MODEL = Path.of("..", "ocr", "src", "main", "resources", "kind", "kind-model.json");

    static List<String> classes() throws IOException {
        JsonNode model = new ObjectMapper().readTree(MODEL.toFile());
        String other = model.path("other").asText();
        return StreamSupport.stream(model.path("classes").spliterator(), false)
            .map(JsonNode::asText)
            .filter(name -> !name.equals(other))
            .toList();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("classes")
    void ac2_every_model_class_is_a_kind_the_title_rules_spell(String name) {
        String word = CertificateKindUtils.imageKind(name);

        assertThat(CertificateKindUtils.kind(word)).contains(CertificateKindUtils.sentenceCase(word));
    }
}

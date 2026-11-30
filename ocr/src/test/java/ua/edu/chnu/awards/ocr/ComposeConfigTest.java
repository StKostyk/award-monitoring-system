package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * AC-1.4 checked on the Compose files themselves, so a later edit cannot open the engine up unnoticed.
 */
class ComposeConfigTest {

    private static final Path ROOT = Path.of(System.getProperty("user.dir")).getParent();

    @Test
    void ac14_ocr_runs_non_root_read_only_with_tmpfs_one_cpu_and_768_mb() throws IOException {
        Map<String, Object> ocr = service(load("docker-compose.yaml"), "ocr");

        assertThat(ocr.get("user")).isEqualTo("1000:1000");
        assertThat(ocr.get("read_only")).isEqualTo(true);
        assertThat((List<?>) ocr.get("tmpfs")).anySatisfy(mount -> assertThat(mount.toString()).startsWith("/tmp:"));
        Map<String, Object> limits = map(map(map(ocr, "deploy"), "resources"), "limits");
        assertThat(limits).containsEntry("cpus", "1").containsEntry("memory", "768M");
        assertThat((List<?>) ocr.get("environment"))
                .anySatisfy(entry -> assertThat(entry.toString()).startsWith("OCR_PREPROCESS=${OCR_PREPROCESS:-"));
    }

    @Test
    void ac14_ocr_is_only_on_the_internal_network_without_ports_or_storage_credentials() throws IOException {
        Map<String, Object> compose = load("docker-compose.yaml");
        Map<String, Object> ocr = service(compose, "ocr");

        assertThat(ocr).doesNotContainKey("ports");
        assertThat(String.valueOf(ocr.get("networks"))).isEqualTo("[ocr-net]");
        assertThat(map(map(compose, "networks"), "ocr-net")).containsEntry("internal", true);
        assertThat(String.valueOf(service(compose, "app").get("networks"))).contains("ocr-net");
        assertThat(String.valueOf(ocr.get("environment"))).doesNotContainIgnoringCase("minio")
                .doesNotContainIgnoringCase("secret").doesNotContainIgnoringCase("password");
    }

    @Test
    void ac14_production_override_keeps_app_on_ocr_net_and_publishes_no_port() throws IOException {
        Map<String, Object> prod = load("docker-compose.prod.yml");

        assertThat(map(service(prod, "app"), "networks")).containsKey("ocr-net");
        assertThat(service(prod, "ocr")).doesNotContainKey("networks");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> service(Map<String, Object> compose, String name) {
        return (Map<String, Object>) map(compose, "services").get(name);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> parent, String key) {
        return (Map<String, Object>) parent.get(key);
    }

    private static Map<String, Object> load(String file) throws IOException {
        try (Reader reader = Files.newBufferedReader(ROOT.resolve(file), StandardCharsets.UTF_8)) {
            return new Yaml(new ComposeTags()).load(reader);
        }
    }

    /**
     * Reads the Compose merge tags ({@code !reset}, {@code !override}) as their plain value.
     */
    private static final class ComposeTags extends SafeConstructor {

        ComposeTags() {
            super(new LoaderOptions());
            for (String tag : List.of("!reset", "!override")) {
                yamlConstructors.put(new Tag(tag), new PlainValue());
            }
        }

        private final class PlainValue extends ConstructYamlMap {

            @Override
            public Object construct(Node node) {
                return switch (node.getNodeId()) {
                    case mapping -> super.construct(node);
                    case sequence -> constructSequence((SequenceNode) node);
                    default -> constructScalar((ScalarNode) node);
                };
            }
        }
    }
}

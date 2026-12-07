package ua.edu.chnu.awards.award.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

class DuplicatePropertiesTest {

    private static final int MIN_PAIRS = 10_000;

    @Test
    void ac6_3_the_refit_waits_for_ten_thousand_pairs_by_default() {
        DuplicateProperties properties = new Binder(new MapConfigurationPropertySource(Map.of()))
            .bindOrCreate("app.duplicates", DuplicateProperties.class);

        assertThat(properties.minPairs()).isEqualTo(MIN_PAIRS);
    }

    @Test
    void ac6_3_the_application_configuration_waits_for_ten_thousand_pairs() throws IOException {
        Binder binder = new Binder(ConfigurationPropertySources.from(
            new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"))));

        assertThat(binder.bindOrCreate("app.duplicates", DuplicateProperties.class).minPairs()).isEqualTo(MIN_PAIRS);
    }
}

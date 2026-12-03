package ua.edu.chnu.awards.ocr.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class SyntheticCertificateFixtureTest {

    private static final int MIN_TEMPLATES = 40;
    private static final int MIN_ISSUERS = 60;

    @Test
    void ac21_at_least_forty_templates_over_five_kinds() {
        assertThat(SyntheticCertificateFixture.TEMPLATES).isGreaterThanOrEqualTo(MIN_TEMPLATES);
        Set<String> kinds = IntStream.range(0, SyntheticCertificateFixture.TEMPLATES)
            .mapToObj(template -> SyntheticCertificateFixture.sample(template, 1).kind())
            .collect(Collectors.toSet());
        assertThat(kinds).containsExactlyInAnyOrder("school", "university", "sport", "science", "civic");
    }

    @Test
    void ac21_at_least_sixty_distinct_issuers_with_groups() {
        Set<String> names = SyntheticCertificateFixture.ISSUERS.stream()
            .map(SyntheticCertificateFixture.Issuer::nominative)
            .collect(Collectors.toSet());
        assertThat(names).hasSizeGreaterThanOrEqualTo(MIN_ISSUERS);
        assertThat(SyntheticCertificateFixture.ISSUERS).allSatisfy(issuer -> {
            assertThat(issuer.group()).isNotBlank();
            assertThat(issuer.genitive()).isNotBlank();
        });
    }

    @Test
    void ac21_one_and_two_page_templates_and_four_date_formats() {
        Set<Integer> pages = new HashSet<>();
        Set<Integer> formats = new HashSet<>();
        for (int template = 0; template < SyntheticCertificateFixture.TEMPLATES; template++) {
            for (int variant = 0; variant < 8; variant++) {
                SyntheticCertificateFixture.Sample sample = SyntheticCertificateFixture.sample(template, variant);
                pages.add(sample.pages().size());
                formats.add(sample.dateFormat());
            }
        }
        assertThat(pages).containsExactlyInAnyOrder(1, 2);
        assertThat(formats).hasSize(SyntheticCertificateFixture.DATE_FORMATS);
    }

    @Test
    void ac21_same_template_and_variant_give_the_same_certificate() {
        assertThat(SyntheticCertificateFixture.sample(7, 42)).isEqualTo(SyntheticCertificateFixture.sample(7, 42));
        assertThat(SyntheticCertificateFixture.sample(7, 42)).isNotEqualTo(SyntheticCertificateFixture.sample(7, 43));
    }

    @Test
    void ac21_truth_holds_the_printed_issuer_title_and_iso_date() {
        SyntheticCertificateFixture.Sample sample = SyntheticCertificateFixture.sample(0, 5);
        assertThat(sample.fields()).containsEntry("issuer", sample.issuer().nominative())
            .containsEntry("kind", sample.title())
            .containsEntry("date", sample.date().toString());
        String text = sample.pages().get(0).lines().stream().map(CertificateFixture.Line::text)
            .collect(Collectors.joining("\n"));
        assertThat(text).contains(sample.title(), sample.issuer().nominative());
    }

    @Test
    void ac21_dates_are_written_in_four_formats() {
        LocalDate date = LocalDate.of(2024, 3, 7);
        assertThat(SyntheticCertificateFixture.written(date, 0, false)).isEqualTo("07.03.2024");
        assertThat(SyntheticCertificateFixture.written(date, 1, false)).isEqualTo("7 березня 2024 р.");
        assertThat(SyntheticCertificateFixture.written(date, 2, false)).isEqualTo("«7» березня 2024 року");
        assertThat(SyntheticCertificateFixture.written(date, 3, false)).isEqualTo("07/03/2024");
        assertThat(SyntheticCertificateFixture.written(date, 1, true)).isEqualTo("March 7, 2024");
        assertThat(SyntheticCertificateFixture.written(date, 2, true)).isEqualTo("7 March 2024");
    }
}

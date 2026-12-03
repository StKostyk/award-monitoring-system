package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.service.OrganizationLookup;

class FieldExtractorTest {

    private static final String MINISTRY = "Міністерство освіти і науки України";
    private static final String UNIT = "Кафедра прикладної математики та інформатики";

    private static final long OWNER = 7L;
    private static final String REGION = "Шаховий клуб «Буковина»";
    private static final double GUESSED_CAP = 0.75;

    private FieldExtractor extractor;
    private IssuerAliases aliases;

    @BeforeEach
    void setUp() {
        OrganizationLookup organizations = mock(OrganizationLookup.class);
        Organization unit = mock(Organization.class);
        when(unit.getNameUk()).thenReturn(UNIT);
        when(organizations.findByActiveTrue()).thenReturn(List.of(unit));
        Clock clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC);
        aliases = mock(IssuerAliases.class);
        extractor = new FieldExtractor(new IssuerMatcher(organizations), aliases, clock);
    }

    @Test
    void ac31_extracts_title_description_issuer_and_date_of_a_ukrainian_certificate() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(
            MINISTRY,
            "ПОЧЕСНА ГРАМОТА",
            "нагороджується",
            "Коваленко Олені Петрівні",
            "за вагомий внесок у розвиток освіти та науки,",
            "сумлінну працю і високий професіоналізм",
            "Наказ № 245 від 15.03.2024",
            "Міністр   О. В. Мельник",
            "м. Чернівці"));

        assertThat(fields.get(FieldExtractor.TITLE).value())
            .isEqualTo("Почесна грамота Міністерства освіти і науки України");
        assertThat(fields.get(FieldExtractor.DESCRIPTION).value())
            .isEqualTo("за вагомий внесок у розвиток освіти та науки, сумлінну працю і високий професіоналізм");
        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(MINISTRY);
        assertThat(fields.get(FieldExtractor.DATE).value()).isEqualTo("2024-03-15");
    }

    @Test
    void ac31_leaves_out_fields_that_are_not_found() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("нагороджується", "Коваленко Олені"));

        assertThat(fields).isEmpty();
    }

    @Test
    void ac31_keeps_the_values_of_an_english_certificate_in_english() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(
            "European Association for Applied Sciences",
            "CERTIFICATE OF APPRECIATION",
            "is presented to",
            "Olena Kovalenko",
            "for outstanding contribution to the international research project",
            "March 5, 2024",
            "President   Iryna Melnyk"));

        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Certificate of appreciation");
        assertThat(fields.get(FieldExtractor.DESCRIPTION).value())
            .isEqualTo("for outstanding contribution to the international research project");
        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo("European Association for Applied Sciences");
        assertThat(fields.get(FieldExtractor.DATE).value()).isEqualTo("2024-03-05");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
        "Наказ № 12 від 15.03.2024; 2024-03-15",
        "Наказ № 12 від 15 березня 2024 р.; 2024-03-15",
        "Наказ № 12 від «15» березня 2024 року; 2024-03-15",
        "Наказ № 12 від 1 грудня 2019 р.; 2019-12-01",
        "12-15 травня 2023 р.; 2023-05-15",
        "з 01.03.2024 по 05.03.2024; 2024-03-05"
    })
    void ac32_reads_the_date_forms(String line, String expected) {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("ГРАМОТА", line));

        assertThat(fields.get(FieldExtractor.DATE).value()).isEqualTo(expected);
    }

    @Test
    void ac32_prefers_the_order_date_to_the_signature_block_and_that_to_any_other() {
        List<OcrReading.Line> lines = lines(
            "ГРАМОТА",
            "за участь у конференції 10.02.2023",
            "Наказ № 7 від 20.04.2024",
            "Ректор   І. С. Коваль",
            "30.04.2024");
        assertThat(extractor.extract(lines).get(FieldExtractor.DATE).value()).isEqualTo("2024-04-20");

        List<OcrReading.Line> unsigned = lines("ГРАМОТА", "за участь у конференції 10.02.2023", "x", "y", "z",
            "Ректор   І. С. Коваль", "30.04.2024");
        assertThat(extractor.extract(unsigned).get(FieldExtractor.DATE).value()).isEqualTo("2024-04-30");
    }

    @ParameterizedTest
    @CsvSource({"Наказ № 7 від 01.12.2026", "Наказ № 7 від 15.03.2204", "Наказ № 7 від 15.03.1990",
        "Наказ № 7 від 31.02.2024", "2024 рік"})
    void ac32_suggests_no_date_after_today_before_1991_invalid_or_a_year_alone(String line) {
        assertThat(extractor.extract(lines("ГРАМОТА", line))).doesNotContainKey(FieldExtractor.DATE);
    }

    @Test
    void ac33_suggests_the_canonical_name_of_a_known_issuer_read_with_errors() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("Міністерство освiти i науки Украiни",
            "ПОДЯКА"));

        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(MINISTRY);
        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Подяка Міністерства освіти і науки України");
    }

    @Test
    void ac33_matches_a_unit_of_the_university_and_nfd_input() {
        String decomposed = Normalizer.normalize(UNIT, Normalizer.Form.NFD);
        assertThat(decomposed).isNotEqualTo(UNIT);

        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(decomposed, "ГРАМОТА"));

        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(UNIT);
        assertThat(fields.get(FieldExtractor.ISSUER).confidence()).isEqualTo(0.9, within(1e-9));
    }

    @Test
    void ac33_keeps_an_unknown_issuer_line_as_read_with_a_lower_confidence() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА"));

        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo("Спілка любителів шахів");
        assertThat(fields.get(FieldExtractor.ISSUER).confidence()).isEqualTo(0.9 * 0.6, within(1e-9));
    }

    @Test
    void ac53_applies_a_learned_alias_to_the_recognised_issuer_with_full_rule_certainty() {
        when(aliases.lookup(OWNER, "спілка любителів шахів"))
            .thenReturn(Optional.of(new IssuerAliases.Alias(REGION, true)));

        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("Спілка  любителів шахів", "ГРАМОТА"),
            OWNER);

        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(REGION);
        assertThat(fields.get(FieldExtractor.ISSUER).confidence()).isEqualTo(0.9, within(1e-9));
        assertThat(SimilarityUtils.normalise(fields.get(FieldExtractor.ISSUER).recognised()))
            .isEqualTo("спілка любителів шахів");
        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Грамота");
    }

    @Test
    void ac53_uses_the_genitive_when_the_alias_names_a_listed_issuer() {
        when(aliases.lookup(OWNER, "міносвіти")).thenReturn(Optional.of(new IssuerAliases.Alias(MINISTRY, true)));

        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("МІНОСВІТИ", "ПОДЯКА"), OWNER);

        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(MINISTRY);
        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Подяка Міністерства освіти і науки України");
    }

    @Test
    void ac53_applies_another_owners_value_only_when_it_names_a_known_issuer() {
        when(aliases.lookup(OWNER, "спілка любителів шахів"))
            .thenReturn(Optional.of(new IssuerAliases.Alias(REGION, false)));
        when(aliases.lookup(OWNER, "мон україни"))
            .thenReturn(Optional.of(new IssuerAliases.Alias("міністерство освіти і науки україни", false)));

        assertThat(extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА"), OWNER).get(FieldExtractor.ISSUER)
            .value()).isEqualTo("Спілка любителів шахів");
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("МОН України", "ГРАМОТА"), OWNER);
        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(MINISTRY);
        assertThat(fields.get(FieldExtractor.ISSUER).confidence()).isEqualTo(0.9, within(1e-9));
    }

    @Test
    void ac53_keeps_the_suggestion_without_an_alias_or_an_owner() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА"),
            OWNER);

        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo("Спілка любителів шахів");
        assertThat(extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА")).get(FieldExtractor.ISSUER).value())
            .isEqualTo("Спілка любителів шахів");
        verify(aliases).lookup(OWNER, "спілка любителів шахів");
        verifyNoMoreInteractions(aliases);
    }

    @Test
    void ac35_folds_latin_look_alike_letters_of_a_kind_line() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(MINISTRY, "ГPAMOTA", "Коваленко О. П."));

        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Грамота Міністерства освіти і науки України");
        assertThat(extractor.extract(lines("Certificate of merit")).get(FieldExtractor.TITLE).value())
            .isEqualTo("Certificate of merit");
    }

    @Test
    void ac34_multiplies_the_line_confidence_by_the_rule_certainty() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(List.of(
            new OcrReading.Line(MINISTRY, 0.8),
            new OcrReading.Line("ГРАМОТА", 0.9),
            new OcrReading.Line("за сумлінну працю", 0.7),
            new OcrReading.Line("X", 0.9),
            new OcrReading.Line("Y", 0.9),
            new OcrReading.Line("Z", 0.9),
            new OcrReading.Line("W", 0.9),
            new OcrReading.Line("10.02.2023", 0.5)));

        assertThat(fields.get(FieldExtractor.ISSUER).confidence()).isEqualTo(0.8, within(1e-9));
        assertThat(fields.get(FieldExtractor.TITLE).confidence()).isEqualTo(0.8, within(1e-9));
        assertThat(fields.get(FieldExtractor.DESCRIPTION).confidence()).isEqualTo(0.7, within(1e-9));
        assertThat(fields.get(FieldExtractor.DATE).confidence()).isEqualTo(0.5 * 0.8, within(1e-9));
    }

    @Test
    void ac34_scores_the_document_by_its_weakest_required_field() {
        Map<String, FieldExtractor.Field> fields = Map.of(
            FieldExtractor.TITLE, new FieldExtractor.Field("Грамота", 0.9),
            FieldExtractor.ISSUER, new FieldExtractor.Field(MINISTRY, 0.75),
            FieldExtractor.DATE, new FieldExtractor.Field("2024-03-15", 0.8),
            FieldExtractor.DESCRIPTION, new FieldExtractor.Field("за працю", 0.1));

        assertThat(FieldExtractor.score(fields)).isEqualTo(0.75, within(1e-9));
        assertThat(FieldExtractor.score(Map.of(FieldExtractor.TITLE, fields.get(FieldExtractor.TITLE)))).isZero();
    }

    @Test
    void ac33_compares_no_body_text_with_the_issuers_and_caps_titles_and_issuers_at_the_column_width() {
        String body = "Міністерство освіти і науки України " + "ї".repeat(IssuerMatcher.MAX_LINE);

        assertThat(IssuerMatcher.match(body, new IssuerMatcher(mock(OrganizationLookup.class)).issuers())).isEmpty();
        assertThat(SimilarityUtils.similarity("ab", "abcdefghij", IssuerMatcher.MATCH_SIMILARITY)).isZero();

        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(body, "ГРАМОТА " + "Ї".repeat(600)));
        assertThat(fields.get(FieldExtractor.ISSUER).value()).hasSize(FieldExtractor.MAX_ISSUER);
        assertThat(fields.get(FieldExtractor.TITLE).value()).hasSize(FieldExtractor.MAX_TITLE);
    }

    @Test
    void ac31_caps_the_description_at_4000_characters() {
        String longer = "за " + "працю ".repeat(1000);

        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("ГРАМОТА", longer));

        assertThat(fields.get(FieldExtractor.DESCRIPTION).value()).hasSize(FieldExtractor.MAX_DESCRIPTION);
    }

    @Test
    void ac21_takes_a_misread_kind_word_in_the_top_third_of_the_first_page_with_a_capped_confidence() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(REGION, "ФИТЛОМ", "висловлюється подяка",
            "Дасенко Галині", "за сумлінну працю", "Наказ № 5 від 03.01.2025", "Голова   І. Б. Коваль", "x", "y"));

        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Диплом");
        assertThat(fields.get(FieldExtractor.TITLE).confidence()).isEqualTo(GUESSED_CAP, within(1e-9));
        assertThat(fields.get(FieldExtractor.ISSUER).value()).isEqualTo(REGION);
        assertThat(extractor.extract(lines(MINISTRY, "ПОФЯКА", "x", "y", "z", "w")).get(FieldExtractor.TITLE).value())
            .isEqualTo("Подяка Міністерства освіти і науки України");
    }

    @Test
    void ac21_folds_upper_case_look_alikes_and_keeps_an_exact_kind_word_at_its_line_confidence() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines(REGION, "ВІДЗHAKA", "x"));

        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("Відзнака");
        assertThat(fields.get(FieldExtractor.TITLE).confidence()).isEqualTo(0.9, within(1e-9));
        assertThat(extractor.extract(lines(REGION, "ПОСВІДЧЕННЯ")).get(FieldExtractor.TITLE).value())
            .isEqualTo("Посвідчення");
    }

    @Test
    void ac21_guesses_no_kind_below_the_top_third_on_a_later_page_or_from_fewer_than_five_letters() {
        List<OcrReading.Line> low = lines(REGION, "нагороджується", "Коваленко О. П.", "ФИТЛОМ", "x", "y");
        assertThat(extractor.extract(low).get(FieldExtractor.TITLE).value()).isEqualTo("Фитлом");

        List<OcrReading.Line> later = List.of(new OcrReading.Line(REGION, 0.9, 1),
            new OcrReading.Line("нагороджується", 0.9, 1), new OcrReading.Line("ФИТЛОМ", 0.9, 2));
        assertThat(extractor.extract(later).get(FieldExtractor.TITLE).value()).isEqualTo("Фитлом");

        assertThat(extractor.extract(lines("ДИПЛ", "x", "y")).get(FieldExtractor.TITLE).value()).isEqualTo("Дипл");
        assertThat(extractor.extract(lines("Вчена рада", "нагороджується"))).doesNotContainKey(FieldExtractor.TITLE);
    }

    @Test
    void ac22_never_takes_a_stamp_line_for_the_title() {
        Map<String, FieldExtractor.Field> fields = extractor.extract(lines("ПЕЧАТКА", "М.П.", "ДЛЯ ДОКУМЕНТІВ",
            "ІДЕНТИФІКАЦІЙНИЙ КОД", "ЄДРПОУ", "02071240 АБ", "ПEЧATKA", "висловлюється щира подяка",
            "ЗА ПЕРЕМОГУ"));

        assertThat(fields.get(FieldExtractor.TITLE).value()).isEqualTo("За перемогу");
        assertThat(extractor.extract(lines("Чернівецька обласна державна адміністрація", "ПЕЧАТКА", "М. П.")))
            .doesNotContainKey(FieldExtractor.TITLE);
    }

    @ParameterizedTest
    @CsvSource({"Наказ № 7 від 15 березня 20__ р.", "Наказ № 7 від 15.03.20", "Наказ № 7 від 15.03.2O24",
        "Наказ № 7 від «15» березня", "Наказ № 7 від 15.03.", "15 березня 2 24 р."})
    void ac23_suggests_no_date_when_the_year_is_unreadable(String line) {
        assertThat(extractor.extract(lines("ГРАМОТА", line))).doesNotContainKey(FieldExtractor.DATE);
    }

    @Test
    void ac1_2_names_the_rule_that_found_each_field_with_its_line_confidence() {
        Map<String, FieldExtractor.Field> anchored = extractor.extract(lines(MINISTRY, "ПОЧЕСНА ГРАМОТА",
            "за сумлінну працю", "Наказ № 5 від 03.01.2025"));
        Map<String, FieldExtractor.Field> positional = extractor.extract(lines(MINISTRY, "ПЕРЕМОЖЕЦЬ ТУРНІРУ",
            "x", "y", "z", "Ректор", "03.01.2025"));
        Map<String, FieldExtractor.Field> fallback = extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА",
            "участь 03.01.2025", "x", "y", "z", "w"));
        Map<String, FieldExtractor.Field> guessed = extractor.extract(lines(REGION, "ФИТЛОМ", "x", "y", "z", "w"));

        assertThat(rule(anchored, FieldExtractor.TITLE)).isEqualTo(FieldExtractor.Rule.ANCHORED);
        assertThat(rule(anchored, FieldExtractor.ISSUER)).isEqualTo(FieldExtractor.Rule.ANCHORED);
        assertThat(rule(anchored, FieldExtractor.DESCRIPTION)).isEqualTo(FieldExtractor.Rule.ANCHORED);
        assertThat(rule(anchored, FieldExtractor.DATE)).isEqualTo(FieldExtractor.Rule.ANCHORED);
        assertThat(rule(positional, FieldExtractor.TITLE)).isEqualTo(FieldExtractor.Rule.POSITIONAL);
        assertThat(rule(positional, FieldExtractor.ISSUER)).isEqualTo(FieldExtractor.Rule.POSITIONAL);
        assertThat(rule(positional, FieldExtractor.DATE)).isEqualTo(FieldExtractor.Rule.POSITIONAL);
        assertThat(rule(fallback, FieldExtractor.ISSUER)).isEqualTo(FieldExtractor.Rule.FALLBACK);
        assertThat(rule(fallback, FieldExtractor.DATE)).isEqualTo(FieldExtractor.Rule.FALLBACK);
        assertThat(rule(guessed, FieldExtractor.TITLE)).isEqualTo(FieldExtractor.Rule.GUESSED);
        assertThat(anchored.get(FieldExtractor.TITLE).evidence().lineConfidence()).isEqualTo(0.9, within(1e-9));
    }

    @Test
    void ac1_2_measures_the_issuer_against_the_nearest_known_issuer_and_only_the_issuer() {
        Map<String, FieldExtractor.Field> misread = extractor.extract(lines("Міністерство освiти i науки Украiни",
            "ПОДЯКА"));
        Map<String, FieldExtractor.Field> unknown = extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА"));

        assertThat(misread.get(FieldExtractor.ISSUER).evidence().issuerSimilarity()).isBetween(0.85, 1.0);
        assertThat(unknown.get(FieldExtractor.ISSUER).evidence().issuerSimilarity()).isBetween(0.0, 0.85);
        assertThat(misread.get(FieldExtractor.TITLE).evidence().issuerSimilarity()).isNull();
        String header = "Спілка любителів шахів ".repeat(20);
        assertThat(extractor.extract(lines(header, "ГРАМОТА")).get(FieldExtractor.ISSUER).evidence()
            .issuerSimilarity()).isZero();
        when(aliases.lookup(OWNER, "спілка любителів шахів"))
            .thenReturn(Optional.of(new IssuerAliases.Alias(REGION, true)));
        FieldExtractor.Evidence learned = extractor.extract(lines("Спілка любителів шахів", "ГРАМОТА"), OWNER)
            .get(FieldExtractor.ISSUER).evidence();
        assertThat(learned.rule()).isEqualTo(FieldExtractor.Rule.FALLBACK);
        assertThat(learned.issuerSimilarity()).isEqualTo(1.0);
    }

    @Test
    void ac1_3_keeps_the_rule_evidence_when_a_value_is_capped() {
        FieldExtractor.Evidence evidence = new FieldExtractor.Evidence(FieldExtractor.Rule.FALLBACK, 0.5, 0.4);

        FieldExtractor.Field capped = new FieldExtractor.Field("abcdef", 0.3, "abc", evidence).cappedAt(2);

        assertThat(capped).isEqualTo(new FieldExtractor.Field("ab", 0.3, "abc", evidence));
    }

    private static FieldExtractor.Rule rule(Map<String, FieldExtractor.Field> fields, String key) {
        return fields.get(key).evidence().rule();
    }

    private static List<OcrReading.Line> lines(String... texts) {
        return Arrays.stream(texts).map(text -> new OcrReading.Line(text, 0.9)).toList();
    }
}

package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.organization.service.OrganizationLookup;

class FieldExtractorRulesTest {

    private static final String MINISTRY = "Міністерство освіти і науки України";
    private static final String REGION = "Шаховий клуб «Буковина»";

    private FieldExtractor extractor;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC);
        extractor = new FieldExtractor(new IssuerMatcher(mock(OrganizationLookup.class)), mock(IssuerAliases.class),
            clock);
    }

    @Test
    void ac1_takes_the_issuing_unit_above_a_parent_read_in_the_genitive() {
        Map<String, FieldExtractor.Field> city = extractor.extract(lines("Управління по фізичній культурі та спорту",
            "Чернівецької міської ради", "ДИПЛОМ", "нагороджується"));
        Map<String, FieldExtractor.Field> split = extractor.extract(lines("КОМІТЕТ З ФІЗИЧНОГО ВИХОВАННЯ",
            "ТА СПОРТУ", "МІНІСТЕРСТВА ОСВІТИ І НАУКИ УКРАЇНИ", "ДИПЛОМ"));
        Map<String, FieldExtractor.Field> positional = extractor.extract(lines(
            "Управління по фізичній культурі та спорту", "Чернівецької міської ради", "AMMA AA.", "x", "y"));

        assertThat(city.get(FieldExtractor.ISSUER).value())
            .isEqualTo("Управління по фізичній культурі та спорту Чернівецької міської ради");
        assertThat(city.get(FieldExtractor.ISSUER).evidence().rule()).isEqualTo(FieldExtractor.Rule.ANCHORED);
        assertThat(city.get(FieldExtractor.ISSUER).evidence().issuerSimilarity()).isEqualTo(1.0, within(1e-9));
        assertThat(split.get(FieldExtractor.ISSUER).value())
            .isEqualTo("Комітет з фізичного виховання та спорту Міністерства освіти і науки України");
        assertThat(positional.get(FieldExtractor.ISSUER).value())
            .isEqualTo("Управління по фізичній культурі та спорту Чернівецької міської ради");
    }

    @Test
    void ac1_keeps_the_parent_without_a_unit_line_or_when_it_is_read_in_the_nominative() {
        Map<String, FieldExtractor.Field> parent = extractor.extract(lines("Коваленко Олена",
            "Чернівецька міська рада", "ГРАМОТА"));
        Map<String, FieldExtractor.Field> nominative = extractor.extract(lines("Управління освіти",
            "Чернівецька міська рада", "ГРАМОТА"));

        assertThat(parent.get(FieldExtractor.ISSUER).value()).isEqualTo("Чернівецька міська рада");
        assertThat(nominative.get(FieldExtractor.ISSUER).value()).isEqualTo("Чернівецька міська рада");
    }

    @Test
    void ac1_suggests_no_issuer_from_a_header_that_is_mostly_misread_marks() {
        assertThat(extractor.extract(lines("@z , УКРАЇНИ X 5] CrP B MAC | 4", "ГРАМОТА")))
            .doesNotContainKey(FieldExtractor.ISSUER);
        assertThat(extractor.extract(lines("—- aa ВИ $s чом", "ДИПЛОМ"))).doesNotContainKey(FieldExtractor.ISSUER);
    }

    @Test
    void ac2_reads_the_kind_phrase_in_full_without_the_issuer() {
        assertThat(title(lines(MINISTRY, "ПОЧЕСНА", "ГРАМОТА", "нагороджується"))).isEqualTo("Почесна грамота");
        assertThat(title(lines(REGION, "Похвальна", "грамота"))).isEqualTo("Похвальна грамота");
        assertThat(title(lines(REGION, "ПОХВАЛЬНИЙ ЛИСТ"))).isEqualTo("Похвальний лист");
        assertThat(title(lines(REGION, "СЕРТИФІКАТ УЧАСНИКА"))).isEqualTo("Сертифікат учасника");
        assertThat(title(lines(REGION, "Diploma of", "participation"))).isEqualTo("Diploma of participation");
        assertThat(title(lines("Чернівецька міська рада", "ДИПЛОМ"))).isEqualTo("Диплом");
        assertThat(title(lines(REGION, "ПОЧЕСНИЙ", "ПОХВАЛЬНИЙ", "ДИПЛОМ"))).isEqualTo("Диплом");
        assertThat(title(lines(REGION, "Подяка |"))).isEqualTo("Подяка");
        assertThat(title(lines(REGION, "В диплом )"))).isEqualTo("Диплом");
        assertThat(title(lines(REGION, "У certificate"))).isEqualTo("Certificate");
    }

    @Test
    void ac3_takes_no_award_verb_country_issuer_or_misread_line_for_the_title() {
        assertThat(extractor.extract(lines("УКРАЇНА", "НАГОРОДЖУЄТЬСЯ", "Коваленко О. П.")))
            .doesNotContainKey(FieldExtractor.TITLE);
        assertThat(extractor.extract(lines("ВИСЛОВЛЮЄТЬСЯ", "Коваленко О. П.")))
            .doesNotContainKey(FieldExtractor.TITLE);
        assertThat(extractor.extract(lines("МІНІСТЕРСТВО ОСВІТИ І НАУКИ УКРАЇНИ", "нагороджується")))
            .doesNotContainKey(FieldExtractor.TITLE);
        assertThat(extractor.extract(lines("3A // МІСЦЕ", "ІГ)", "GO ©", "ПР ПОН УР")))
            .doesNotContainKey(FieldExtractor.TITLE);
        assertThat(extractor.extract(lines("НАГ ОРОДЖУЄТСЯ |", "У ВІДКРИТОМУ ЧЕМПІОНАТІ", "ЗА II МІСЦЕ")))
            .doesNotContainKey(FieldExtractor.TITLE);
        assertThat(title(lines("НАГОРОДЖУЄТЬСЯ", "ЗОЛОТА ОСІНЬ"))).isEqualTo("Золота осінь");
    }

    private String title(List<OcrReading.Line> lines) {
        return extractor.extract(lines).get(FieldExtractor.TITLE).value();
    }

    @Test
    void ac4_the_kind_from_the_image_is_the_title_only_when_the_text_has_no_kind_line() {
        OcrReading.Kind diploma = new OcrReading.Kind("диплом", 0.96);

        FieldExtractor.Field image = extract(reading(diploma, "ОСІШЬ", "НАГОРОДЖУЄТЬСЯ", "Олена Коваль"))
            .get(FieldExtractor.TITLE);
        FieldExtractor.Field text = extract(reading(diploma, "ГРАМОТА", "НАГОРОДЖУЄТЬСЯ", "Олена Коваль"))
            .get(FieldExtractor.TITLE);
        FieldExtractor.Field honorary = extract(reading(new OcrReading.Kind("грамота", 0.9), "Почесна",
            "ОСІШЬ", "НАГОРОДЖУЄТЬСЯ")).get(FieldExtractor.TITLE);
        FieldExtractor.Field withoutImage = extract(reading(null, "ОСІШЬ ПРАННЯ", "Олена Коваль"))
            .get(FieldExtractor.TITLE);

        assertThat(image.value()).isEqualTo("Диплом");
        assertThat(image.confidence()).isEqualTo(0.96);
        assertThat(image.evidence().rule()).isEqualTo(FieldExtractor.Rule.IMAGE);
        assertThat(text.value()).isEqualTo("Грамота");
        assertThat(text.evidence().rule()).isEqualTo(FieldExtractor.Rule.ANCHORED);
        assertThat(honorary.value()).isEqualTo("Почесна грамота");
        assertThat(withoutImage == null || withoutImage.evidence().rule() != FieldExtractor.Rule.IMAGE).isTrue();
        assertThat(extract(reading(diploma, "ОСІШЬ"), 7L).get(FieldExtractor.TITLE).value())
            .isEqualTo("Диплом");
    }

    @Test
    void ac1_a_transliterated_kind_from_the_image_suggests_the_ukrainian_word() {
        FieldExtractor.Field dyplom = extract(reading(new OcrReading.Kind("dyplom", 0.9), "ОСІШЬ", "Олена Коваль"))
            .get(FieldExtractor.TITLE);
        FieldExtractor.Field honorary = extract(reading(new OcrReading.Kind("dyplom", 0.9), "Почесний", "ОСІШЬ"))
            .get(FieldExtractor.TITLE);
        FieldExtractor.Field diploma = extract(reading(new OcrReading.Kind("diploma", 0.9), "ОСІШЬ", "Олена Коваль"))
            .get(FieldExtractor.TITLE);

        assertThat(dyplom.value()).isEqualTo("Диплом");
        assertThat(dyplom.evidence().rule()).isEqualTo(FieldExtractor.Rule.IMAGE);
        assertThat(honorary.value()).isEqualTo("Диплом");
        assertThat(diploma.value()).isEqualTo("Diploma");
    }

    private Map<String, FieldExtractor.Field> extract(OcrReading reading) {
        return extractor.extract(reading.lines(), reading.kind());
    }

    private Map<String, FieldExtractor.Field> extract(OcrReading reading, long owner) {
        return extractor.extract(reading.lines(), reading.kind(), owner);
    }

    private static OcrReading reading(OcrReading.Kind kind, String... texts) {
        return new OcrReading("OCR", String.join("\n", texts), 0.9, 1, 1, Map.of(), lines(texts), List.of(), kind);
    }

    private static List<OcrReading.Line> lines(String... texts) {
        return Arrays.stream(texts).map(text -> new OcrReading.Line(text, 0.9)).toList();
    }
}

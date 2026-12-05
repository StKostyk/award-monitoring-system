package ua.edu.chnu.awards.ocr.fixture;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * The certificates of the labelled synthetic set (3.4.2, AC-2.1): 45 templates (five kinds of issuer, three layouts,
 * three font sets; every fourth template has a second page), issuers from {@code dataset/issuers.txt}, invented
 * recipients and dates in four written formats. The twelve benchmark templates of {@link CertificateFixture} stay
 * as they are; only its renderer is shared.
 */
public final class SyntheticCertificateFixture {

    /** The kinds of certificate, by the body that issues them. */
    public static final List<String> KINDS = List.of("school", "university", "sport", "science", "civic");
    /** Number of layouts. */
    public static final int LAYOUTS = 3;
    /** Number of font sets. */
    public static final int FONT_SETS = 3;
    /** Number of templates. */
    public static final int TEMPLATES = KINDS.size() * LAYOUTS * FONT_SETS;
    /** Number of written date formats. */
    public static final int DATE_FORMATS = 4;
    /** The issuers with their groups. */
    public static final List<Issuer> ISSUERS = readIssuers();

    private static final Map<String, List<String>> GROUPS = Map.of(
        "school", List.of("school", "regional", "ministry"),
        "university", List.of("university", "ministry", "state", "foreign"),
        "sport", List.of("sport", "regional", "ministry"),
        "science", List.of("science", "university", "foreign", "ministry"),
        "civic", List.of("civic", "regional", "state"));
    private static final Map<String, List<String>> TITLES = Map.of(
        "school", List.of("ГРАМОТА", "ПОХВАЛЬНИЙ ЛИСТ", "ПОДЯКА", "ДИПЛОМ"),
        "university", List.of("ПОЧЕСНА ГРАМОТА", "ПОДЯКА", "ГРАМОТА", "ПОДЯКА РЕКТОРА"),
        "sport", List.of("ДИПЛОМ І СТУПЕНЯ", "ДИПЛОМ ІІ СТУПЕНЯ", "ГРАМОТА", "ДИПЛОМ ПЕРЕМОЖЦЯ"),
        "science", List.of("ДИПЛОМ", "СЕРТИФІКАТ", "СВІДОЦТВО", "ДИПЛОМ ЛАУРЕАТА"),
        "civic", List.of("ПОДЯКА", "ПОЧЕСНА ГРАМОТА", "ВІДЗНАКА", "ПОДЯЧНИЙ ЛИСТ"));
    private static final List<String> TITLES_EN = List.of("CERTIFICATE OF APPRECIATION", "CERTIFICATE OF ACHIEVEMENT",
        "DIPLOMA", "LETTER OF APPRECIATION");
    private static final List<String> SURNAMES_MALE = List.of("Коваленку", "Савчуку", "Бойку", "Ткачуку", "Мельнику",
        "Гнатюку", "Кравчуку", "Федорюку", "Ярошенку", "Лисенку", "Гуцулу", "Дячуку", "Олійнику", "Павлюку");
    private static final List<String> NAMES_MALE = List.of("Андрію Івановичу", "Тарасу Миколайовичу",
        "Юрію Степановичу", "Богдану Ярославовичу", "Віталію Петровичу", "Сергію Олександровичу", "Ігорю Васильовичу",
        "Максиму Романовичу");
    private static final List<String> SURNAMES_FEMALE = List.of("Коваленко", "Мельник", "Ткачук", "Шевчук",
        "Лисенко", "Поліщук", "Бойко", "Гуцул", "Олійник", "Савчук", "Дячук", "Павлюк");
    private static final List<String> NAMES_FEMALE = List.of("Олені Петрівні", "Ірині Василівні", "Наталії Олегівні",
        "Оксані Дмитрівні", "Галині Романівні", "Марії Євгенівні", "Христині Іванівні", "Софії Андріївні");
    private static final List<String> NAMES_EN = List.of("Olena Kovalenko", "Andrii Savchuk", "Iryna Melnyk",
        "Taras Boiko", "Sofiia Pavliuk", "Maksym Oliinyk");
    private static final List<String> REASONS = List.of(
        "за вагомий внесок у розвиток освіти та науки, сумлінну працю і високий професіоналізм",
        "за перемогу в обласному етапі Всеукраїнської учнівської олімпіади",
        "за високі спортивні досягнення та гідне представлення області на чемпіонаті України",
        "за активну участь в організації міжнародної наукової конференції",
        "за багаторічну волонтерську діяльність і допомогу громаді",
        "за значні успіхи у підготовці фахівців та впровадження інноваційних методів навчання",
        "за найкращу доповідь на секції фізики і математики");
    private static final List<String> REASONS_EN = List.of(
        "for outstanding contribution to the international research project",
        "for excellent results in the summer school on data science",
        "for the best poster presentation of the conference");
    private static final String[] MONTHS_UK = {"січня", "лютого", "березня", "квітня", "травня", "червня", "липня",
        "серпня", "вересня", "жовтня", "листопада", "грудня"};
    private static final String[] MONTHS_EN = {"January", "February", "March", "April", "May", "June", "July",
        "August", "September", "October", "November", "December"};
    private static final List<String> SIGNERS = List.of("О. В. Мельник", "І. С. Коваль", "Р. М. Дячук", "Л. П. Гуцул",
        "Т. Я. Олійник", "В. Б. Савчук");
    private static final List<String> POSITIONS = List.of("Ректор", "Міністр", "Голова", "Директор", "Президент",
        "Голова оргкомітету");
    private static final String[][] FONTS = {
        {"NotoSerif-Regular", "NotoSerif-Bold"}, {"NotoSans-Regular", "NotoSans-Bold"},
        {"NotoSerif-Regular", "MarckScript"}};
    private static final int FIRST_YEAR = 2015;
    private static final int YEARS = 11;
    private static final int TWO_PAGE_EVERY = 4;

    private SyntheticCertificateFixture() {
    }

    /**
     * Builds one synthetic certificate; the same template and variant always give the same certificate.
     *
     * @param template the template, 0 to {@link #TEMPLATES} - 1
     * @param variant  any number
     * @return the certificate with its truth
     */
    public static Sample sample(int template, long variant) {
        Random random = new Random(template * 1_000_003L + variant);
        String kind = KINDS.get(template % KINDS.size());
        int layout = template / KINDS.size() % LAYOUTS;
        String[] fonts = FONTS[template / (KINDS.size() * LAYOUTS)];
        List<Issuer> candidates = ISSUERS.stream().filter(issuer -> GROUPS.get(kind).contains(issuer.group()))
            .toList();
        Issuer issuer = candidates.get(random.nextInt(candidates.size()));
        boolean english = "foreign".equals(issuer.group());
        String title = english ? pick(random, TITLES_EN) : pick(random, TITLES.get(kind));
        LocalDate date = LocalDate.of(FIRST_YEAR + random.nextInt(YEARS), 1 + random.nextInt(12),
            1 + random.nextInt(28));
        int dateFormat = random.nextInt(DATE_FORMATS);
        Style style = new Style(fonts[0], fonts[1], layout, english);
        List<CertificateFixture.Line> lines = english
            ? englishLines(random, style, issuer, title, written(date, dateFormat, true))
            : ukrainianLines(random, style, issuer, title, written(date, dateFormat, false));
        boolean landscape = layout == 1 ? template % 2 == 0 : template % 3 != 2;
        List<CertificateFixture.Certificate> pages = new ArrayList<>();
        pages.add(new CertificateFixture.Certificate(template, (int) variant, landscape, lines, date));
        if (template % TWO_PAGE_EVERY == TWO_PAGE_EVERY - 1) {
            pages.add(new CertificateFixture.Certificate(template + 1, (int) variant, false,
                secondPage(random, style), date));
        }
        return new Sample(template, kind, issuer, title, date, dateFormat, pages);
    }

    private static List<CertificateFixture.Line> ukrainianLines(Random random, Style style, Issuer issuer,
            String title, String date) {
        List<CertificateFixture.Line> lines = new ArrayList<>();
        String recipient = recipient(random);
        String signer = pick(random, POSITIONS) + "   " + pick(random, SIGNERS);
        switch (style.layout()) {
            case 0 -> {
                lines.add(new CertificateFixture.Line(issuer.nominative(), style.body(), 34));
                lines.add(new CertificateFixture.Line(title, style.accent(), 92));
                lines.add(new CertificateFixture.Line("нагороджується", style.body(), 40));
                lines.add(new CertificateFixture.Line(recipient, style.accent(), 60));
                lines.add(new CertificateFixture.Line(pick(random, REASONS), style.body(), 38));
                lines.add(new CertificateFixture.Line("Наказ № " + (10 + random.nextInt(890)) + " від " + date,
                    style.body(), 34));
                lines.add(new CertificateFixture.Line(signer, style.body(), 34));
            }
            case 1 -> {
                lines.add(new CertificateFixture.Line(title, style.accent(), 84));
                lines.add(new CertificateFixture.Line(recipient, style.accent(), 56));
                lines.add(new CertificateFixture.Line(pick(random, REASONS), style.body(), 36));
                lines.add(new CertificateFixture.Line(issuer.nominative(), style.body(), 32));
                lines.add(new CertificateFixture.Line(signer, style.body(), 32));
                lines.add(new CertificateFixture.Line(date, style.body(), 32));
            }
            default -> {
                lines.add(new CertificateFixture.Line(title, style.accent(), 96));
                lines.add(new CertificateFixture.Line(issuer.genitive(), style.body(), 40));
                lines.add(new CertificateFixture.Line("висловлюється щира подяка", style.body(), 38));
                lines.add(new CertificateFixture.Line(recipient, style.accent(), 60));
                lines.add(new CertificateFixture.Line(pick(random, REASONS), style.body(), 36));
                lines.add(new CertificateFixture.Line("м. Чернівці, " + date, style.body(), 32));
                lines.add(new CertificateFixture.Line(signer, style.body(), 32));
            }
        }
        return lines;
    }

    private static List<CertificateFixture.Line> englishLines(Random random, Style style, Issuer issuer, String title,
            String date) {
        List<CertificateFixture.Line> lines = new ArrayList<>();
        String issuerLine = issuer.nominative();
        if (style.layout() != 1) {
            lines.add(new CertificateFixture.Line(issuerLine, style.body(), 34));
        }
        lines.add(new CertificateFixture.Line(title, style.accent(), 80));
        lines.add(new CertificateFixture.Line("is presented to", style.body(), 36));
        lines.add(new CertificateFixture.Line(pick(random, NAMES_EN), style.accent(), 60));
        lines.add(new CertificateFixture.Line(pick(random, REASONS_EN), style.body(), 38));
        if (style.layout() == 1) {
            lines.add(new CertificateFixture.Line(issuerLine, style.body(), 32));
        }
        lines.add(new CertificateFixture.Line(date, style.body(), 34));
        lines.add(new CertificateFixture.Line("President   " + pick(random, NAMES_EN), style.body(), 34));
        return lines;
    }

    private static List<CertificateFixture.Line> secondPage(Random random, Style style) {
        List<CertificateFixture.Line> lines = new ArrayList<>();
        lines.add(new CertificateFixture.Line(style.english() ? "Annex" : "Додаток", style.accent(), 48));
        for (int i = 0; i < 4 + random.nextInt(4); i++) {
            lines.add(new CertificateFixture.Line((i + 1) + ". " + recipient(random), style.body(), 34));
        }
        return lines;
    }

    /**
     * Writes a date in one of the four formats: 0 numeric (12.03.2024), 1 words (12 березня 2024 р.), 2 quoted day
     * («12» березня 2024 року) and 3 slashed (12/03/2024); English certificates write the words as March 12, 2024 and
     * the quoted form as 12 March 2024.
     *
     * @param date    the date
     * @param format  the format, 0 to 3
     * @param english whether the certificate is in English
     * @return the written date
     */
    public static String written(LocalDate date, int format, boolean english) {
        int day = date.getDayOfMonth();
        int month = date.getMonthValue();
        int year = date.getYear();
        return switch (format) {
            case 0 -> String.format(Locale.ROOT, "%02d.%02d.%d", day, month, year);
            case 1 -> english ? MONTHS_EN[month - 1] + " " + day + ", " + year
                : day + " " + MONTHS_UK[month - 1] + " " + year + " р.";
            case 2 -> english ? day + " " + MONTHS_EN[month - 1] + " " + year
                : "«" + day + "» " + MONTHS_UK[month - 1] + " " + year + " року";
            default -> String.format(Locale.ROOT, "%02d/%02d/%d", day, month, year);
        };
    }

    private static String recipient(Random random) {
        return random.nextBoolean()
            ? pick(random, SURNAMES_MALE) + " " + pick(random, NAMES_MALE)
            : pick(random, SURNAMES_FEMALE) + " " + pick(random, NAMES_FEMALE);
    }

    private static String pick(Random random, List<String> values) {
        return values.get(random.nextInt(values.size()));
    }

    private static List<Issuer> readIssuers() {
        List<Issuer> issuers = new ArrayList<>();
        try (InputStream in = Objects.requireNonNull(
                SyntheticCertificateFixture.class.getResourceAsStream("/dataset/issuers.txt"), "dataset/issuers.txt");
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String entry = line.strip();
                if (!entry.isEmpty() && !entry.startsWith("#")) {
                    String[] parts = entry.split("\\|");
                    issuers.add(new Issuer(parts[0].strip(), parts[1].strip(), parts[2].strip()));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.copyOf(issuers);
    }

    /**
     * An issuer of the synthetic set.
     *
     * @param group      the issuer group
     * @param nominative the name in the nominative, the truth of the issuer field
     * @param genitive   the name in the genitive
     */
    public record Issuer(String group, String nominative, String genitive) {
    }

    /**
     * The fonts and layout of one certificate.
     *
     * @param body    the body font
     * @param accent  the font of the title and the recipient
     * @param layout  the layout, 0 to {@link #LAYOUTS} - 1
     * @param english whether the text is English
     */
    private record Style(String body, String accent, int layout, boolean english) {
    }

    /**
     * A synthetic certificate with its truth.
     *
     * @param template   the template
     * @param kind       the kind of issuer
     * @param issuer     the issuer
     * @param title      the title line as printed
     * @param date       the award date
     * @param dateFormat the written format of the date
     * @param pages      the pages, one or two
     */
    public record Sample(int template, String kind, Issuer issuer, String title, LocalDate date, int dateFormat,
                         List<CertificateFixture.Certificate> pages) {

        /**
         * Copies the pages.
         */
        public Sample {
            pages = List.copyOf(pages);
        }

        /**
         * The truth in the form the field benchmark reads: issuer, kind (the title line) and the ISO date.
         *
         * @return issuer, kind and date
         */
        public Map<String, String> fields() {
            return Map.of("issuer", issuer.nominative(), "kind", title, "date", date.toString());
        }
    }
}

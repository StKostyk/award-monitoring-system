package ua.edu.chnu.awards.ocr.fixture;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders synthetic award certificates from twelve templates with known text, at 300 DPI. No real person,
 * certificate or signature is used: names, issuers and numbers are drawn from invented lists.
 */
public final class CertificateFixture {

    /** Number of templates. */
    public static final int TEMPLATES = 12;

    private static final int DPI = 300;
    private static final int A4_SHORT = 2480;
    private static final int A4_LONG = 3508;
    private static final Map<String, Font> FONTS = new ConcurrentHashMap<>();

    private static final String[] TITLES_UK = {
        "ПОЧЕСНА ГРАМОТА", "ГРАМОТА", "ПОДЯКА", "ДИПЛОМ", "СЕРТИФІКАТ", "СВІДОЦТВО", "ДИПЛОМ І СТУПЕНЯ",
        "ПОДЯКА РЕКТОРА", "ПОЧЕСНА ГРАМОТА", "ГРАМОТА"
    };
    private static final String[] TITLES_EN = {"CERTIFICATE OF APPRECIATION", "CERTIFICATE OF ACHIEVEMENT"};
    private static final String[] NAMES_UK = {
        "Коваленко Олені Петрівні", "Савчуку Андрію Івановичу", "Мельник Ірині Василівні",
        "Бойку Тарасу Миколайовичу", "Ткачук Наталії Олегівні", "Гнатюку Юрію Степановичу",
        "Шевчук Оксані Дмитрівні", "Кравчуку Богдану Ярославовичу", "Лисенко Галині Романівні",
        "Федорюку Віталію Петровичу", "Поліщук Марії Євгенівні", "Ярошенку Сергію Олександровичу"
    };
    private static final String[] NAMES_EN = {"Olena Kovalenko", "Andrii Savchuk", "Iryna Melnyk", "Taras Boiko"};
    private static final String[] ISSUERS_UK = {
        "Міністерство освіти і науки України", "Чернівецький національний університет імені Юрія Федьковича",
        "Чернівецька обласна державна адміністрація", "Національна академія наук України",
        "Департамент освіти і науки Чернівецької обласної державної адміністрації",
        "Українська асоціація викладачів природничих дисциплін", "Вчена рада університету"
    };
    private static final String[] ISSUERS_EN = {
        "European Association for Applied Sciences", "International Society of Mathematical Education"
    };
    private static final String[] REASONS_UK = {
        "за вагомий внесок у розвиток освіти та науки, сумлінну працю і високий професіоналізм",
        "за багаторічну плідну науково-педагогічну діяльність та з нагоди Дня науки",
        "за перемогу у Всеукраїнському конкурсі студентських наукових робіт",
        "за активну участь в організації міжнародної наукової конференції",
        "за значні успіхи у підготовці фахівців та впровадження інноваційних методів навчання",
        "за високі досягнення у науковій роботі та зміцнення авторитету університету"
    };
    private static final String[] REASONS_EN = {
        "for outstanding contribution to the international research project",
        "for excellent results in the summer school on data science"
    };
    private static final String[] MONTHS_UK = {
        "січня", "лютого", "березня", "квітня", "травня", "червня", "липня", "серпня", "вересня", "жовтня",
        "листопада", "грудня"
    };
    private static final String[] MONTHS_EN = {
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October",
        "November", "December"
    };
    private static final String[] SIGNERS = {"О. В. Мельник", "І. С. Коваль", "Р. М. Дячук", "Л. П. Гуцул"};
    private static final String[] POSITIONS = {"Ректор", "Міністр", "Голова", "Директор департаменту"};

    private CertificateFixture() {
    }

    /**
     * Builds the content of one certificate.
     *
     * @param template the template, 0 to 11 (10 and 11 are English)
     * @param variant the variant, any number; the same pair always gives the same certificate
     * @return the certificate
     */
    public static Certificate certificate(int template, int variant) {
        Random random = new Random(template * 1_000L + variant);
        boolean english = template >= TEMPLATES - 2;
        boolean landscape = template % 3 != 1;
        List<Line> lines = new ArrayList<>();
        int year = 2018 + random.nextInt(8);
        int day = 1 + random.nextInt(28);
        int month = random.nextInt(12);
        String serif = template % 2 == 0 ? "NotoSerif" : "NotoSans";
        String accent = template % 4 == 3 ? "MarckScript" : serif + "-Bold";
        Style style = new Style(template, serif + "-Regular", accent, LocalDate.of(year, month + 1, day));
        if (english) {
            englishLines(lines, random, style);
        } else {
            ukrainianLines(lines, random, style);
        }
        return new Certificate(template, variant, landscape, lines, style.date());
    }

    private static void englishLines(List<Line> lines, Random random, Style style) {
        LocalDate date = style.date();
        lines.add(new Line(pick(random, ISSUERS_EN), style.body(), 34));
        lines.add(new Line(TITLES_EN[style.template() % 2], style.accent(), 86));
        lines.add(new Line("is presented to", style.body(), 36));
        lines.add(new Line(pick(random, NAMES_EN), style.accent(), 60));
        lines.add(new Line(pick(random, REASONS_EN), style.body(), 38));
        lines.add(new Line(MONTHS_EN[date.getMonthValue() - 1] + " " + date.getDayOfMonth() + ", " + date.getYear(),
                style.body(), 34));
        lines.add(new Line("President   " + pick(random, NAMES_EN), style.body(), 34));
    }

    private static void ukrainianLines(List<Line> lines, Random random, Style style) {
        int template = style.template();
        LocalDate date = style.date();
        lines.add(new Line(pick(random, ISSUERS_UK), style.body(), 34));
        lines.add(new Line(TITLES_UK[template % TITLES_UK.length], style.accent(), 92));
        lines.add(new Line(template % 2 == 0 ? "нагороджується" : "висловлюється щира подяка", style.body(), 40));
        lines.add(new Line(pick(random, NAMES_UK), style.accent(), 60));
        lines.add(new Line(pick(random, REASONS_UK), style.body(), 38));
        String written = template % 3 == 0
                ? date.getDayOfMonth() + " " + MONTHS_UK[date.getMonthValue() - 1] + " " + date.getYear() + " р."
                : String.format("%02d.%02d.%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
        lines.add(new Line("Наказ № " + (10 + random.nextInt(890)) + " від " + written, style.body(), 34));
        lines.add(new Line(pick(random, POSITIONS) + "   " + pick(random, SIGNERS), style.body(), 34));
        lines.add(new Line("м. Чернівці", style.body(), 30));
    }

    /**
     * Renders a certificate on a white or tinted page with the frame of its template.
     *
     * @param certificate the certificate
     * @return the rendered page and the text in reading order
     */
    public static Rendered render(Certificate certificate) {
        int width = certificate.landscape() ? A4_LONG : A4_SHORT;
        int height = certificate.landscape() ? A4_SHORT : A4_LONG;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        int template = certificate.template();
        Palette palette = palette(template);
        g.setColor(palette.paper());
        g.fillRect(0, 0, width, height);
        drawFrame(g, template, width, height);
        int margin = width / 8;
        int y = height / 7;
        List<String> truth = new ArrayList<>();
        for (int i = 0; i < certificate.lines().size(); i++) {
            Line line = certificate.lines().get(i);
            Font font = font(line.font()).deriveFont((float) line.points() * DPI / 150f);
            g.setFont(font);
            g.setColor(i == 1 ? palette.title() : palette.ink());
            FontMetrics metrics = g.getFontMetrics();
            for (String wrapped : wrap(line.text(), metrics, width - 2 * margin)) {
                y += metrics.getAscent();
                int x = (width - metrics.stringWidth(wrapped)) / 2;
                g.drawString(wrapped, x, y);
                y += metrics.getDescent() + metrics.getLeading() + metrics.getHeight() / 2;
                truth.add(wrapped);
            }
            y += i == 1 ? metrics.getHeight() / 2 : metrics.getHeight() / 4;
        }
        g.dispose();
        return new Rendered(image, String.join("\n", truth));
    }

    private static Palette palette(int template) {
        Color paper = template % 3 == 2 ? new Color(250, 244, 226) : Color.WHITE;
        Color ink = template % 5 == 4 ? new Color(20, 40, 110) : new Color(25, 25, 25);
        Color title = template % 2 == 0 ? new Color(140, 20, 30) : new Color(30, 60, 120);
        return new Palette(paper, ink, title);
    }

    private static void drawFrame(Graphics2D g, int template, int width, int height) {
        int inset = width / 30;
        Color frame = switch (template % 4) {
            case 0 -> new Color(170, 130, 40);
            case 1 -> new Color(30, 70, 140);
            case 2 -> new Color(120, 20, 30);
            default -> new Color(60, 110, 60);
        };
        g.setColor(frame);
        g.setStroke(new BasicStroke(template % 2 == 0 ? 18f : 8f));
        g.drawRect(inset, inset, width - 2 * inset, height - 2 * inset);
        if (template % 3 != 0) {
            g.setStroke(new BasicStroke(4f));
            int inner = inset + 30;
            g.drawRect(inner, inner, width - 2 * inner, height - 2 * inner);
        }
        if (template % 4 == 1) {
            int band = height / 14;
            g.fillRect(inset, inset, width - 2 * inset, band / 3);
            g.fillRect(inset, height - inset - band / 3, width - 2 * inset, band / 3);
        }
    }

    private static List<String> wrap(String text, FontMetrics metrics, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (metrics.stringWidth(candidate) > maxWidth && !current.isEmpty()) {
                lines.add(current.toString());
                current = new StringBuilder(word);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        lines.add(current.toString());
        return lines;
    }

    private static String pick(Random random, String[] values) {
        return values[random.nextInt(values.length)];
    }

    /**
     * Loads a font of the test resources.
     *
     * @param name the file name without extension, e.g. {@code NotoSerif-Bold}
     * @return the font at 1 point
     */
    public static Font font(String name) {
        String file = "MarckScript".equals(name) ? "MarckScript-Regular" : name;
        return FONTS.computeIfAbsent(file, key -> {
            try (InputStream in = CertificateFixture.class.getResourceAsStream("/fonts/" + key + ".ttf")) {
                return Font.createFont(Font.TRUETYPE_FONT, Objects.requireNonNull(in, key));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (FontFormatException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /**
     * The fonts and date of one certificate.
     *
     * @param template the template
     * @param body the body font
     * @param accent the font of the title and the name
     * @param date the award date
     */
    private record Style(int template, String body, String accent, LocalDate date) {
    }

    /**
     * The colours of a template.
     *
     * @param paper the page
     * @param ink the body text
     * @param title the title
     */
    private record Palette(Color paper, Color ink, Color title) {
    }

    /**
     * One line of a certificate.
     *
     * @param text the text
     * @param font the font file name
     * @param points the size in points at 150 DPI
     */
    public record Line(String text, String font, int points) {
    }

    /**
     * The content of a certificate.
     *
     * @param template the template
     * @param variant the variant
     * @param landscape the page orientation
     * @param lines the lines in reading order
     * @param date the award date written on it
     */
    public record Certificate(int template, int variant, boolean landscape, List<Line> lines, LocalDate date) {

        /**
         * Copies the lines.
         */
        public Certificate {
            lines = List.copyOf(lines);
        }

        /**
         * The fields a reader should find: the issuer (first line), the kind (second line) and the date.
         *
         * @return issuer, kind and ISO date
         */
        public Map<String, String> fields() {
            return Map.of("issuer", lines.get(0).text(), "kind", lines.get(1).text(), "date", date.toString());
        }
    }

    /**
     * A rendered page and its text.
     *
     * @param image the page
     * @param truth the text as drawn, lines separated by a newline
     */
    public record Rendered(BufferedImage image, String truth) {
    }
}

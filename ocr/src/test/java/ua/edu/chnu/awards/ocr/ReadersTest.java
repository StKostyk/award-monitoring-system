package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ua.edu.chnu.awards.ocr.fixture.FakeRunnerFixture;

class ReadersTest {

    private static final String TWO_PAGES = "Pages:          5\nPage    1 size: 595.28 x 841.89 pts (A4)\n"
            + "Page    2 size: 595.28 x 841.89 pts (A4)\n";
    private static final String EMPTY_TSV = FakeRunnerFixture.TSV.lines().limit(3)
            .collect(Collectors.joining("\n"));

    @TempDir
    private Path dir;

    private final EngineLimits limits = EngineLimits.fromEnvironment(Map.of());

    @Test
    void ac11_tsv_gives_words_with_confidence_between_zero_and_one_and_the_page_size() {
        TsvParser.Parsed parsed = new TsvParser().parse(FakeRunnerFixture.TSV);

        assertThat(parsed.size()).isEqualTo(new PixelSize(1000, 800));
        assertThat(parsed.words()).extracting(OcrWord::text).containsExactly("ПОЧЕСНА", "ГРАМОТА");
        assertThat(parsed.words().getFirst().confidence()).isEqualTo(0.965);
        assertThat(parsed.words().get(1)).isEqualTo(new OcrWord("ГРАМОТА", 0.8, 220, 10, 250, 60));
    }

    @Test
    void ac11_tesseract_reader_builds_the_page_with_a_length_weighted_confidence() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture();

        OcrPage page = new TesseractReader(runner, "ukr+eng").read(dir, "input.png", 1, 0, deadline());

        assertThat(page.text()).isEqualTo("ПОЧЕСНА ГРАМОТА");
        assertThat(page.width()).isEqualTo(1000);
        assertThat(page.confidence()).isEqualTo((0.965 * 7 + 0.8 * 7) / 14);
        assertThat(runner.calls().getFirst()).containsExactly("tesseract", "input.png", "ocr-1", "-l", "ukr+eng",
                "txt", "tsv");
    }

    @Test
    void ac61_a_page_without_words_is_read_again_as_one_block() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture().on("tesseract", (command, workDir) -> {
            boolean block = "6".equals(psm(command));
            writeOutput(workDir, command.get(2), block ? "ЧЕРНІВЕЦЬКА АДМІНІСТРАЦІЯ" : "",
                    block ? FakeRunnerFixture.TSV : EMPTY_TSV);
            return "";
        });

        OcrPage page = new TesseractReader(runner, "ukr+eng").read(dir, "input.png", 1, 0, deadline());

        assertThat(page.text()).isEqualTo("ЧЕРНІВЕЦЬКА АДМІНІСТРАЦІЯ");
        assertThat(page.words()).hasSize(2);
        assertThat(runner.calls()).hasSize(2);
        assertThat(runner.calls().get(1)).containsExactly("tesseract", "input.png", "ocr-1-psm6", "-l", "ukr+eng",
                "--psm", "6", "txt", "tsv");
    }

    @Test
    void ac61_sparse_text_is_the_last_pass_and_an_empty_page_stays_empty() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture().on("tesseract", (command, workDir) -> {
            writeOutput(workDir, command.get(2), "", EMPTY_TSV);
            return "";
        });

        OcrPage page = new TesseractReader(runner, "ukr").read(dir, "input.png", 2, 0, deadline());

        assertThat(page.text()).isEmpty();
        assertThat(page.confidence()).isZero();
        assertThat(runner.calls()).extracting(command -> command.get(2))
                .containsExactly("ocr-2", "ocr-2-psm6", "ocr-2-psm11");
        assertThat(psm(runner.calls().get(2))).isEqualTo("11");
    }

    @Test
    void ac61_a_page_with_words_is_read_once() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture();

        new TesseractReader(runner, "ukr+eng").read(dir, "input.png", 1, 0, deadline());

        assertThat(runner.calls()).hasSize(1);
    }

    @Test
    void ac61_text_without_scored_words_ends_the_passes() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture().on("tesseract", (command, workDir) -> {
            writeOutput(workDir, command.get(2), psm(command) == null ? "" : "ДИПЛОМ", EMPTY_TSV);
            return "";
        });

        OcrPage page = new TesseractReader(runner, "ukr+eng").read(dir, "input.png", 1, 0, deadline());

        assertThat(page.text()).isEqualTo("ДИПЛОМ");
        assertThat(runner.calls()).extracting(ReadersTest::psm).containsExactly(null, "6");
    }

    @Test
    void ac61_a_rendered_page_of_known_resolution_is_read_once_even_when_blank() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture().on("tesseract", (command, workDir) -> {
            writeOutput(workDir, command.get(2), "", EMPTY_TSV);
            return "";
        });

        OcrPage page = new TesseractReader(runner, "ukr").read(dir, "page-2.pgm", 2, 300, deadline());

        assertThat(page.text()).isEmpty();
        assertThat(runner.calls()).hasSize(1);
    }

    @Test
    void tesseract_without_output_files_is_unreadable() {
        FakeRunnerFixture runner = new FakeRunnerFixture().on("tesseract", (command, workDir) -> "");

        assertThatThrownBy(() -> new TesseractReader(runner, "ukr").read(dir, "input.png", 1, 300, deadline()))
                .isInstanceOfSatisfying(ReadFailure.class, failure -> assertThat(failure.status()).isEqualTo(422));
    }

    @Test
    void ac12_pdf_with_a_text_layer_is_taken_from_the_layer_with_confidence_one() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture()
                .on("pdfinfo", (command, workDir) -> TWO_PAGES)
                .on("pdftotext", (command, workDir) -> "ПОЧЕСНА ГРАМОТА Міністерства освіти і науки України\f"
                        + "друга сторінка з текстом\f");

        PdfReader.Pages pages = pdfReader(runner).read(dir, "input.pdf", deadline());

        assertThat(pages.source()).isEqualTo(ReadResult.SOURCE_TEXT_LAYER);
        assertThat(pages.pages()).hasSize(2);
        assertThat(pages.pages().getFirst().confidence()).isEqualTo(1.0);
        assertThat(runner.calls().get(1)).contains("-l", "2");
        assertThat(runner.calls()).noneMatch(call -> "pdftoppm".equals(call.getFirst()));
    }

    @Test
    void ac12_text_layer_pages_keep_their_number_when_an_earlier_page_is_blank() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture()
                .on("pdfinfo", (command, workDir) -> TWO_PAGES)
                .on("pdftotext", (command, workDir) -> " \fТекст лише на другій сторінці документа, довгий\f");

        PdfReader.Pages pages = pdfReader(runner).read(dir, "input.pdf", deadline());

        assertThat(pages.pages()).extracting(OcrPage::number).containsExactly(2);
    }

    @Test
    void ac12_scanned_pdf_renders_the_first_two_pages_at_300_dpi_and_reads_them() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture()
                .on("pdfinfo", (command, workDir) -> TWO_PAGES)
                .on("pdftotext", (command, workDir) -> "\f \f")
                .on("pdftoppm", (command, workDir) -> {
                    FakeRunnerFixture.write(workDir.resolve("page-1.pgm"), "pgm");
                    FakeRunnerFixture.write(workDir.resolve("page-2.pgm"), "pgm");
                    FakeRunnerFixture.write(workDir.resolve("other.txt"), "x");
                    return "";
                });

        PdfReader.Pages pages = pdfReader(runner).read(dir, "input.pdf", deadline());

        assertThat(pages.source()).isEqualTo(ReadResult.SOURCE_OCR);
        assertThat(pages.pages()).extracting(OcrPage::number).containsExactly(1, 2);
        assertThat(runner.calls().get(2)).containsSequence("-r", "300");
        assertThat(runner.calls().get(3)).contains("page-1.pgm", "--dpi", "300");
    }

    @Test
    void ac13_pdf_without_pages_an_oversized_page_or_no_render_is_unreadable() {
        assertPdfUnreadable(new FakeRunnerFixture().on("pdfinfo", (command, workDir) -> "Title: x\n"));
        assertPdfUnreadable(new FakeRunnerFixture().on("pdfinfo", (command, workDir) -> "Pages: 0\n"));
        assertPdfUnreadable(new FakeRunnerFixture().on("pdfinfo",
                (command, workDir) -> "Pages: 1\nPage    1 size: 4000 x 4000 pts\n"));
        assertPdfUnreadable(new FakeRunnerFixture()
                .on("pdfinfo", (command, workDir) -> "Pages: 1\n")
                .on("pdftotext", (command, workDir) -> "")
                .on("pdftoppm", (command, workDir) -> ""));
    }

    @Test
    void ac11_probe_reports_the_version_languages_and_language_data() throws Exception {
        Path versions = dir.resolve("versions.properties");
        FakeRunnerFixture.write(versions, "tessdata=ukr 1:4.1.0-2, eng 1:4.1.0-2\n");
        FakeRunnerFixture runner = probeRunner("List of available languages (3):\neng\nosd\nukr\n");

        EngineInfo engine = new EngineProbe(runner, dir, versions).probe("ukr+eng");

        assertThat(engine).isEqualTo(new EngineInfo("tesseract", "5.3.4", "ukr+eng", "ukr 1:4.1.0-2, eng 1:4.1.0-2"));
    }

    @Test
    void probe_without_versions_file_reports_unknown_data_and_refuses_a_missing_language() throws Exception {
        FakeRunnerFixture runner = probeRunner("List of available languages (1):\neng\n");

        assertThat(new EngineProbe(runner, dir, dir.resolve("none")).probe("eng").languageData()).isEqualTo("unknown");
        assertThat(new EngineProbe(runner, dir, dir).probe("eng").languageData()).isEqualTo("unknown");
        assertThatThrownBy(() -> new EngineProbe(runner, dir, dir.resolve("none")).probe("ukr+eng"))
                .hasMessageContaining("ukr");
    }

    @Test
    void probe_with_an_unexpected_version_line_reports_unknown() throws Exception {
        FakeRunnerFixture runner = new FakeRunnerFixture().on("tesseract", (command, workDir) ->
                "--version".equals(command.get(1)) ? "something else" : "eng\n");

        assertThat(new EngineProbe(runner, dir, dir.resolve("none")).probe("eng").version()).isEqualTo("unknown");
    }

    private void assertPdfUnreadable(FakeRunnerFixture runner) {
        assertThatThrownBy(() -> pdfReader(runner).read(dir, "input.pdf", deadline()))
                .isInstanceOfSatisfying(ReadFailure.class, failure -> assertThat(failure.status()).isEqualTo(422));
    }

    private PdfReader pdfReader(FakeRunnerFixture runner) {
        return new PdfReader(runner, new TesseractReader(runner, "ukr+eng"), new Preprocessor(false), limits);
    }

    private static FakeRunnerFixture probeRunner(String languages) {
        return new FakeRunnerFixture().on("tesseract", (command, workDir) ->
                "--version".equals(command.get(1)) ? "tesseract 5.3.4\n leptonica-1.82.0\n" : languages);
    }

    private static Instant deadline() {
        return Instant.now().plus(Duration.ofSeconds(30));
    }

    private static String psm(List<String> command) {
        int index = command.indexOf("--psm");
        return index < 0 ? null : command.get(index + 1);
    }

    private static void writeOutput(Path workDir, String base, String text, String tsv) {
        FakeRunnerFixture.write(workDir.resolve(base + ".txt"), text);
        FakeRunnerFixture.write(workDir.resolve(base + ".tsv"), tsv);
    }

    @Test
    void limits_have_the_adr_defaults_and_read_the_environment() {
        assertThat(limits).isEqualTo(new EngineLimits(8090, 10L * 1024 * 1024, 40_000_000L, 2,
                Duration.ofSeconds(25), 8, "ukr+eng", true, true));
        assertThat(EngineLimits.fromEnvironment(Map.of("OCR_KIND", "false")).kind()).isFalse();
        assertThat(EngineLimits.fromEnvironment(Map.of("OCR_PREPROCESS", "false")).preprocess()).isFalse();
        assertThat(EngineLimits.fromEnvironment(Map.of("OCR_QUEUE", "3", "OCR_LANGUAGES", "eng")))
                .extracting(EngineLimits::waiting, EngineLimits::languages).containsExactly(3, "eng");
        assertThat(InputFormat.fromContentType("image/PNG; charset=binary")).contains(InputFormat.PNG);
        assertThat(InputFormat.fromContentType(null)).isEmpty();
        assertThat(List.of(InputFormat.values())).extracting(InputFormat::mediaType)
                .containsExactly("image/png", "image/jpeg", "image/webp", "application/pdf");
    }
}

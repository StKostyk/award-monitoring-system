package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ua.edu.chnu.awards.ocr.fixture.ChildProgramFixture;

class ProcessCommandRunnerTest {

    private final ProcessCommandRunner runner = new ProcessCommandRunner();

    @TempDir
    private Path dir;

    @Test
    void returns_the_standard_output() throws Exception {
        String out = runner.run(ChildProgramFixture.command("echo", "Привіт"), dir, inSeconds(30));

        assertThat(out.strip()).isEqualTo("Привіт");
    }

    @Test
    void ac13_a_job_over_the_time_limit_is_stopped_with_504() {
        long started = System.nanoTime();

        assertThatThrownBy(() -> runner.run(ChildProgramFixture.command("sleep", "30000"), dir, inSeconds(1)))
                .isInstanceOfSatisfying(ReadFailure.class, failure -> assertThat(failure.status()).isEqualTo(504));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void a_past_deadline_stops_at_once() {
        assertThatThrownBy(() -> runner.run(ChildProgramFixture.command("echo", "x"), dir, Instant.now()))
                .isInstanceOfSatisfying(ReadFailure.class, failure -> assertThat(failure.status()).isEqualTo(504));
    }

    @Test
    void a_failing_program_gives_422_with_its_first_error_line() {
        assertThatThrownBy(() -> runner.run(ChildProgramFixture.command("fail", "broken input"), dir, inSeconds(30)))
                .isInstanceOfSatisfying(ReadFailure.class, failure -> {
                    assertThat(failure.status()).isEqualTo(422);
                    assertThat(failure.getMessage()).contains("broken input");
                });
    }

    @Test
    void a_missing_program_gives_422() {
        assertThatThrownBy(() -> runner.run(List.of("no-such-program-ocr"), dir, inSeconds(5)))
                .isInstanceOfSatisfying(ReadFailure.class, failure -> assertThat(failure.status()).isEqualTo(422));
    }

    private static Instant inSeconds(long seconds) {
        return Instant.now().plusSeconds(seconds);
    }
}

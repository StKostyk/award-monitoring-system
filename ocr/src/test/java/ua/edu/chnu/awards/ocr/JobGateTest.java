package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class JobGateTest {

    private static final int WAITING = 8;

    @Test
    void ac13_one_runs_eight_wait_and_the_ninth_waiting_job_gets_503() throws Exception {
        JobGate gate = new JobGate(WAITING);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        List<Future<Integer>> jobs = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < WAITING + 1; i++) {
                jobs.add(pool.submit(() -> gate.run(() -> {
                    maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                    release.await(10, TimeUnit.SECONDS);
                    running.decrementAndGet();
                    return 1;
                })));
            }
            while (gate.admitted() < WAITING + 1) {
                Thread.onSpinWait();
            }

            assertThatThrownBy(() -> gate.run(() -> 1)).isInstanceOfSatisfying(ReadFailure.class,
                    failure -> assertThat(failure.status()).isEqualTo(503));

            release.countDown();
            for (Future<Integer> job : jobs) {
                assertThat(job.get(10, TimeUnit.SECONDS)).isEqualTo(1);
            }
        }
        assertThat(maxRunning.get()).isEqualTo(1);
        assertThat(gate.admitted()).isZero();
    }

    @Test
    void a_failing_job_frees_its_place() {
        JobGate gate = new JobGate(0);
        assertThatThrownBy(() -> gate.run(() -> {
            throw ReadFailure.timeout();
        })).isInstanceOf(ReadFailure.class);
        assertThat(gate.admitted()).isZero();
    }
}

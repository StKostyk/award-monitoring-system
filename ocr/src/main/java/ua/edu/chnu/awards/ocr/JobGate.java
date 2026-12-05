package ua.edu.chnu.awards.ocr;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Admits one running job and a bounded number of waiting ones; a request beyond that is refused at once, before
 * its body is read.
 */
public final class JobGate {

    private final Semaphore running = new Semaphore(1, true);
    private final AtomicInteger admitted = new AtomicInteger();
    private final int capacity;

    /**
     * Creates a gate.
     *
     * @param waiting how many jobs may wait while one runs
     */
    public JobGate(int waiting) {
        this.capacity = waiting + 1;
    }

    /**
     * Takes a place in the queue; every successful call is followed by {@link #leave()}.
     *
     * @throws ReadFailure 503 when the queue is full
     */
    public void enter() throws ReadFailure {
        if (admitted.incrementAndGet() > capacity) {
            admitted.decrementAndGet();
            throw new ReadFailure(ReadFailure.SERVICE_UNAVAILABLE, "busy", "The queue is full");
        }
    }

    /**
     * Gives the place back.
     */
    public void leave() {
        admitted.decrementAndGet();
    }

    /**
     * Runs a job of an admitted request once the running one has finished.
     *
     * @param job the job
     * @param <T> the result type
     * @return the result
     * @throws ReadFailure the failure of the job
     * @throws InterruptedException when the wait is interrupted
     */
    public <T> T runAlone(Job<T> job) throws ReadFailure, InterruptedException {
        running.acquire();
        try {
            return job.call();
        } finally {
            running.release();
        }
    }

    /**
     * Takes a place, runs the job alone and gives the place back.
     *
     * @param job the job
     * @param <T> the result type
     * @return the result
     * @throws ReadFailure 503 when the queue is full, or the failure of the job
     * @throws InterruptedException when the wait is interrupted
     */
    public <T> T run(Job<T> job) throws ReadFailure, InterruptedException {
        enter();
        try {
            return runAlone(job);
        } finally {
            leave();
        }
    }

    /**
     * Returns the jobs running or waiting now.
     *
     * @return the admitted count
     */
    public int admitted() {
        return admitted.get();
    }

    /**
     * A unit of work that may fail with a {@link ReadFailure}.
     *
     * @param <T> the result type
     */
    @FunctionalInterface
    public interface Job<T> {

        /**
         * Runs the job.
         *
         * @return the result
         * @throws ReadFailure when the input is refused or the job fails
         * @throws InterruptedException when the job is interrupted
         */
        T call() throws ReadFailure, InterruptedException;
    }
}

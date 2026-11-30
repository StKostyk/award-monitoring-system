package ua.edu.chnu.awards.ocr;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs a program as a child process with its output in files of the job directory, and stops it with all its
 * descendants at the deadline.
 */
public final class ProcessCommandRunner implements CommandRunner {

    private static final Logger LOG = Logger.getLogger(ProcessCommandRunner.class.getName());
    private static final int MESSAGE_LENGTH = 200;
    private static final Duration KILL_WAIT = Duration.ofSeconds(5);

    private final AtomicLong sequence = new AtomicLong();

    @Override
    public String run(List<String> command, Path workDir, Instant deadline) throws ReadFailure, InterruptedException {
        long step = sequence.incrementAndGet();
        File out = workDir.resolve("cmd-" + step + ".out").toFile();
        File err = workDir.resolve("cmd-" + step + ".err").toFile();
        Process process = start(command, workDir, out, err);
        try {
            await(process, deadline);
            if (process.exitValue() != 0) {
                throw ReadFailure.unreadable(command.getFirst() + " failed: " + firstLine(err.toPath()));
            }
            return Files.readString(out.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw ReadFailure.unreadable("The program output could not be read", e);
        } finally {
            if (process.isAlive()) {
                stop(process);
            }
        }
    }

    private static void stop(Process process) throws InterruptedException {
        List<ProcessHandle> children = process.descendants().toList();
        children.forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        process.waitFor(KILL_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        for (ProcessHandle child : children) {
            try {
                child.onExit().get(KILL_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            } catch (ExecutionException | TimeoutException e) {
                LOG.log(Level.WARNING, "A stopped child process did not exit in time");
            }
        }
    }

    private static Process start(List<String> command, Path workDir, File out, File err) throws ReadFailure {
        ProcessBuilder builder = new ProcessBuilder(command).directory(workDir.toFile())
                .redirectOutput(out).redirectError(err);
        builder.environment().put("OMP_THREAD_LIMIT", "1");
        try {
            Process process = builder.start();
            process.getOutputStream().close();
            return process;
        } catch (IOException e) {
            throw ReadFailure.unreadable("The program could not start: " + command.getFirst(), e);
        }
    }

    private static void await(Process process, Instant deadline) throws ReadFailure, InterruptedException {
        long remaining = Duration.between(Instant.now(), deadline).toMillis();
        if (remaining <= 0 || !process.waitFor(remaining, TimeUnit.MILLISECONDS)) {
            throw ReadFailure.timeout();
        }
    }

    private static String firstLine(Path err) throws IOException {
        String text = Files.readString(err, StandardCharsets.UTF_8).strip();
        String line = text.lines().findFirst().orElse("no message");
        return line.length() > MESSAGE_LENGTH ? line.substring(0, MESSAGE_LENGTH) : line;
    }
}

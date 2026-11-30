package ua.edu.chnu.awards.ocr.fixture;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A tiny program started as a child JVM by the runner tests: {@code echo text}, {@code sleep millis} or
 * {@code fail message}.
 */
public final class ChildProgramFixture {

    private ChildProgramFixture() {
    }

    /**
     * Builds the command that runs this program in a new JVM.
     *
     * @param action echo, sleep or fail
     * @param argument the argument
     * @return the command
     */
    public static List<String> command(String action, String argument) {
        String java = ProcessHandle.current().info().command().orElse("java");
        String classpath = System.getProperty("java.class.path");
        return List.of(java, "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-cp", classpath,
                ChildProgramFixture.class.getName(), action, argument);
    }

    /**
     * Entry point of the child JVM.
     *
     * @param args the action and its argument
     * @throws InterruptedException when a sleep is interrupted
     */
    public static void main(String[] args) throws InterruptedException {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        switch (args[0]) {
            case "echo" -> out.println(args[1]);
            case "sleep" -> Thread.sleep(Long.parseLong(args[1]));
            default -> {
                System.err.println(args[1]);
                System.exit(3);
            }
        }
    }
}

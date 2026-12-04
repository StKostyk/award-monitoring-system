package ua.edu.chnu.awards.ocr.fixture;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.utility.DockerImageName;

/**
 * Starts the engine image built from {@code ocr/Dockerfile} with the limits of the Compose service: non-root,
 * read-only root filesystem, {@code /tmp} as tmpfs, 1 CPU and 768 MB. With {@code -Docr.prebuilt=true} the image
 * named by {@code ocr.image} is taken as built beforehand, e.g. by an earlier CI step.
 */
public final class OcrContainerFixture {

    /** The engine port inside the container. */
    public static final int PORT = 8090;

    private static final long MEMORY = 768L * 1024 * 1024;
    private static final long ONE_CPU = 1_000_000_000L;

    private OcrContainerFixture() {
    }

    /**
     * Creates the container (not started).
     *
     * @return the container
     */
    public static GenericContainer<?> engine() {
        return engine(Map.of());
    }

    /**
     * Creates the container (not started) with extra environment variables, e.g. {@code OCR_PREPROCESS}.
     *
     * @param env the variables
     * @return the container
     */
    @SuppressWarnings("resource")
    public static GenericContainer<?> engine(Map<String, String> env) {
        String name = System.getProperty("ocr.image", "award-ocr:test");
        GenericContainer<?> container;
        if (Boolean.getBoolean("ocr.prebuilt")) {
            container = new GenericContainer<>(DockerImageName.parse(name));
        } else {
            Path context = Path.of(System.getProperty("ocr.context", "."));
            container = new GenericContainer<>(new ImageFromDockerfile(name, false)
                    .withFileFromPath("Dockerfile", context.resolve("Dockerfile"))
                    .withFileFromPath("pom.xml", context.resolve("pom.xml"))
                    .withFileFromPath("src/main", context.resolve("src/main")));
        }
        return container
                .withExposedPorts(PORT)
                .withEnv(env)
                .withTmpFs(Map.of("/tmp", "rw,size=256m"))
                .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig()
                        .withReadonlyRootfs(true).withNanoCPUs(ONE_CPU).withMemory(MEMORY).withMemorySwap(MEMORY))
                .waitingFor(Wait.forHttp("/health").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));
    }

    /**
     * Posts a file to {@code /v1/read}.
     *
     * @param container the running engine
     * @param contentType the declared type
     * @param body the file
     * @return the answer
     * @throws IOException when the connection fails
     * @throws InterruptedException when interrupted
     */
    public static HttpResponse<String> read(GenericContainer<?> container, String contentType, byte[] body)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri(container, "/v1/read"))
                .timeout(Duration.ofSeconds(90))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    /**
     * Builds the URI of a path on the running engine.
     *
     * @param container the engine
     * @param path the path
     * @return the URI
     */
    public static URI uri(GenericContainer<?> container, String path) {
        return URI.create("http://" + container.getHost() + ":" + container.getMappedPort(PORT) + path);
    }
}

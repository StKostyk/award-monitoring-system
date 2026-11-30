package ua.edu.chnu.awards.support;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * A stand-in for the OCR engine of ADR-025 on a free local port: {@code POST /v1/read} answers with the status and
 * body set by the test, {@code GET /health} with 200 while the engine is up.
 */
public final class FakeOcrEngineFixture implements AutoCloseable {

    /** A reading of one certificate page with confidence 0.86 in every line, so every field scores 0.8612. */
    public static final String READING = """
        {"source":"OCR","text":"Міністерство освіти і науки України\\nПОЧЕСНА ГРАМОТА\\nза сумлінну працю\\n\
        Наказ № 12 від 15.03.2024","confidence":0.8612,
         "millis":6400,"engine":{"name":"tesseract","version":"5.3.4","languages":"ukr+eng","languageData":"x"},
         "pages":[{"number":1,"width":3508,"height":2480,"confidence":0.8612,"text":"…","words":[]}]}
        """;

    private final HttpServer server;
    private final AtomicReference<Answer> answer = new AtomicReference<>(new Answer(200, READING));
    private final List<String> contentTypes = new CopyOnWriteArrayList<>();
    private final AtomicReference<Boolean> healthy = new AtomicReference<>(true);

    /**
     * Starts the fake engine.
     */
    public FakeOcrEngineFixture() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/v1/read", exchange -> {
            contentTypes.add(exchange.getRequestHeaders().getFirst("Content-Type"));
            exchange.getRequestBody().readAllBytes();
            Answer current = answer.get();
            send(exchange, current.status(), current.body());
        });
        server.createContext("/health", exchange -> send(exchange, healthy.get() ? 200 : 503, "{\"status\":\"UP\"}"));
        server.start();
    }

    /**
     * Sets the answer of the next reads.
     *
     * @param status the HTTP status
     * @param body   the JSON body
     */
    public void answer(int status, String body) {
        answer.set(new Answer(status, body));
    }

    /**
     * Sets whether the health check answers 200.
     *
     * @param up true for 200
     */
    public void healthy(boolean up) {
        healthy.set(up);
    }

    /**
     * Returns the content types of the reads so far.
     *
     * @return one entry per read
     */
    public List<String> reads() {
        return List.copyOf(contentTypes);
    }

    /**
     * Returns the base URL.
     *
     * @return the URL
     */
    public URI url() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private record Answer(int status, String body) {
    }
}

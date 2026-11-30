package ua.edu.chnu.awards.ocr;

import java.io.IOException;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

/**
 * {@code GET /health}: ready once the engine was probed, with the engine and the jobs admitted.
 */
public final class HealthHandler implements HttpHandler {

    /** The path the handler serves. */
    public static final String PATH = "/health";

    private static final int NOT_FOUND = 404;
    private static final int METHOD_NOT_ALLOWED = 405;

    private final EngineInfo engine;
    private final CertificateReader reader;

    /**
     * Creates the handler.
     *
     * @param engine the probed engine
     * @param reader the reader whose queue is reported
     */
    public HealthHandler(EngineInfo engine, CertificateReader reader) {
        this.engine = engine;
        this.reader = reader;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!PATH.equals(exchange.getRequestURI().getPath())) {
                HttpResponseUtils.send(exchange, NOT_FOUND,
                        JsonUtils.error(new ReadFailure(NOT_FOUND, "not-found", "No such endpoint")));
            } else if ("GET".equals(exchange.getRequestMethod())) {
                HttpResponseUtils.send(exchange, HttpResponseUtils.OK, "{\"status\":\"UP\",\"engine\":"
                        + JsonUtils.engine(engine) + ",\"jobs\":" + reader.admitted() + "}");
            } else {
                exchange.getResponseHeaders().set("Allow", "GET");
                HttpResponseUtils.send(exchange, METHOD_NOT_ALLOWED,
                        JsonUtils.error(new ReadFailure(METHOD_NOT_ALLOWED, "method", "Use GET")));
            }
        }
    }
}

package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;

/**
 * Sends JSON answers.
 */
public final class HttpResponseUtils {

    /** The HTTP status of a successful answer. */
    public static final int OK = 200;

    private HttpResponseUtils() {
    }

    /**
     * Sends a JSON body with a status.
     *
     * @param exchange the exchange
     * @param status the HTTP status
     * @param json the body
     * @return the status sent
     * @throws IOException when the client is gone
     */
    public static int send(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
        return status;
    }
}

package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

/**
 * {@code POST /v1/read}: the raw file as the body, its type in {@code Content-Type}.
 */
public final class ReadHandler implements HttpHandler {

    /** The path the handler serves. */
    public static final String PATH = "/v1/read";

    private static final Logger LOG = Logger.getLogger(ReadHandler.class.getName());
    private static final int NOT_FOUND = 404;
    private static final int METHOD_NOT_ALLOWED = 405;
    private static final int INTERNAL_ERROR = 500;
    private static final int DRAIN_FACTOR = 2;

    private final CertificateReader reader;
    private final long maxBytes;

    /**
     * Creates the handler.
     *
     * @param reader the reader
     * @param maxBytes the largest accepted body
     */
    public ReadHandler(CertificateReader reader, long maxBytes) {
        this.reader = reader;
        this.maxBytes = maxBytes;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        long started = System.nanoTime();
        int status = INTERNAL_ERROR;
        try (exchange) {
            if (!PATH.equals(exchange.getRequestURI().getPath())) {
                status = HttpResponseUtils.send(exchange, NOT_FOUND,
                        JsonUtils.error(new ReadFailure(NOT_FOUND, "not-found", "No such endpoint")));
            } else if ("POST".equals(exchange.getRequestMethod())) {
                status = answer(exchange);
            } else {
                exchange.getResponseHeaders().set("Allow", "POST");
                status = HttpResponseUtils.send(exchange, METHOD_NOT_ALLOWED,
                        JsonUtils.error(new ReadFailure(METHOD_NOT_ALLOWED, "method", "Use POST")));
            }
        } finally {
            Object[] details = {status, Duration.ofNanos(System.nanoTime() - started).toMillis()};
            LOG.log(Level.INFO, "read {0} in {1} ms", details);
        }
    }

    private int answer(HttpExchange exchange) throws IOException {
        ReadFailure failure;
        try {
            long declared = admittedLength(exchange);
            ReadResult result = reader.read(exchange.getRequestHeaders().getFirst("Content-Type"),
                    () -> readBody(exchange, declared));
            return HttpResponseUtils.send(exchange, HttpResponseUtils.OK, JsonUtils.result(result));
        } catch (ReadFailure refused) {
            failure = refused;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failure = new ReadFailure(ReadFailure.SERVICE_UNAVAILABLE, "stopping", "The engine stops");
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            LOG.log(Level.WARNING, "A job failed unexpectedly: {0}", e.getClass().getSimpleName());
            failure = new ReadFailure(INTERNAL_ERROR, "internal", "The engine failed on this input", e);
        }
        return HttpResponseUtils.send(exchange, failure.status(), JsonUtils.error(failure));
    }

    private long admittedLength(HttpExchange exchange) throws IOException, ReadFailure {
        String length = exchange.getRequestHeaders().getFirst("Content-Length");
        long declared = length == null ? -1 : parseLength(length);
        if (declared > drainCap()) {
            exchange.getResponseHeaders().set("Connection", "close");
            throw ReadFailure.tooLarge(maxBytes);
        }
        if (declared > maxBytes) {
            try (InputStream in = exchange.getRequestBody()) {
                in.transferTo(OutputStream.nullOutputStream());
            }
            throw ReadFailure.tooLarge(maxBytes);
        }
        return declared;
    }

    private byte[] readBody(HttpExchange exchange, long declared) throws IOException, ReadFailure {
        try (InputStream in = exchange.getRequestBody()) {
            byte[] body = declared >= 0
                    ? in.readNBytes((int) declared)
                    : in.readNBytes((int) Math.min(Integer.MAX_VALUE - 1, maxBytes + 1));
            if (body.length > maxBytes) {
                exchange.getResponseHeaders().set("Connection", "close");
                throw ReadFailure.tooLarge(maxBytes);
            }
            if (body.length == 0) {
                throw ReadFailure.unreadable("The body is empty");
            }
            return body;
        }
    }

    private long drainCap() {
        return maxBytes > Long.MAX_VALUE / DRAIN_FACTOR ? Long.MAX_VALUE : maxBytes * DRAIN_FACTOR;
    }

    private static long parseLength(String length) throws ReadFailure {
        try {
            return Long.parseLong(length.strip());
        } catch (NumberFormatException e) {
            throw ReadFailure.unreadable("The Content-Length is not a number", e);
        }
    }
}

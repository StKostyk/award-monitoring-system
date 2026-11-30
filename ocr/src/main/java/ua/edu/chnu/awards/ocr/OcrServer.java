package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpServer;

/**
 * The HTTP server of the engine: one virtual thread per request, so a full queue is still answered at once.
 */
public final class OcrServer implements AutoCloseable {

    private static final int BACKLOG = 32;

    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * Binds the server.
     *
     * @param port the port, 0 for any free one
     * @param reader the reader
     * @param engine the probed engine
     * @param maxBytes the largest accepted body
     * @throws IOException when the port cannot be bound
     */
    public OcrServer(int port, CertificateReader reader, EngineInfo engine, long maxBytes) throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), BACKLOG);
        server.createContext(ReadHandler.PATH, new ReadHandler(reader, maxBytes));
        server.createContext(HealthHandler.PATH, new HealthHandler(engine, reader));
        server.setExecutor(executor);
    }

    /**
     * Starts answering requests.
     *
     * @return the bound port
     */
    public int start() {
        server.start();
        return server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}

package ua.edu.chnu.awards.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A local TCP relay to one upstream address that can cut the line: while cut, the open connections are closed and
 * new ones are accepted and read without a byte reaching the upstream, so a call runs into its timeout and nothing it
 * sent arrives later. A test context that defines one as a bean reaches the object storage through it.
 */
public final class TcpRelay implements AutoCloseable {

    private static final int BUFFER = 8192;

    private final String upstreamHost;
    private final int upstreamPort;
    private final ServerSocket server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean cut = new AtomicBoolean();

    /**
     * Starts listening on a free local port.
     *
     * @param upstreamHost the host to relay to
     * @param upstreamPort the port to relay to
     */
    public TcpRelay(String upstreamHost, int upstreamPort) {
        this.upstreamHost = upstreamHost;
        this.upstreamPort = upstreamPort;
        try {
            server = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        threads.execute(this::accept);
    }

    /**
     * The local address to connect to instead of the upstream.
     *
     * @return {@code http://localhost:port}
     */
    public String url() {
        return "http://localhost:" + server.getLocalPort();
    }

    /** Closes every open connection and swallows the new ones until {@link #restore()}. */
    public void cut() {
        cut.set(true);
        closeOpen();
    }

    /** Closes the swallowing connections and relays new ones again. */
    public void restore() {
        cut.set(false);
        closeOpen();
    }

    @Override
    public void close() {
        closeQuietly(server);
        closeOpen();
        threads.shutdownNow();
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket client = server.accept();
                open.add(client);
                threads.execute(() -> serve(client));
            } catch (IOException exception) {
                return;
            }
        }
    }

    private void serve(Socket client) {
        if (cut.get()) {
            pump(client, OutputStream.nullOutputStream());
            return;
        }
        try {
            Socket target = new Socket(upstreamHost, upstreamPort);
            open.add(target);
            threads.execute(() -> relay(target, client));
            relay(client, target);
        } catch (IOException exception) {
            closeQuietly(client);
        }
    }

    private void relay(Socket from, Socket to) {
        try {
            pump(from, to.getOutputStream());
        } catch (IOException exception) {
            closeQuietly(from);
        } finally {
            closeQuietly(to);
        }
    }

    private void pump(Socket from, OutputStream to) {
        byte[] buffer = new byte[BUFFER];
        try (InputStream in = from.getInputStream()) {
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                to.write(buffer, 0, read);
                to.flush();
            }
        } catch (IOException exception) {
            closeQuietly(from);
        } finally {
            open.remove(from);
        }
    }

    private void closeOpen() {
        open.forEach(TcpRelay::closeQuietly);
        open.clear();
    }

    private static boolean closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
            return true;
        } catch (Exception exception) {
            return false;
        }
    }
}

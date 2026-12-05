package ua.edu.chnu.awards.ocr;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Starts the engine: probes Tesseract, then serves {@code /v1/read} and {@code /health}.
 */
public final class OcrApplication {

    private static final Logger LOG = Logger.getLogger(OcrApplication.class.getName());

    private OcrApplication() {
    }

    /**
     * Entry point.
     *
     * @param args unused
     * @throws IOException when the port cannot be bound
     * @throws InterruptedException when the probe is interrupted
     */
    @SuppressWarnings("PMD.CloseResource")
    public static void main(String[] args) throws IOException, InterruptedException {
        EngineLimits limits = EngineLimits.fromEnvironment(System.getenv());
        Path work = Path.of(System.getProperty("java.io.tmpdir"));
        CommandRunner runner = new ProcessCommandRunner();
        EngineInfo engine;
        KindRecognizer kinds;
        try {
            engine = new EngineProbe(runner, work, Path.of("/opt/ocr/versions.properties"))
                    .probe(limits.languages());
            kinds = KindRecognizer.fromClasspath(limits.kind());
            engine = engine.withKindModel(kinds.version());
        } catch (ReadFailure failure) {
            LOG.log(Level.SEVERE, "The engine is not usable: {0}", failure.getMessage());
            System.exit(1);
            return;
        }
        CertificateReader reader = new CertificateReader(limits, runner, engine, work, kinds);
        OcrServer server = new OcrServer(limits.port(), reader, engine, limits.maxBytes());
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        int port = server.start();
        Object[] details = {engine.version(), engine.languages(), port};
        LOG.log(Level.INFO, "OCR engine {0} ({1}) on port {2}", details);
    }
}

package ua.edu.chnu.awards.ocr;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/**
 * Reads one PNG, JPEG or WEBP image: preprocessing, the kind word from the straightened page and Tesseract.
 */
public final class ImageReader {

    private final TesseractReader tesseract;
    private final Preprocessor preprocessor;
    private final KindRecognizer kinds;

    /**
     * Creates a reader.
     *
     * @param tesseract the image reader
     * @param preprocessor straightens the page before reading
     * @param kinds recognises the kind word of the page
     */
    public ImageReader(TesseractReader tesseract, Preprocessor preprocessor, KindRecognizer kinds) {
        this.tesseract = tesseract;
        this.preprocessor = preprocessor;
        this.kinds = kinds;
    }

    /**
     * Reads an image.
     *
     * @param workDir the job directory
     * @param input the image file name inside the job directory
     * @param deadline when the job must stop
     * @return the page and the kind
     * @throws ReadFailure 422 when Tesseract cannot read the image, 504 at the deadline
     * @throws InterruptedException when the wait is interrupted
     */
    public PdfReader.Pages read(Path workDir, String input, Instant deadline)
            throws ReadFailure, InterruptedException {
        Preprocessor.Prepared prepared = preprocessor.prepare(workDir, input, deadline, kinds);
        OcrPage page = tesseract.read(workDir, prepared.image(), 1, 0, deadline).withFeatures(prepared.features());
        return new PdfReader.Pages(ReadResult.SOURCE_OCR, List.of(page), prepared.kind());
    }
}

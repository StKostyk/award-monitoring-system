# ADR-025: OCR Engine in Its Own Container

**Status**: Accepted  
**Date**: 2026-11-30  
**Author**: Stefan Kostyk  
**Stakeholders**: Award owners, faculty secretaries, GDPR officer, system administrators, Thesis Supervisor

---

## Context

Feature 3.2 reads the certificate an owner uploads (PNG, JPEG, WEBP or PDF, after ClamAV and content sniffing of
3.1) and proposes the title, issuer and date of the award (US-006). Certificates are mostly Ukrainian, some English;
many are phone photos with stamps, signatures and decorative frames. Reading them means decoding untrusted images and
PDFs with native libraries.

### Background
- The roadmap named Azure Cognitive Services, and the task list Kafka for the hand-off. Since then ADR-022 settled
  a modular monolith with extraction criteria, and the document events go through the Spring Modulith registry
  (ADR-006 addendum); a cloud OCR service would be a new processor of personal data outside the university.
- ADR-022 step 3 asks to evaluate document parsing against the extraction criteria when OCR returns. Criteria 1
  (different runtime, CPU-heavy) and 2 (parsing untrusted files must not affect award submission) both apply.
- The demo server (ADR-021) has a few GB of memory, shared with ClamAV, PostgreSQL, Redis, MinIO and the search
  engine.

### Assumptions
- One job at a time is enough: uploads are rare (a few per person a year) and an answer within about 20 s is
  acceptable for a form that polls (PRD 3.2 D7).
- Accuracy is measured on a synthetic set in the repository and on real certificates only in a private run whose
  results are kept as aggregates (PRD 3.2 D8).

---

## Decision

### Chosen Approach
- **Tesseract 5 self-hosted in its own container** `ocr`: Ubuntu 24.04 with Temurin 21 JRE, `tesseract-ocr`,
  `tesseract-ocr-ukr`, `tesseract-ocr-eng` and `poppler-utils`. The image is built in CI next to `app` and pulled
  by the demo server.
- **A plain Java 21 wrapper** (`ocr/`, a separate Maven project with no Spring) on `com.sun.net.httpserver`. It
  checks the input, runs `tesseract`, `pdfinfo`, `pdftotext` and `pdftoppm` as child processes in a job directory on
  `/tmp` and deletes it afterwards. All parsing of untrusted files happens inside the container.
- **Isolation**: non-root user (uid 1000), read-only root filesystem, `/tmp` as a 256 MB tmpfs, no capabilities,
  `no-new-privileges`, 1 CPU and 768 MB, only on the internal network `ocr-net` (`internal: true`) shared with
  `app`, no published port and no storage credentials. The backend sends the file bytes; the engine never reaches
  MinIO, the database or the internet.
- **The backend talks to an `OcrEngine` port** (3.2.2) with the adapter `HttpOcrEngine`; a second engine
  (PaddleOCR, a cloud service) would be another adapter. `DocumentProcessing` reads a queued document from an
  `@Async @TransactionalEventListener` recorded in the event registry, with the engine call outside any
  transaction; the actuator component `ocr` reports `DEGRADED` (ranked below `UP`) while the engine is unreachable,
  so the application stays `UP` and uploads keep working.

### Internal API (not in `openapi.yml`)

`POST /v1/read`: the raw file as the body, its type in `Content-Type` (`image/png`, `image/jpeg`, `image/webp`,
`application/pdf`). The leading bytes must match the declared type.

| Answer | When |
|--------|------|
| 200 | Read. Body below |
| 413 `too-large` | Body over 10 MB (`OCR_MAX_BYTES`), refused from `Content-Length` or while reading; a body declared up to twice the limit is read and discarded before it takes a queue place, so the client receives the answer; one declared larger, or one without a length found over the limit while reading, is refused with `Connection: close` |
| 415 `unsupported-type`, `type-mismatch` | Type not one of the four, content none of them, or content of another type |
| 422 `unreadable` | Image over 40 megapixels (`OCR_MAX_PIXELS`, read from the header before any decoding), a PDF page over 40 megapixels at 300 DPI, a truncated header, an empty body, a program that fails |
| 503 `busy` | One job runs and 8 wait (`OCR_QUEUE`); the next is refused at once |
| 504 `timeout` | The job ran over 25 s (`OCR_TIMEOUT_SECONDS`); the processes are killed with their descendants |

Any other path answers 404 `not-found`, another method 405 `method`. Errors are `{status, code, detail}`. A 200 answer:

```json
{
  "source": "OCR",
  "text": "ПОЧЕСНА ГРАМОТА\n…",
  "confidence": 0.8612,
  "millis": 6400,
  "engine": {"name": "tesseract", "version": "5.3.4", "languages": "ukr+eng",
             "languageData": "ukr 1:4.1.0-2, eng 1:4.1.0-2", "kindModel": "1ff204b0e525f199"},
  "kind": {"value": "диплом", "probability": 0.94, "page": 1,
           "box": {"left": 610, "top": 280, "width": 1900, "height": 310}},
  "pages": [{"number": 1, "width": 3508, "height": 2480, "confidence": 0.8612, "angle": -2.14,
             "grayRange": 0.6196, "text": "…",
             "words": [{"text": "ПОЧЕСНА", "confidence": 0.965,
                        "box": {"left": 812, "top": 402, "width": 690, "height": 120}}]}]
}
```

- `source` is `TEXT_LAYER` when a PDF carries at least 32 non-blank characters on its first two pages; the pages
  then have confidence 1 and no words. Otherwise the first two pages are rendered at 300 DPI and read (`OCR`).
- Word confidence is Tesseract's 0-100 scaled to 0-1; a page's confidence is the mean over its words weighted by
  their length; the document's is the mean over the pages. Pages are separated by a form feed in `text`.
- A raster page that preprocessing decoded carries `angle` (the applied deskew in degrees, 0 when the page was not
  rotated) and `grayRange` ((p99 − p1) / 255 before the contrast stretch); a text-layer page, or a page read as it
  came (preprocessing off, format not decoded, deadline), carries neither (3.4.1). No image data is returned.
- `kind` (3.4.10): the kind word recognised from the image of the first page by the shipped classifier (text bands
  found from the image, HOG features, multinomial logistic model, Platt calibration; ADR-026 addendum 3.4.10), with
  its calibrated `probability`, `page` and the `box` of the band. Absent for a text layer, a page read as it came
  (no preprocessing), a model that is off (`OCR_KIND=false`, file missing or refused) and an answer below the
  model's threshold. `engine.kindModel` is the first 16 hex digits of the SHA-256 of the model file, `off` without
  one; `/health` reports the same.
- The best-quality LSTM data (`tessdata_best` 4.1.0) was measured in 3.4.10 and not adopted: on the synthetic bench
  the median CER rose in every condition (scans 1.2 → 1.9 %, stamped scans 6.8 → 7.9 %) and two-page PDFs took
  11.2 s at p95 instead of 3.6 s; on the real set issuers and dates did not improve.

`GET /health`: 200 `{status: "UP", engine, jobs}` once the start-up probe found Tesseract and the configured
languages; without them the process exits and Compose restarts it.

### Rationale
- Tesseract inside the backend would put a native library that decodes hostile images into the process that
  serves every request: a crash or a memory blow-up would stop award submission (criterion 2).
- A cloud OCR adds a processor of personal data, a transfer assessment, a contract and a running cost, for a
  workload of a few documents a day.
- A plain `HttpServer` keeps the image small and the start under a second; the wrapper has four endpoints' worth of
  logic and no need for a framework.

---

## Consequences

### Positive Consequences
- A hostile or huge file can at worst stop the `ocr` container, which Compose restarts; the backend and award
  submission are unaffected.
- No new processor of personal data: the text is read on the university's own server (PRIVACY_IMPACT, 3.2.2).
- The limits are explicit and tested: size, pixels, pages, time and queue.

### Negative Consequences
- One more image to build, scan and pull (558 MB), and about 0.2 GB of memory more on the demo server at idle.
- Tesseract struggles with handwriting and heavy stamps; the form shows the confidence and asks the owner to check
  (3.2.3, 3.2.4).
- The gate runs a second Maven project, and its IT builds the image (cached after the first run).

### Neutral Consequences
- ADR-022 step 3 is done without a database of its own: the engine is stateless and keeps nothing after a job.

---

## Alternatives Considered

### Alternative 1: Tesseract inside the backend (Tess4J)
- **Pros**: no network hop, no second image.
- **Cons**: native decoding of untrusted files in the backend process; CPU spikes in the request JVM.
- **Why Rejected**: fails extraction criterion 2 of ADR-022.

### Alternative 2: Azure Cognitive Services (Read API) or another cloud OCR
- **Pros**: better accuracy on photos and handwriting.
- **Cons**: a new processor and transfer of personal data, a DPA, a running cost, an internet dependency.
- **Why Rejected**: disproportionate for the volume; the decision can be revisited behind the same port.

### Alternative 3: PaddleOCR in a Python container
- **Pros**: stronger on photos and curved text.
- **Cons**: larger image (about 1.5 GB) and memory, a Python runtime, weaker Ukrainian models out of the box.
- **Why Rejected**: kept as the fallback of a no-go at 3.2.1 (PRD 3.2 §11).

---

## Implementation Notes

- Code: `ocr/` (`CertificateReader`, `FormatSniffer`, `ImageHeaderUtils`, `JobGate`, `ProcessCommandRunner`,
  `TesseractReader`, `PdfReader`, `EngineProbe`, `OcrServer`); `ocr/Dockerfile` (multi-stage; package versions in
  `/opt/ocr/versions.properties`).
- Settings: `OCR_PORT` (8090), `OCR_MAX_BYTES`, `OCR_MAX_PIXELS`, `OCR_MAX_PAGES` (2), `OCR_QUEUE`,
  `OCR_TIMEOUT_SECONDS`, `OCR_PREPROCESS` and `OCR_KIND` (both on by default); `EngineLimits` reads them.
- Compose: service `ocr` and network `ocr-net` in `docker-compose.yaml`; `docker-compose.prod.yml` keeps `app` on
  `ocr-net` and sets `OCR_IMAGE`.
- Tests: unit tests with a scripted command runner; `OcrEngineIT` against the built image with the Compose limits;
  `ComposeConfigTest` checks the isolation keys of both Compose files. `.\tools\gate.ps1` runs the `ocr` project
  when `ocr/` changed.
- Benchmark: `.\tools\ocr-bench.ps1` (synthetic set of 96 certificates from 12 templates in four conditions, the
  fourth, scans skewed by 5, 10 or 15°, since 3.3.1; OFL fonts under `ocr/src/test/resources/fonts`), result in
  PRD 3.2 §10; `-Preprocess Compare` reads the set without and with `OCR_PREPROCESS`, result in PRD 3.3 §10.
  The labelled set of the recognition models (PRD 3.4, story 3.4.2) is a separate, larger generator:
  `.\tools\ml-dataset.ps1 -Synthetic` (45 templates, 69 issuers, seven conditions, several engines in parallel,
  resumable) and `-Private` for real certificates, whose readings and rows stay in the private directory.
- Page modes: Tesseract's automatic layout (psm 3) first. An image of unknown resolution on which it finds no text
  is read again as one block (psm 6), then as sparse text (psm 11), within the same job deadline; rendered PDF
  pages carry `--dpi 300` and are read once (PRD 3.2 D10, story 3.2.6).
- Preprocessing (Feature 3.3.1, PRD 3.3 D1; switch `OCR_PREPROCESS`): before Tesseract reads a PNG, JPEG or
  rendered PDF page, `Preprocessor` stretches the 1st to 99th gray percentile to the full range (`ContrastStretch`)
  and finds the skew from the projection profile of a copy downscaled to 1000 px, in 0.5° steps up to 15°
  (`Deskew`); a skew above 0.5° is rotated out. The result is an uncompressed TIFF in the job directory that keeps
  the resolution the source declared; rendered pages are read as PGM (`PgmUtils`). Pages over 25 megapixels or
  64 MB decoded, WEBP, a text layer, a passed deadline or any failure read the page as it came, logged without a
  file name. Pure Java (`java.desktop`), no new package in the image. On by default after the 3.3.1 bench
  (stamped scans 7.8 % → 6.8 % median CER, scans skewed 5-15° 29.4 % → 1.2 %, no condition worse; PRD 3.3 §10).
- Kind word (story 3.4.10; switch `OCR_KIND`): on the straightened first page, before Tesseract runs, `TextBands`
  finds the lines of the largest lettering in the upper 70 % from the image alone (adaptive threshold on a copy
  downscaled to 1000 px, connected components of letter size chained into lines), so a decorative heading that the
  layout analysis drops as a picture is still a candidate; `KindFeatures` describes the three tallest (HOG on a
  32 × 128 canvas plus aspect, height and position) and `KindModel` evaluates `kind/kind-model.json`
  (`KindRecognizer`, `JsonReader`; no ML runtime). Bands and features take 7 ms per page at the median and
  19 ms at p95 on the real certificates; the scoring is about 54 000 multiplications. A refused or missing file logs once and the
  engine answers without kinds.

---

## Compliance & Quality

### Security Implications
- Threats and mitigations are in THREAT_MODEL.md (OCR engine). The engine logs the status and duration of each
  job only, never a file name or text.

### Performance Impact
- One CPU per job; the benchmark records p50/p95 per document and for two-page PDFs. Preprocessing adds about
  0.25 s per rendered page (two-page PDFs p95 3.6 s → 4.1 s).

### Maintainability
- The same Checkstyle, PMD and SpotBugs rules and the 85 % coverage threshold as the backend.

---

## Related Documents

- **Other ADRs**: [ADR-006 Message Queue](./ADR-006-Message-Queue.md) (addendum: event registry),
  [ADR-017 Containerization](./ADR-017-Containerization.md), [ADR-021 Deployment Target](./ADR-021-Deployment-Target.md),
  [ADR-022 Modular Monolith](./ADR-022-Modular-Monolith-Multi-Tenancy.md) (step 3)
- **Feature**: [PRD 3.2 OCR and intelligent parsing](../../features/epic-03/feature-3.2-ocr-parsing.md)

---

## Revision History

| **Date** | **Author** | **Changes** | **Reason** |
|----------|------------|-------------|------------|
| 2026-11-30 | Stefan Kostyk | Initial version | Story 3.2.1 (SCRUM-205) |
| 2026-11-30 | Stefan Kostyk | Second pass for images read as empty | Story 3.2.6 (SCRUM-210) |
| 2026-12-04 | Stefan Kostyk | Kind word from the image in the answer; best-quality language data measured, not adopted | Story 3.4.10 (SCRUM-229) |
| 2026-12-05 | Stefan Kostyk | Other answers (404, 405) and the settings listed | Documentation sync after Epic 3 |

---

**Document Status**: Approved  
**Next Review Date**: After the production check of real certificates, or a no-go at 3.2.1  
**ADR Category**: Architecture

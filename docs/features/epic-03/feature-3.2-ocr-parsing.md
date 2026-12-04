# Feature 3.2: OCR and intelligent parsing

> **Epic**: 3 Document Processing & Parsing (SCRUM-34) · **Tracker**: `docs/epics/EPIC-03-DOCUMENT-PROCESSING-STATUS.md`
> **Sprint**: 12 to 13 (2026-11-30 to 2026-12-13) · **Points**: 23
> **Status**: Done 2026-11-30 (AC-3.5 no-go recorded, carried into Feature 3.3; go 2026-12-01 after 3.3.2)
> **Author**: Stefan Kostyk
> **Governing docs**: roadmap § Feature 3.2, US-006 (accuracy target, < 30 s, fallback to manual entry, "learns
> from corrections"), ADR-022 (extraction criteria 1 and 2, step 3), ADR-006 addendum 2026-10-09 (event
> publication registry), ADR-017 (containers), ADR-021 (Compose on the demo server), `DATA_DICTIONARY.md` §2.3
> `documents` (`parsed_metadata`, `confidence_score`, `processing_status`, threshold 0.7), V006,
> `state-machine-document.puml`, `THREAT_MODEL.md` §2.2.5, `PRIVACY_IMPACT.md`, Feature 3.1 (upload, ClamAV,
> content sniffing, upload step), Feature 2.1 (category suggestions from title and organisation),
> `openapi.yml` `Document`, `/awards/{id}/documents`, `/documents/{id}`; the engine choice of 2026-11-30 (§7 D1)

## 1. Problem and personas

Anastasia (faculty member) photographs or scans a certificate in the upload step of a new award and then types the
same title, issuer and date into the form. US-003 targets under 5 minutes on a phone; the typing is most of it, and
long Ukrainian issuer names are where typos come from. Alina (faculty secretary) later corrects those typos during
review.

The system reads the certificate in its own container, suggests the title, issuer, date and the "за …" clause in
the draft form with a confidence per field, highlights what needs a second look, and remembers the issuer names
people correct. Nothing leaves the university's infrastructure; when reading fails or is unsure, the form stays a
plain form.

## 2. Scope

**In**
- An OCR engine container (Tesseract 5, `ukr+eng`, poppler) behind an internal HTTP API, no route out, own limits.
- Processing of `CERTIFICATE` and `DIPLOMA` uploads after the commit, at least once, `PENDING → PROCESSING →
  COMPLETED | MANUAL_REVIEW | FAILED`; other types and older uploads `SKIPPED`.
- Rule-based extraction of `title_uk`, `description_uk` (the "за …" clause), `awarding_organization`, `award_date`
  with a confidence per field and per document.
- Suggestions in the draft form: empty fields filled, a confidence mark per filled field, low ones highlighted.
- Corrections at submission recorded per field; issuer aliases learned from them.
- A synthetic benchmark in the repository (text accuracy and time in 3.2.1, field accuracy in 3.2.3) and a private
  run on real certificates kept outside the repository, recorded as aggregates only.

**Out**
- Confidence in the review queue, bulk approval of high-confidence awards, reviewer feedback, the recipient-name
  check: Feature 3.3.
- A cloud OCR adapter, PaddleOCR: only if the benchmark fails (§11 risk 1), as a new story behind the same port.
- Handwriting, tables, more than the first two pages of a PDF, documents attached during resubmission (Epic 4).
- Model training of any kind; "learns" means issuer aliases (§7 D5).

## 3. Stories

| # | Story | Pts | Parallel | Depends on |
|---|-------|-----|----------|------------|
| 3.2.1 | OCR engine container and the synthetic benchmark | 5 | no | - |
| 3.2.2 | Document processing after upload | 5 | no | 3.2.1 |
| 3.2.3 | Field extraction with confidence | 5 | no | 3.2.2 |
| 3.2.4 | Suggestions in the award form | 5 | no | 3.2.3 |
| 3.2.5 | Corrections and learned issuer aliases | 3 | no | 3.2.4 |
| 3.2.6 | Stamped skewed scans read as empty text (fix from the manual run) | 2 | no | 3.2.1 |
| 3.2.7 | Issuer alias votes keyed on the recognised text (fix from the validation) | 2 | no | 3.2.5 |

Order 3.2.1 → 3.2.5. 3.2.1 ends with a go/no-go (AC-1.5): on no-go the feature stops after 3.2.1 and the
preprocessing or the second engine is planned before 3.2.2.

## 4. Acceptance criteria

### 3.2.1 OCR engine container and the synthetic benchmark (SCRUM-205)

- **AC-1.1** (Engine reads an image) Given the `ocr` container, when an internal client posts a PNG, JPEG or WEBP
  certificate to `POST /v1/read`, then it answers 200 with the recognised text, the words with their confidence
  (0-1) and boxes per page, `source` `OCR`, the engine and language versions and the time taken.
- **AC-1.2** (PDF) Given a PDF with a text layer, when it is posted, then the text comes from the layer with
  `source` `TEXT_LAYER` and confidence 1; given a scanned PDF, then the first two pages are rendered at 300 DPI and
  read with `source` `OCR`.
- **AC-1.3** (Limits) Given an input over 10 MB, over 40 megapixels per page, not one of the four formats or not
  readable, when it is posted, then the engine answers 413, 422 or 415 within 2 s and stays up; a job over 25 s is
  stopped with 504; one job runs at a time, up to 8 wait, the ninth gets 503.
- **AC-1.4** (Isolation) Given the Compose stack, then `ocr` runs as a non-root user with a read-only root
  filesystem, `/tmp` as tmpfs, 1 CPU and 768 MB, only on the internal network `ocr-net` shared with `app`
  (`internal: true`), with no published port and no storage credentials; `GET /health` reports ready.
- **AC-1.5** (Benchmark go/no-go) Given the synthetic set (at least 60 certificates from at least 12 templates in
  three conditions: scan, skewed scan with a stamp and noise, phone-like photo), when `tools/ocr-bench.ps1` runs, then
  it writes the character error rate per condition and the p50/p95 time per document to `build/ocr-bench.md`; go
  when the median CER is ≤ 5 % on scans, ≤ 12 % on photos and p95 ≤ 20 s for two pages on one CPU.

### 3.2.2 Document processing after upload (SCRUM-206)

- **AC-2.1** (Queued after commit) Given `app.ocr.enabled` true, when an owner uploads a `CERTIFICATE` or `DIPLOMA`,
  then the document is stored with `processing_status` `PENDING`, the upload answers as before without waiting, and
  a recorded event starts processing after the commit; a rolled-back upload starts nothing.
- **AC-2.2** (Status path) Given a queued document, when processing runs, then the status becomes `PROCESSING`, the
  backend reads the object and posts it to the engine, and on an answer the status becomes `COMPLETED` or
  `MANUAL_REVIEW` (AC-3.4) with `processed_at`, `confidence_score` and `parsed_metadata`; the first attempt starts
  within 2 s of the commit and a two-page certificate is done in under 30 s on the demo server.
- **AC-2.3** (Skipped) Given a `SUPPORTING_DOCUMENT` or `PHOTO`, or `app.ocr.enabled` false, when it is uploaded,
  then its status is `SKIPPED` and no event is recorded; V056 sets every earlier document to `SKIPPED`.
- **AC-2.4** (Engine down) Given the engine unreachable, answering 503 or 504, when processing runs, then the event
  stays in the registry and is retried at `APP_EVENTS_RETRY_INTERVAL`; after `app.ocr.max-attempts` (3) attempts
  the status becomes `FAILED` and the event completes; a 413, 415 or 422 answer sets `FAILED` at once.
- **AC-2.5** (At least once) Given a document already `COMPLETED`, `MANUAL_REVIEW` or `FAILED`, when the same
  event is delivered again, then nothing changes; given one left `PROCESSING` by a restart, then the retry
  processes it again and stores one result.
- **AC-2.6** (Gone before processing) Given a document deleted, or erased with its award or account, before its
  event runs, when the event runs, then it completes without a call to the engine and without an error.
- **AC-2.7** (Status in the API) Given a reader of the award, when it lists `GET /awards/{id}/documents` or reads
  `GET /documents/{id}/extraction`, then each document shows `processing.status` and `processing.processedAt`; the
  extraction answers 200 with `status` and no fields while `PENDING` or `PROCESSING`, 404 for a non-reader or an
  unknown id.
- **AC-2.8** (Personal data) Given processed documents, when the owner downloads `GET /users/me/export`, then each
  document carries its status, extracted fields and recognised text (format 1.10); the text is never in another API
  answer and is erased with the document.
- **AC-2.9** (Health) Given the engine down, when `/actuator/health` is read, then the `ocr` component is `DEGRADED`
  (a status ranked below `UP`; a `DOWN` component would take the application down) and the application stays `UP`
  (uploads keep working).

### 3.2.3 Field extraction with confidence (SCRUM-207)

- **AC-3.1** (Fields) Given the recognised text, when extraction runs, then `parsed_metadata.fields` holds
  `titleUk` (the document kind as printed, e.g. «Почесна грамота»; without the issuing body since 3.4.9),
  `descriptionUk` (the "за …" clause, ≤ 4000 characters), `awardingOrganization` and `awardDate`, each
  `{value, confidence}` or absent when not found.
- **AC-3.2** (Dates) Given dates as `15.03.2024`, `15 березня 2024 р.` or `«15» березня 2024 року`, when extracted,
  then the date next to «наказ № … від» wins over one in the signature block and that over any other; a date after
  today (Kyiv) or before 1991 is not suggested.
- **AC-3.3** (Issuer) Given an issuer line or a signer's office, when it matches a unit of the university, a known
  body of `ocr/issuers.txt` or a learned alias (AC-5.3) with similarity ≥ 0.85 after NFC normalisation, then the
  canonical name is suggested; otherwise the line as read, with a lower confidence.
- **AC-3.4** (Confidence) Given extracted fields, then a field's confidence is the mean word confidence of its words
  times the certainty of its rule (anchored 1.0, positional 0.8, fallback 0.6); the document's `confidence_score` is
  the lowest of `titleUk`, `awardingOrganization` and `awardDate` (0 when one is missing); below 0.7 the status is
  `MANUAL_REVIEW`, otherwise `COMPLETED`.
- **AC-3.5** (Field accuracy) Given the synthetic set, when `tools/ocr-bench.ps1 -Fields` runs, then a document's
  accuracy is the mean of 1 − normalised edit distance over `titleUk`, `awardingOrganization` and `awardDate`
  (missing = 0) and at least 70 % of documents reach 0.9; the share per condition and the exact-match rate per field
  are reported. The private run on real certificates reports the same aggregates only.

  Result 2026-11-30 (3.2.3): **NO-GO**, 64 % of the synthetic documents reach 0.9 (scan 75 %, stamped 42 %, photo
  75 %; exact match title 78 %, issuer 85 %, date 82 %); real set 0 of 6. The rules ship as measured. Two causes:
  Tesseract reads the script-font titles of 3 of 12 templates as Latin noise, and stamps cut the order line. The
  accuracy work moves to 3.2.5 (learned aliases, a Latin→Cyrillic look-alike fold for kind lines, analysis of the
  real set).

  Rescore 2026-11-30 (3.2.5, same readings): unchanged, 64 %. The look-alike fold (`CertificateKindUtils`) catches
  kind lines with Latin letters mixed in, but the script-font misses are not letter-for-letter look-alikes
  (`Pekmopa`, `Hodika`, `Dut agm`), so it moves no bench document. Learned aliases (AC-5.3) act on real use, not on
  the synthetic set, which has no corrections. AC-3.5 stays NO-GO; better titles need a script-font model or a
  wider kind search, left for Feature 3.3 planning.

  Rerun 2026-11-30 (3.2.6, second pass for pages without words): 64 % (scan 75 %, stamped 42 %, photo 75 %; exact
  match title 78 %, issuer 86 %, date 82 %), no document unread, stamped p95 2.0 s. The second pass gives text where
  the page was empty, but the stamped title and year stay unreadable without preprocessing; AC-3.5 stays NO-GO.

  Rerun 2026-12-01 (Feature 3.3: 3.3.1 preprocessing on, 3.3.2 kind words and stamp lines; 96 documents with the
  skewed condition): **GO**, 76 % (scan 75 %, stamped 54 %, photo 83 %, skewed 5/10/15° 92 %; exact match title
  88 %, issuer 96 %, date 86 %). The same readings scored by the 3.3.1 extractor give 71 % (title 83 %, issuer
  94 %), so preprocessing brings the share over the limit and the guessed kind words add 5 points.

Rules settled in 3.2.3 (truth of the real samples, 2026-11-30):

- The issuer list is the classpath resource `backend/src/main/resources/ocr/issuers.txt`, one body per line as
  `nominative | genitive`; the university's units come from the organisation tree (nominative only).
- `titleUk` is the document kind in sentence case with the words printed around it («Почесна грамота»,
  «Сертифікат учасника», «Diploma of participation»), without the issuer (changed in 3.4.9: the labelled real set
  names the award by its kind; the issuer has its own field). With no kind line, an upper-case line stands for the
  title only when it is not an award verb, the country, a known issuer, a line starting with a preposition or mostly
  misread marks; otherwise no title is suggested.
- An issuing unit above its parent body in the genitive («Управління … / Чернівецької міської ради») is the issuer,
  with the parent's genitive as listed; a header of mostly misread marks gives no issuer (3.4.9).
- An English certificate keeps the keys `titleUk` and `descriptionUk` with English values (no translation).
- A date range gives its last day; a year alone gives no date. The signature block is the last three lines.
- Handwritten parts are not read by Tesseract: descriptions written by hand come out partial and such documents
  end in `MANUAL_REVIEW`.
- A field's confidence uses the mean word confidence per line, computed from the engine's words while reading
  the answer; the words themselves are never stored.

### 3.2.4 Suggestions in the award form (SCRUM-208)

- **AC-4.1** (Filled after the upload step) Given the upload step saved a draft with a certificate, when the edit
  form opens, then it shows «Розпізнаємо документ…» and polls the extraction every 3 s for up to 90 s; on `COMPLETED`
  or `MANUAL_REVIEW` it fills the empty fields among title (uk), description (uk), awarding organisation and date,
  never a field with a value, and the category suggestions of Feature 2.1 follow from the filled title.
- **AC-4.2** (Confidence marks) Given filled fields, then each carries «Розпізнано» with its confidence as a
  percentage; a field below 0.7 is highlighted «Перевірте» with the warning colour, and a summary line names how
  many fields were filled and how many need a check; editing a field removes its mark.
- **AC-4.3** (Failure) Given `FAILED`, `SKIPPED`, nothing found or 90 s without a result, when polling ends, then the
  form says «Не вдалося розпізнати документ. Заповніть поля вручну.» once and stays a plain form; a result that
  arrives later is not applied in that visit.
- **AC-4.4** (Once per extraction) Given the draft was saved after the extraction completed, when the form opens
  again, then nothing is filled (a field cleared on purpose stays empty); a certificate added later in the
  documents section starts the same polling for that document.
- **AC-4.5** (Accessible) Given a screen reader, when fields are filled, then one polite announcement names the
  count; the marks are text, not colour only; 360 px, both schemes and both languages pass axe.

### 3.2.5 Corrections and learned issuer aliases (SCRUM-209)

- **AC-5.1** (Outcome at submission) Given a draft with a processed certificate, when the owner submits it, then
  `parsed_metadata.outcome` records per suggested field `ACCEPTED` (submitted value equals the suggestion after NFC
  and whitespace normalisation), `CORRECTED` or `CLEARED`, once per document.
- **AC-5.2** (Votes) Given a `CORRECTED` awarding organisation, then a row in `ocr_alias_votes` links the
  normalised recognised text to the submitted value for that owner; one vote per owner and recognised text, the
  latest wins.
- **AC-5.3** (Alias applied) Given votes, when a later certificate yields the same recognised text, then a value
  applies only once at least two owners voted for it (3.4.7): the owner's own vote then applies as voted, and
  another owner's value applies when it names a
  known issuer; an owner whose own vote has no second owner keeps the reading as read (listed body or university unit, suggested by its canonical name); the suggestion then has rule
  certainty 1.0. Free text voted by others never reaches a third owner (security review of 3.2.5).
- **AC-5.4** (Personal data) Given an owner with votes, then the export lists them and erasure of the account
  deletes them; titles, dates and names are never voted on.

### 3.2.6 Stamped skewed scans read as empty text (SCRUM-210)

Found by the manual run of 2026-11-30 (step 4): on `stamped-scan.jpg` Tesseract estimates the resolution as 612 dpi
and its automatic layout (psm 3) finds no text block ("Empty page"), so the engine answered an empty text.

- **AC-6.1** (Second pass) Given an image of unknown resolution on which the first pass finds neither words nor
  text, then the engine reads it again as one uniform block (psm 6) and, if that is empty too, as sparse text
  (psm 11), within the same 25 s deadline; a pass with any text ends the passes, a rendered PDF page (`--dpi 300`)
  is read once, and the answer keeps the source `OCR`.
- **AC-6.2** (Stamped sample) Given `stamped-scan.jpg`, then the document gets the issuer and the description
  (2026-11-30: «Чернівецька обласна державна адміністрація», the full thanks line); the title and the date are not
  readable in any page mode (script-font «ДИПЛОМ» read as «ФИТЛОМ», the stamp cuts the year), so the document
  stays `MANUAL_REVIEW` and better reads of such scans need deskew and denoising (Feature 3.3).
- **AC-6.3** (Bench) `tools/ocr-bench.ps1 -Fields` is rerun and AC-3.5 records the result.

### 3.2.7 Issuer alias votes keyed on the recognised text (SCRUM-211)

Found by the validation of 2026-11-30 (scenario review): the stored issuer suggestion is the alias value once an
alias applied, the submission compares every read certificate with the one issuer of the award, and the vote value
is stored as typed.

- **AC-7.1** (Vote keyed on the recognised text) Given a suggestion that came from a learned alias, when the owner
  corrects it and submits, then the vote is stored under the recognised text, not under the alias value, so the
  next reading of the same text suggests the latest correction (AC-5.2).
- **AC-7.2** (One certificate votes) Given two read certificates on one draft, when it is submitted, then only the
  first uploaded certificate with an issuer suggestion can vote; the others get an outcome without a vote.
- **AC-7.3** (Normalised vote value) Given two owners who submit the same issuer, one as NFC and one as NFD or with
  doubled spaces, then both votes hold the same value and the alias is shared after the second vote (AC-5.3).
- **AC-7.4** (Existing rows) Vote values already stored are normalised by a new migration.

## 5. Edge cases

| Case | Expected | AC |
|------|----------|----|
| Upload rolled back after the object was stored (3.1 rule) | no event, no processing | 2.1 |
| Document deleted while `PROCESSING` | result discarded, no error; form stops polling on 404 | 2.6, 4.3 |
| Award submitted before processing ends | processing still completes; the form is gone, nothing filled | 2.2 |
| Two certificates on one draft | each processed; the form fills from the first result, the second fills only fields still empty | 4.1, 4.4 |
| Backend restarted mid-call | event republished; one stored result | 2.5 |
| Engine queue full | 503, retried like a down engine | 1.3, 2.4 |
| Decompression bomb or 200-page PDF | 422 or only two pages, engine stays up | 1.3 |
| NFD input from a macOS file name or text layer | normalised to NFC before matching | 3.3, 5.1 |
| Date in the future or a year like 2204 from OCR noise | not suggested | 3.2 |
| Reader of the award but not the owner (reviewer) | sees status and fields, never the text | 2.7, 2.8 |
| `app.ocr.enabled` false on a server without the container | every upload `SKIPPED`, form never polls | 2.3 |
| One owner votes a wrong alias | applies to no one until a second owner agrees (3.4.7) | 5.3 |

## 6. Dependencies

**Tables**: `documents` (V006: `parsed_metadata`, `confidence_score`, `processing_status`, `processed_at`);
V056 (3.2.2) and V057 (3.2.5) in §8.2; `event_publication` (V036).

**Endpoints**: `POST /awards/{id}/documents`, `GET /awards/{id}/documents` (3.1, `Document` gains `processing`);
new `GET /documents/{id}/extraction`; `GET /users/me/export` (format 1.10); `/award-categories/suggestions` (2.1,
unchanged).

**Services**: `DocumentUpload` (status and event), new `DocumentProcessing` listener, `OcrEngine` port with
`HttpOcrEngine`, `FieldExtractor`, `IssuerMatcher` (reuses `OrganizationMatcher`), `CorrectionRecorder`;
`PersonalDataAssembler`, `DocumentErasure`.

**Frontend**: `award-form` (polling, fill, marks), `award-documents` (status chip), `awards.service`, i18n uk/en.

**External**: new image `ocr` (Ubuntu 24.04, `tesseract-ocr`, `tesseract-ocr-ukr`, `tesseract-ocr-eng`,
`poppler-utils`, Temurin 21 JRE), built in CI next to `app` and pulled by the demo server; OFL fonts with Cyrillic
for the synthetic set (Noto Sans in the repository, Noto Serif and one script face added under `ocr/src/test`).

## 7. Technical decisions

Inherited: events through the registry, at least once, retry at `APP_EVENTS_RETRY_*` (ADR-006 addendum); the
engine is the first workload outside the application (ADR-022 criteria 1 and 2); containers and Compose (ADR-017,
ADR-021); files reach the engine only after ClamAV and content sniffing (3.1).

Proposed deviations:
- **D1** Engine: Tesseract 5 self-hosted in its own container, chosen over Tesseract inside the backend (a native
  crash on a hostile image would stop the backend) and a cloud OCR (a new processor of personal data, a transfer
  assessment and a running cost). Replaces "Azure Cognitive Services" in the roadmap and BUSINESS_REQUIREMENTS and
  "Kafka" in the roadmap task list. New ADR-025, ADR-022 addendum (step 3 done without a database of its own). The
  backend uses an `OcrEngine` port, so a second engine is an adapter.
- **D2** The wrapper is a plain Java 21 `HttpServer` (no Spring) in a separate Maven project `ocr/`; the gate runs
  its tests and static checks. All parsing of untrusted files (poppler, Leptonica) happens inside the container.
- **D3** New status `SKIPPED` for documents that are not read (V056), and the existing documents move to it, so
  `PENDING` means "will be read".
- **D4** Threshold 0.7 from the dictionary; the 80 % of `state-machine-document.puml` goes (open since 3.1 §7 note 7).
- **D5** "The system learns from my corrections" (US-006) is met by issuer aliases learned from corrections at
  submission, with a two-owner rule against a single wrong vote; no model is trained.
- **D6** `parsed_metadata` gets a new shape (§8.3) instead of the `extracted_*` example of the dictionary.
- **D7** The form polls; no push channel exists for drafts, and a result usually arrives in under 20 s.
- **D8** Accuracy in the repository is measured on a synthetic set only (US-006 "test document set"); real
  certificates are tested in a private run outside the repository and in production, recorded as aggregates.
- **D9** The recognised text is stored (≤ 20 000 characters) for the reviewer features of 3.3 and the export;
  it is personal data of the owner, in the export, erased with the document and in no other API answer.
- **D10** An image read as empty is read again as one block, then as sparse text (3.2.6). The cause is the
  resolution estimate, so rendered PDF pages (known 300 dpi) are not retried and a blank back page costs no extra
  passes. The block pass keeps the reading order the positional field rules need; sparse text splits lines
  («адмі» / «ністрація») and is the last resort. A fixed `--dpi 300` for images also reads the stamped sample, but
  would change every first pass and the bench baseline for one failure mode.

## 8. Contract

### 8.1 OpenAPI changes

Written in this PRD's PR, `x-status: planned`:
- `Document` (3.2.2): `processing: DocumentProcessing {status: DocumentProcessingStatus, processedAt: date-time
  nullable}`, required; `DocumentProcessingStatus` enum `[PENDING, PROCESSING, COMPLETED, MANUAL_REVIEW, FAILED,
  SKIPPED, VERIFIED]` (`VERIFIED` set by Feature 3.3).
- `GET /documents/{id}/extraction` (3.2.2, fields from 3.2.3): 200 `DocumentExtraction {documentId, status,
  processedAt, confidence (0-1, nullable), source (OCR|TEXT_LAYER, nullable), fields: ExtractedFields}`;
  `ExtractedFields {titleUk, descriptionUk, awardingOrganization, awardDate}`, each an optional
  `ExtractedField {value: string, confidence: number, needsReview: boolean}` (`awardDate` value `format: date`);
  401; 404 `not-found` for a non-reader or unknown id.
- `GET /users/me/export` (3.2.2, 3.2.5): `documents[].processing_status`, `parsed_metadata`, and
  `ocr_alias_votes` `{field, recognised, value, created_at}`; format 1.10.
- Internal engine API, documented in ADR-025, not in `openapi.yml`: `POST /v1/read` (raw body, `Content-Type`),
  `GET /health`.

### 8.2 Migrations

- **V056__document_processing_skipped.sql** (3.2.2): `ck_documents_status` replaced with the seven values incl.
  `SKIPPED`; `UPDATE documents SET processing_status = 'SKIPPED' WHERE processing_status = 'PENDING'`.
- **V057__ocr_alias_votes.sql** (3.2.5): `ocr_alias_votes (vote_id BIGSERIAL PK, field VARCHAR(30) NOT NULL CK
  'AWARDING_ORGANIZATION', recognised VARCHAR(500) NOT NULL, value VARCHAR(255) NOT NULL, user_id BIGINT NOT NULL
  FK→users ON DELETE CASCADE, created_at TIMESTAMPTZ NOT NULL DEFAULT now())`, `UNIQUE (field, recognised,
  user_id)`, index `(field, recognised)`.

### 8.3 `parsed_metadata`

```json
{
  "engine": {"name": "tesseract", "version": "5.3.4", "languages": "ukr+eng"},
  "source": "OCR",
  "attempts": 1,
  "pages": 1,
  "millis": 6400,
  "text": "ПОЧЕСНА ГРАМОТА …",
  "fields": {
    "titleUk": {"value": "Почесна грамота", "confidence": 0.86},
    "awardingOrganization": {"value": "Міністерство освіти і науки України", "confidence": 0.91,
                             "recognised": "Міносвіти"},
    "awardDate": {"value": "2024-03-15", "confidence": 0.78}
  },
  "outcome": {"titleUk": "ACCEPTED", "awardingOrganization": "CORRECTED", "awardDate": "ACCEPTED"}
}
```

## 9. Test plan

| AC | Unit | IT | FT | E2E |
|----|------|----|----|-----|
| 1.1-1.3 | wrapper handlers, limits, queue (`ocr/`) | real image via Testcontainers: PNG, scanned and text PDF, bomb | - | - |
| 1.4 | - | Compose config check (`internal`, user, read-only) | - | - |
| 1.5, 3.5 | CER and field-accuracy metrics | `tools/ocr-bench.ps1` (outside the gate, result in §10) | - | - |
| 2.1-2.6 | `DocumentProcessing` transitions, attempts | registry delivery, retry, restart, deleted document (WireMock engine) | upload → status | - |
| 2.7, 2.8 | - | export 1.10, erasure | extraction 200/404, `processing` in lists | - |
| 2.9 | health indicator | - | - | - |
| 3.1-3.4 | `FieldExtractor` per pattern, NFD inputs, `IssuerMatcher` | one real-engine run on two synthetic certificates | - | - |
| 4.1-4.5 | form fill rules, polling stop, marks | - | - | `award-ocr.spec`: upload step → filled form (stubbed extraction), failure, reload, axe |
| 5.1-5.4 | outcome comparison, alias rule | votes, two-owner rule, erasure | submit → outcome | - |

## 10. Manual verification

Preconditions: `docker compose up -d --build` from the branch (includes `ocr`), dev seed (`.\tools\reset-db.ps1`
first), accounts `lecturer.fmi` and `employee.fmi` with the seed password, `secretary.fmi` for the reader check;
synthetic certificates exported with `.\tools\ocr-bench.ps1 -Export build\ocr-samples` (scan, stamped scan, photo,
text PDF, scanned PDF); Chrome at `http://localhost`. For step 8 the retry settings `APP_EVENTS_RETRY_INTERVAL` and
`APP_EVENTS_RETRY_AFTER` = `PT1M`.

1. `docker inspect award-ocr` and `docker network inspect` of `ocr-net`. Expected: non-root user, read-only root,
   tmpfs `/tmp`, 1 CPU, 768 MB, no published port; `ocr-net` internal with `app` and `ocr` only. (AC-1.4)
2. From a throwaway container on `ocr-net`, post the scan to `/v1/read`, then the text PDF, then a 15 000 × 15 000 PNG.
   Expected: 200 `OCR` with words and confidences; 200 `TEXT_LAYER`; 422 within 2 s, `GET /health` still ready.
   (AC-1.1-1.3)
3. `.\tools\ocr-bench.ps1 -Fields` (`-Fields` from 3.2.3; about 15 minutes). Expected: `build/ocr-bench.md` with CER
   per condition, p50/p95 time and the go/no-go table, and the field-accuracy share ≥ 70 %. (AC-1.5, AC-3.5)
4. Sign in as `lecturer.fmi`, `/awards/new`, upload step with the scan as «Грамота». Expected: the edit form
   opens, «Розпізнаємо документ…», then title, description, issuer and date filled with «Розпізнано · NN %» (the
   recognised title replaces the one taken from the file name; a title typed by hand stays), a summary line with the
   count, and category suggestions appear. Editing a field removes its mark. Then a new award with the stamped scan:
   issuer «Чернівецька обласна державна адміністрація» and the description filled, no date, the document
   `MANUAL_REVIEW` (title and date of stamped scans: Feature 3.3). (AC-2.1, AC-2.2, AC-4.1, AC-4.2, AC-6.2)
5. psql: `select processing_status, confidence_score, processed_at, parsed_metadata->'fields' from documents order
   by document_id desc limit 1`. Expected: `COMPLETED` or `MANUAL_REVIEW` matching the lowest field, time under
   30 s after `uploaded_at`. (AC-2.2, AC-3.1, AC-3.4)
6. Upload a poor photo (the exported photo scaled to about 55 %, blurred, with noise; the exported one reads clean) on
   a new draft. Expected: at least one field «Перевірте» highlighted, the summary names it;
   status `MANUAL_REVIEW` when that field is below 0.7. (AC-4.2, AC-3.4)
7. On the draft of step 4 change the issuer, save, submit. Expected: `outcome` with `CORRECTED` for the issuer;
   one `ocr_alias_votes` row. A new draft with the same certificate still suggests the issuer as read; after a
   second owner submits the same correction, a new draft suggests the corrected issuer (3.4.7). (AC-5.1-5.3)
8. `docker stop award-ocr`, upload a certificate on a new draft. Expected: upload 201 at once, form says «Не
   вдалося розпізнати документ…» after 90 s; `/actuator/health` `ocr` DEGRADED, app UP; `docker start award-ocr`;
   after the retry the status is `COMPLETED`; reopening the form after a save fills nothing. (AC-2.4, AC-2.9,
   AC-4.3, AC-4.4)
9. Upload a `SUPPORTING_DOCUMENT`. Expected: `SKIPPED`, no polling request in DevTools. (AC-2.3)
10. `GET /api/v1/documents/{id}/extraction` as `secretary.fmi` (reader after submission) and as `employee.fmi`.
    Expected: 200 with fields and no `text`; 404. `GET /users/me/export` as `lecturer.fmi`: the text and votes
    are there, format 1.10. (AC-2.7, AC-2.8, AC-5.4)
11. 360 px, dark scheme, English: step 4 again. Expected: marks readable, axe clean, one announcement. (AC-4.5)

### Detours

- D1 Direct URL `/awards/{id}/edit` of a draft whose certificate is still `PROCESSING`. Expected: the form polls and
  fills as in step 4.
- D2 `docker restart award-backend` while a document is `PROCESSING`. Expected: after the retry one result, the
  status not stuck. (AC-2.5)
- D3 Delete the certificate in the documents section while the form polls. Expected: polling stops, no message
  about a failure, nothing filled. (AC-2.6)
- D4 Reload the form after the fields were filled but before saving. Expected: filled again (the draft was not
  saved since the extraction); after a save and reload, nothing is filled. (AC-4.4)
- D5 Second tab on the same draft: type a title in tab A and save, then let tab B receive the result. Expected: tab B
  fills only fields empty in its form; its save meets the existing version conflict of 2.2.
- D6 Upload the same certificate again on the draft. Expected: 409 `duplicate-document` (3.1), no second processing.
- D7 Session expiry while polling (sign out in another tab). Expected: the next poll gets 401 and the app goes to
  `/login` as everywhere else; no fill.
- D8 Upload answer lost (DevTools offline right after sending). Expected: the 3.1 behaviour; the document, if it was
  stored, is processed once.
- Hidden in state: the marks and fill exist only on a `DRAFT` form; a `PENDING` award opens read-only with no
  polling; `GET /documents/{id}/extraction` of a returned draft by its owner stays 200.
- Revoked mid-flow: `secretary.fmi` reads the extraction of a submitted award, then `admin` removes the role.
  Expected: the next read 401 (sessions end on a role change, Feature 1.2), other secretaries of the faculty still
  read it. Account of the owner erased while a document is queued: the event completes without an engine call.
- Schedules: none added; retries follow the registry interval, no cron, no DST case.
- D9 (validation) Two certificates from different issuers on one draft, issuer of the first kept, submit. Expected:
  `select recognised, value from ocr_alias_votes order by created_at desc limit 2` shows no vote for the second
  certificate. (AC-7.2)
- D10 (validation) Repeat step 7 on a third draft with the same scan and correct the suggested alias to another
  issuer, as the same owner. Expected: a fourth draft suggests the issuer as read until a second owner votes the
  latest issuer, then that one (3.4.7). (AC-7.1)
- D11 (validation) Stop Redis (`docker stop award-redis`) while the form polls. Expected: within 90 s the
  form either fills (reading and polling do not use Redis) or ends with the failure notice, nothing hangs;
  `/actuator/health` `DOWN` while Redis is stopped; after `docker start award-redis` a reopened unsaved draft fills.

### Run 2026-11-30 (3.2.1, steps 1-3)

Branch `feature/SCRUM-205-ocr-engine-container-synthetic`, `docker compose up -d ocr app` (image `award-ocr:local`),
samples from `.\tools\ocr-bench.ps1 -Export build\ocr-samples`. Result: 3 pass.

| Step | Result | Evidence |
|---|---|---|
| 1 | PASS | `award-ocr`: user 1000:1000, read-only root, tmpfs `/tmp` (noexec, nosuid, 256m), NanoCpus 1e9, memory 768 MiB, no port bindings, CapDrop ALL, no-new-privileges, healthy; `ocr-net` internal with `award-ocr` and `award-backend` only; from the engine `/dev/tcp/1.1.1.1/80` "Network is unreachable" |
| 2 | PASS | from `curlimages/curl` on `ocr-net`: scan.png 200 `OCR` in 1.8 s with words and confidences; text-layer.pdf 200 `TEXT_LAYER` in 0.07 s; bomb.png (15 000 × 15 000 header) 422 `unreadable` in 0.009 s; `/health` UP, jobs 0 |
| 3 | PASS | `.\tools\ocr-bench.ps1` (no `-Fields` before 3.2.3), 72 documents, 0 failed: median CER scan 1.4 % (p90 4.5 %), stamped scan 7.8 % (p90 31.6 %, one rotated document unread), photo 1.7 % (p90 7.3 %); p95 3.0 s for two-page PDFs, 2.9 s over all. **GO** |

Benchmark go/no-go (AC-1.5): GO. The first run was a no-go on the scan median (10.3 %) and the two-page time
(25.9 s, every two-page PDF stopped at 25 s): `pdftoppm` spent about 40 s compressing two 300 DPI PNG pages;
rendering to uncompressed grayscale PGM takes 0.6 s, and the engine was changed accordingly before the rerun.
Caveat: the set is synthetic (D8); photos scored better than stamped scans because the photo condition shrinks and
blurs evenly while the stamp covers text lines.

Private run on real certificates (6 files: 3 PDF, 2 PNG, 1 JPEG; aggregates only, files outside the repository):
all 6 read with `source` `OCR` (the PDFs have no text layer), time p50 0.7 s, p95 2.7 s; mean confidence 0.74,
lowest 0.39. Field accuracy on them follows in 3.2.3.

### Run 2026-11-30

container stack from develop 0a0061d (ocr enabled), APP_EVENTS_RETRY_INTERVAL and APP_EVENTS_RETRY_AFTER PT1M during the run, defaults restored after; step 6 text corrected (poor photo); steps 4 and 3 failed, fix story SCRUM-210 (#584). Result: 14 pass, 2 fail.

| Step | Result | Evidence |
|---|---|---|
| 1 | PASS | user 1000:1000, ro rootfs, tmpfs /tmp, 1 CPU, 768 MB, port 8090 not published; ocr-net internal with award-backend + award-ocr only |
| 2 | PASS | scan.png 200 OCR (conf 0.9547, words with confidences, 1.45 s); text-layer.pdf 200 TEXT_LAYER 0.08 s; 15000x15000 bomb 422 unreadable in 7 ms; /health UP after |
| 3 | FAIL | ocr-bench -Fields (5 min): AC-1.5 GO (median CER scans 1.4 %, photos 1.7 %, p95 two-page 3.6 s); AC-3.5 NO-GO, share 64 % vs 70 % (scan 75, stamped 42, photo 75; titleUk 78, issuer 85, date 82), the figure already in the PRD; stamped part follows SCRUM-210, rest is input for 3.3 |
| 4 | FAIL | stamped-scan.jpg: engine returns empty text (Tesseract psm 3 'Empty page', psm 11 reads it), doc 433 MANUAL_REVIEW 0.00, no fields; flow itself PASS with scan.png (award 2845): busy text, 4 marks 95-96 %, summary 4, 3 category suggestions, edit drops a mark |
| 5 | PASS | scan doc 434 COMPLETED 0.9517 in 1.9 s, 4 fields with confidences; stamped doc 433 MANUAL_REVIEW 0.00 (no fields, see step 4) |
| 6 | PASS | photo degraded by me (1/1.8 scale, blur, noise; the exported photo reads clean at 0.95) doc 437 / award 2848: titleUk 43 % 'Перевірте', summary 'Заповнено 2. Перевірте: 1', MANUAL_REVIEW (score 0 as issuer and date missing) |
| 7 | PASS | award 2845 issuer changed then submitted: outcome {awardingOrganization CORRECTED, other 3 ACCEPTED}; 1 ocr_alias_votes row (user 10); new draft 2849 + same scan: issuer suggested 'Міністерство освіти України (виправлено)' 0.96 |
| 8 | PASS | ocr stopped 18:51:05: upload 201 in 0.9 s (award 2851, doc 440 PROCESSING), failed text after 90 s, health ocr DEGRADED / app UP; after start, COMPLETED 51 s later via 1 min retry, ocr UP; after save + reopen: no summary, no marks, title stays 'photo' |
| 9 | PASS | SUPPORTING_DOCUMENT doc 439 SKIPPED, no processed_at; edit form of award 2850 made 0 extraction requests in 8 s |
| 10 | PASS | secretary.fmi GET /documents/434/extraction 200 fields, no text key; employee.fmi 404 document-not-found; lecturer export format 1.10 holds parsed_metadata text (7 docs) and ocr_alias_votes section |
| 11 | PASS | 360 px, dark, en, scan.png (award 2852): summary 'Filled from the document: 4. To check: 0.', 1 announcement, mark 'Recognised · 96 %' readable on step 1 of 3 (screenshot s11-dark-360-en), no horizontal overflow, axe 0 violations |
| D1 | PASS | award 2854 opened by URL while PROCESSING: busy text, then summary 'полів: 1' after the retry (title set by the draft kept) |
| D2 | PASS | backend restarted at 18:55 with docs 443-445 PROCESSING: retry after ocr start, 443 and 445 COMPLETED attempts 2, one result each |
| D3 | PASS | doc 444 deleted (204) while form polled: 0 requests in the next 25 s, no failure message, nothing filled; one console 404 from the poll racing the delete |
| D6 | PASS | second upload of scan.png on award 2853: 409 duplicate-document (documentId 442), still 1 document |
| Revoked | PASS | secretary.fmi reads extraction of 434 (200); role revoked: same token 401, fresh sign-in 403; secretary2.fmi still 200; role granted back (new role row 2516) |

### Run 2026-11-30 (3.2.6, step 4 with the stamped scan)

Stack from develop 0bab17c (`award-ocr` with the 3.2.6 engine), API through the manual-run helpers. Result: 1 pass.

| Step | Result | Evidence |
|---|---|---|
| 4 (stamped scan) | PASS | `lecturer.fmi` draft 2949, `stamped-scan.jpg` as `CERTIFICATE` (document 471): `MANUAL_REVIEW` 0.00 in 7 s; issuer «Чернівецька обласна державна адміністрація» 77 %, description (the thanks line) 96 %, no date; title «Печатка» 77 % from the all-caps fallback (input for Feature 3.3) |

### Run 2026-11-30

Compose stack on develop 4e5507e (app image rebuilt after #588), default settings; fresh owner mr32.d10 for D10, D5, D7, D8, D11 (lecturer.fmi at its 50 MB quota). Result: 6 pass.

| Step | Result | Evidence |
|---|---|---|
| D5 | PASS | draft 2955, two sessions of mr32.d10, OCR paused: tab A typed + saved title (v2); tab B kept its title, filled issuer, date 05.08.2023, description; B save 409 «Нагороду змінено в іншому вікні», db title from A |
| D7 | PASS | draft 2956, OCR paused, form polling; sessions revoked (password reset): next poll 401, refresh 400, app at /login; issuer in db unchanged («Org D7 session ends»), no fill |
| D8 | PASS | draft 2959: upload stored (201, doc 479) and the answer dropped: row «Не вдалося завантажити файл» with retry/remove (3.1); reload lists scan.png once, doc 479 COMPLETED once, retry answers 409, still 1 row |
| D9 | PASS | award 2950, docs 472 (scan, issuer kept → ACCEPTED) + 473 (stamped, other issuer → CORRECTED): ocr_alias_votes unchanged (1 row, 16:49), no vote for the second certificate |
| D10 | PASS | fresh owner mr32.d10 (lecturer.fmi at 50 MB quota; votes are per owner): draft 2952 issuer → «(D10 перша)», draft 2953 suggested it, corrected → «(D10 друга)», draft 2954 doc 476 suggests «(D10 друга)»; one vote row, recognised text key |
| D11 | PASS | draft 2961, Redis stopped while polling (OCR paused then resumed): form filled 3 fields within the wait (reading and polling need no Redis), health 503 DOWN; Redis started, reopened draft filled again (3 marks), doc COMPLETED; step text corrected |

### Steps accepted on tests

| Step | Result | Evidence |
|---|---|---|
| D4 | Accepted on tests | E2E `award-ocr.spec.ts` "ac4_4 a reload fills again until the draft is saved" (reload before the save fills again, after the save nothing); the after-save half also seen by hand in step 8 |

## 11. Risks

| Risk | Likelihood | Impact | Mitigation |
|------|-----------|--------|------------|
| Photos miss the go line (stamps, glare, perspective) | Medium | High | go/no-go at 3.2.1; deskew and contrast first, then PaddleOCR behind the same port as a new story |
| Synthetic set flatters the engine | High | Medium | private run on real certificates (aggregates only), production check after the ship; thesis states the set is synthetic |
| Ukrainian declension breaks issuer matching | Medium | Medium | stem-insensitive similarity, issuer list in nominative and genitive, aliases |
| Demo server memory with `ocr` next to ClamAV and Elasticsearch | Medium | Medium | 768 MB limit, one job at a time, `app.ocr.enabled` false as the switch |
| Gate time grows with the engine image | Medium | Low | one real-engine IT, image layers cached; the benchmark outside the gate |
| Running past the defense (~2026-12-15) | High | Low | the defense minimum is done; 3.2.1-3.2.3 are shown as a working pipeline |

## 12. Definition of Done

- `.\tools\gate.ps1` green, including the `ocr/` project: unit, IT, FT, JaCoCo ≥ 85 %, Checkstyle, PMD and
  SpotBugs at 0, frontend lint and tests; Playwright for 3.2.4.
- Benchmark go recorded in §10 (3.2.1) and the field accuracy (3.2.3); the private run on real certificates
  recorded as aggregates.
- Screenshots at 360 and 1280 px, light and dark, Ukrainian and English, for the filled form.
- The manual steps of each story run and recorded in §10.
- Docs updated in the story that changes them: ADR-025 and the ADR-022 addendum (3.2.1), `openapi.yml`
  (`x-status: implemented`), `DATA_DICTIONARY.md` §2.3 and the new table, `state-machine-document.puml` and a new
  `sequence-document-processing.puml`, `THREAT_MODEL.md` (OCR component), `PRIVACY_IMPACT.md` (in-house reading,
  no processor), the export format note, `CHANGELOG.md [Unreleased]`, the epic tracker and `BACKLOG.md`.

## Validation

2026-11-30 on `develop` 0bab17c (3.2.1 to 3.2.6 merged). Result: **FAILED**, fix story 3.2.7 (SCRUM-211); the
feature closes after 3.2.7 and the manual run of §10 (steps 3 and 4 rerun, D9 to D11).

Closed 2026-11-30 on `develop` 1c2e356: 3.2.7 merged (#588); the manual run of §10 complete: steps 1 to 11 and
D1 to D3, D5 to D11 pass, step 4 passes with the stamped scan after 3.2.6, D4 accepted on the E2E test. Step 3
stays a recorded no-go for AC-3.5 (64 % against 70 %), carried into Feature 3.3 (deskew and denoise, script-font
titles, the all-caps fallback reading «Печатка» on stamped scans). Result: **PASSED WITH NOTES**.

Gates: full gate 1 572 unit and 664 IT/FT, coverage 98.2 % lines, Checkstyle, PMD and SpotBugs 0; `ocr` 52 unit and
7 IT, 95.6 %; frontend lint, 1 723 tests and the production build pass. E2E: 296 of 299 passed, 3 passed on retry (command centre, keyboard entry, person link); the 3 command-centre
tests cut short by the serial block reran alone, 4 of 4 pass. The four `award-ocr.spec.ts` tests passed first time.

| AC | Evidence | Result |
|----|----------|--------|
| 1.1 | `OcrEngineIT.ac11_png_certificate_is_read_with_words_confidence_and_engine`, `ac11_jpeg_photo_is_read`; `OcrServerTest.ac11_image_answers_200_*`; `ReadersTest.ac11_*` | pass |
| 1.2 | `OcrEngineIT.ac12_text_layer_pdf_*`, `ac12_scanned_pdf_reads_only_the_first_two_pages`; `ReadersTest.ac12_*` | pass |
| 1.3 | `OcrEngineIT.ac13_decompression_bomb_*`, `ac13_over_ten_megabytes_*`; `OcrServerTest.ac13_*`; `FormatSnifferTest.ac13_*`; `JobGateTest.ac13_*` | pass |
| 1.4 | `OcrEngineIT.ac14_container_runs_as_non_root_on_a_read_only_root`; `ComposeConfigTest.ac14_*` (3) | pass |
| 1.5 | `OcrBenchIT.ac15_synthetic_set_meets_the_go_criteria`; `CerMetricTest.ac15_*`; manual step 3 GO | pass |
| 2.1 | `DocumentProcessingIT.ac2_1_ac2_2_aCertificateIsReadAfterTheCommitAndItsReadingStored`; `UploadEventsTest.ac2_1_*` | pass |
| 2.2 | same IT; `DocumentProcessingTest.ac2_2_*`; `ReadingRecorderTest.ac2_2_*`; `HttpOcrEngineTest.ac2_2_*` | pass |
| 2.3 | `DocumentProcessingIT.ac2_3_otherDocumentsAreSkippedWithoutAnEvent`; `UploadEventsTest.ac2_3_*`; `DocumentFT.ocr_ac2_3_ac2_7_*` | pass |
| 2.4 | `DocumentProcessingIT.ac2_4_*` (2); `DocumentProcessingTest.ac2_4_*` (3); `HttpOcrEngineTest.ac2_4_*` (2) | pass |
| 2.5 | `DocumentProcessingTest.ac2_5_ac2_6_*`; `ReadingRecorderTest.ac2_5_ac2_6_*`; manual D2 | pass |
| 2.6 | `DocumentProcessingIT.ac2_6_aDocumentDeletedBeforeTheRetryCompletesItsEventWithoutAnEngineCall`; `ErasureIT` | pass |
| 2.7 | `DocumentFT.ocr_ac2_3_ac2_7_documentsShowTheirReadingAndTheExtractionIsForReadersOnly`; `DocumentExtractionResponseTest` | pass |
| 2.8 | `DocumentProcessingIT.ac2_8_*` (2); `DataExportServiceTest`, `PersonalDataAssemblerTest` | pass |
| 2.9 | `DocumentProcessingIT.ac2_9_*`; `HttpOcrEngineTest.ac2_9_*`, `ac2_4_ac2_9_*` | pass |
| 3.1 | `FieldExtractorTest.ac31_*` (4) | pass |
| 3.2 | `FieldExtractorTest.ac32_*` (3) | pass |
| 3.3 | `FieldExtractorTest.ac33_*` (4) incl. NFD input | pass |
| 3.4 | `FieldExtractorTest.ac34_*` (2); `ReadingRecorderTest.ac3_4_*` (2); `HttpOcrEngineTest.ac3_4_*` | pass |
| 3.5 | `FieldBench.ac35SyntheticFieldsReachTheAccuracyShare` (measures); manual step 3: 64 % against 70 % | **NO-GO**, recorded; preprocessing in Feature 3.3 |
| 4.1 | e2e `award-ocr.spec.ts` "ac4_1 ac4_2 ac4_5 the form fills the empty fields and marks them"; `award-extraction.spec.ts` ac4_1 (4) | pass |
| 4.2 | same e2e; `award-form.component.spec.ts` `ac4_2_*` (2) | pass |
| 4.3 | e2e "ac4_3 a failed reading leaves a plain form with one notice"; `award-extraction.spec.ts` ac4_3 (2) | pass |
| 4.4 | e2e "ac4_4 a reload fills again until the draft is saved"; `award-extraction.spec.ts` ac4_4 (2) | pass |
| 4.5 | e2e "ac4_5 the filled form passes axe on a phone in both schemes and languages" | pass |
| 5.1 | `CorrectionRecorderTest.ac51_*` (2); `DocumentProcessingIT.ac51_ac52_ac53_*` | pass |
| 5.2 | `CorrectionRecorderTest.ac52_*`; `IssuerAliasesIT.ac52_ac53_*` | **fail**: a correction of an alias-made suggestion votes under the alias value (3.2.7 AC-7.1); a second certificate votes against the first one's issuer (AC-7.2) |
| 5.3 | `FieldExtractorTest.ac53_*` (4); `IssuerAliasesIT` | **fail**: vote values not normalised, an NFD and an NFC vote never share (AC-7.3) |
| 5.4 | `ErasureIT`, `DataExportServiceTest`, `PersonalDataAssemblerTest` (`ocr_alias_votes`); manual step 10 | pass |
| 6.1 | `ReadersTest.ac61_*` (5) | pass |
| 6.2 | no automated test (the bench sample is generated); engine read 200 `OCR` in 3.6 s; step 4 rerun below (award 2949, document 471) | pass |
| 6.3 | bench rerun recorded under AC-3.5 | pass |

Edge cases (§5): all covered — rolled-back upload `DocumentProcessingIT.ac2_1_*`; deleted while processing `ac2_6_*`
and the `award-extraction.spec.ts` "gone" case; submitted before the end: no test (finding 4); two certificates:
`award-extraction.spec.ts` `ac4_1_fills_only_empty_fields`, server side AC-7.2; restart `DocumentProcessingTest.ac2_5_*`
and D2; queue full `OcrServerTest.ac13_with_the_queue_full_*`, `HttpOcrEngineTest.ac2_4_busy*`; bomb and long PDF
`OcrEngineIT.ac13_*`, `ac12_scanned_pdf_*`; NFD `FieldExtractorTest.ac33_matches_a_unit_of_the_university_and_nfd_input`,
`CorrectionRecorderTest.ac51_*`; future date `ac32_suggests_no_date_after_today_*`; reader not owner `DocumentFT`;
reading off `UploadEventsTest.ac2_3_*`; one wrong vote `IssuerAliasesIT`.

Security: A01 `GET /documents/{id}/extraction` under `@PreAuthorize(CAN_READ_OWN)` and `AwardOwnership.isReadable`,
404 for others (`DocumentFT`, step 10); the response carries no `text`. A02 the engine is on the internal `ocr-net`
without published ports or storage credentials (`ComposeConfigTest`); no secrets added. A03 alias votes through
bound parameters (`IssuerAliases`), the engine is given raw bytes, formats sniffed and size-capped before decoding
(`FormatSnifferTest`, bomb test). A07 no change to authentication; a role revoked mid-flow ends the session (§10
Revoked).

Integration: the stack runs from `docker compose` with `ocr` healthy; V056 and V057 applied by the gate's
Testcontainers database from empty; `openapi.yml` `/documents/{id}/extraction` matches the controller.

Scenario review (findings): 1 to 3 confirmed and fixed in 3.2.7; D9 to D11 added above. Open, recorded in the epic
tracker's technical notes: (4) a reading that ends after the submission gets no outcome; (5) D5, D7 and D8 not yet
run, and no test sends 401 to the poll; (6) a document `PROCESSING` during three restarts uses every attempt and
ends `FAILED`; (7) reading the extraction is not audited, downloads are; (8) Redis down while polling (D11).

Refactor sweep: 14 findings; applied with 3.2.7: the review mark follows `app.ocr.threshold`, dead
`IssuerMatcher.Issuer.inTitle()` removed, `FieldBench` on a fixed clock; the rest in the epic tracker.

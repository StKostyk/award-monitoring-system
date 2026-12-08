# Epic 3: Document Processing & Parsing — Status

> **Started**: 2026-10-02
> **Done**: 2026-12-05 (Features 3.0 to 3.4; documentation synced the same day)
> **Author**: Stefan Kostyk
> **Jira epic**: SCRUM-34
> **Roadmap**: [DEVELOPMENT_ROADMAP.md § Epic 3](../../DEVELOPMENT_ROADMAP.md#epic-3-document-processing--parsing)

## Progress

| Feature | Status | Started | Done |
|---------|--------|---------|------|
| 3.0 Production configuration (deployment preparation) | Done (3.0.1–3.0.4) | 2026-10-02 | 2026-10-04 |
| 3.1 Document Upload & Storage | Validated 2026-10-05, passed with notes; fixes merged in 3.1.5, manual run pending ([feature-3.1](../features/epic-03/feature-3.1-document-upload-storage.md) §12) | 2026-10-02 | 2026-10-05 |
| 3.2 OCR & Intelligent Parsing | Done 2026-11-30, passed with notes: 7 stories (2 fixes from the validation), 27 points; AC-3.5 no-go (64 % against 70 %) carried into 3.3 ([feature-3.2](../features/epic-03/feature-3.2-ocr-parsing.md)) | 2026-11-30 | 2026-11-30 |
| 3.3 Confidence Scoring & Manual Review | Done 2026-12-03, passed with notes: 5 stories and 1 fix (SCRUM-224), 21 points; bench go for deskew (AC-1.4) and the field share 76 % (3.2 AC-3.5); 3.3.6 moved to 3.4.5 ([feature-3.3](../features/epic-03/feature-3.3-confidence-review.md)) | 2026-11-30 | 2026-12-03 |
| 3.4 Recognition Decision Models | Done 2026-12-05, passed with notes: 12 stories (3.4.1 to 3.4.10 and the fixes 3.4.11, 3.4.12), 58 points; manual run of §10 24 pass, D2 by the concurrency test of 3.4.13; field model M1 with Platt calibration, λ̂ 0.96, duplicate model with three classes, kind words from the image ([feature-3.4](../features/epic-03/feature-3.4-recognition-decision-models.md)) | 2026-12-02 | 2026-12-05 |

## Current focus

Epic kickoff 2026-10-02. Story 3.0.1 (production configuration, ADR-021) is done. Feature 3.1 (stories 3.1.1–3.1.5) is merged and validated; the documentation was synced with the code on 2026-10-05.

OCR returned 2026-11-30 after Epic 9: Feature 3.2 (SCRUM-205 to SCRUM-211) is done; the benchmark is a go for text accuracy and speed and a no-go for the field share (AC-3.5). Feature 3.3 is done (2026-12-03): deskew and contrast in the engine, the extraction rules, the document check in the review queue and pane with reviewer marks, and bulk approval of matching awards. Feature 3.4 is done (2026-12-05): reading features, the labelled set, the field model with a calibrated probability, the threshold with an error guarantee, probabilistic duplicates and kind words from the image; the scenario review findings were fixed in 3.4.11 and the manual run's one failure (step 4) in 3.4.12. The documentation was synced with the code again on 2026-12-05 (OCR features, PR `docs/sync-epic-03-ocr`).

## Scope

Addendum 2026-12-05: the paragraphs below are the scope of the first delivery (2026-10). OCR, field extraction and confidence scoring were delivered later by Features 3.2 to 3.4 (106 points): reading in an isolated Tesseract container (ADR-025), suggestions in the form, the document check in the review queue, reviewer marks, bulk approval of matching awards, a calibrated field model with a threshold chosen under an error bound, a probabilistic duplicate check and the kind word from the image (ADR-026). Since V056 a certificate or diploma is uploaded `PENDING` and read; other documents, and those uploaded earlier, are `SKIPPED`.

Epic 3 in this delivery is upload only: an award owner attaches the scanned certificate and supporting files to an award, readers of the award download them, the files live in S3-compatible object storage (MinIO in every environment, ADR-021) and only metadata is kept in `documents`. OCR, field extraction and confidence scoring (Features 3.2 and 3.3, US-006 and US-007, 29 points) are deferred until Epics 4, 7, 6, 5 and 8 are delivered; uploaded documents keep `processing_status = 'PENDING'` so a later parser can pick them up without a migration of existing rows.

Out of scope here: attaching documents to a returned request during resubmission (Epic 4, `documents.request_id`), the `verification_badge` set by a reviewer (Epic 4), erasure of documents of submitted awards (Epic 6, with 2.4.2), search over document contents (Epic 5).

## Stories

`parallel` marks stories whose UI can be built in a separate lane from the OpenAPI contract while the backend is in progress.

| # | Story | Feature | Pts | Jira | GitHub | Parallel | Status |
|---|-------|---------|-----|------|--------|----------|--------|
| 1 | 3.0.1 Production configuration and local production run | 3.0 | 3 | SCRUM-33 | #109 | no | Done |
| 2 | 3.1.1 Document storage and upload API | 3.1 | 8 | SCRUM-35 | #111 | no | Done |
| 3 | 3.1.2 Certificate upload in the award form and award page | 3.1 | 5 | SCRUM-36 | #112 | no | Done |
| 4 | 3.1.3 Malware scanning of uploads and per-user upload limits | 3.1 | 3 | SCRUM-37 | #113 | no | Done |
| 5 | 3.0.2 Brand theming, dark mode and side-nav shell | 3.0 | 5 | SCRUM-39 | #121 | no | Done |
| 6 | 3.0.3 Login and error pages in the university brand | 3.0 | 3 | SCRUM-40 | #123 | no | Done |
| 7 | 3.0.4 Blocking lint and Playwright in CI | 3.0 | 3 | SCRUM-41 | #124 | no | Done |
| 8 | 3.1.4 CI fixes after SCRUM-37 | 3.1 | 1 | SCRUM-44 | #133 | no | Done |
| 9 | 3.1.5 Fixes and refactor sweep from the Feature 3.1 validation | 3.1 | 3 | SCRUM-45 | #135 | no | Done |
| 10 | 3.1.6 CI fixes: nginx proxy snippet and Kyiv dates | 3.1 | 1 | SCRUM-46 | #140 | no | Done |
| 10e | 3.2.5 Corrections and learned issuer aliases | 3.2 | 3 | SCRUM-209 | #575 | no | Done |
| 10d | 3.2.4 Suggestions in the award form | 3.2 | 5 | SCRUM-208 | #574 | no | Done |
| 10c | 3.2.3 Field extraction with confidence | 3.2 | 5 | SCRUM-207 | #573 | no | Done |
| 10b | 3.2.2 Document processing after upload | 3.2 | 5 | SCRUM-206 | #572 | no | Done |
| 10a | 3.2.1 OCR engine container and the synthetic benchmark | 3.2 | 5 | SCRUM-205 | #571 | no | Done |
| 10f | 3.2.6 Stamped skewed scans read as empty text | 3.2 | 2 | SCRUM-210 | #584 | no | Done |
| 10g | 3.2.7 Issuer alias votes keyed on the recognised text | 3.2 | 2 | SCRUM-211 | #587 | no | Done |
| 10m | 3.4.5 Document check threshold with an error guarantee | 3.4 | 5 | SCRUM-217 | #596 | no | Done |
| 10l | 3.3.5 Bulk approval of awards that match their documents | 3.3 | 2 | SCRUM-216 | #595 | no | Done |
| 10k | 3.3.4 Document check in the review pane with reviewer marks | 3.3 | 5 | SCRUM-215 | #594 | no | Done |
| 10j | 3.3.3 Document check of submitted awards in the queue | 3.3 | 5 | SCRUM-214 | #593 | no | Done |
| 10i | 3.3.2 Script-font titles and stamp words in the extraction | 3.3 | 3 | SCRUM-213 | #592 | no | Done |
| 10h | 3.3.1 Deskew and contrast in the OCR engine | 3.3 | 5 | SCRUM-212 | #591 | no | Done |
| 10s | 3.2.8 OCR engine drains an oversized body before refusing it | 3.2 | 1 | SCRUM-223 | #612 | no | Done |
| 10r | 3.4.6 Probabilistic duplicate detection | 3.4 | 5 | SCRUM-222 | #605 | no | Done |
| 10q | 3.4.4 Calibrated field probability in the document check | 3.4 | 5 | SCRUM-221 | #604 | no | Done |
| 10p | 3.4.3 Model study: wrong-field prediction and calibration | 3.4 | 5 | SCRUM-220 | #603 | no | Done |
| 10o | 3.4.2 Labelled set: synthetic generator at scale and the labelling tool | 3.4 | 5 | SCRUM-219 | #602 | no | Done |
| 10n | 3.4.1 Reading features in the engine answer and the stored reading | 3.4 | 5 | SCRUM-218 | #601 | no | Done |
| 10t | 3.3.6 Stale field mark shows why it was refused | 3.3 | 1 | SCRUM-224 | #615 | no | Done |
| 10u | 3.4.7 Review labels: final approval, shown fields, marks reset, alias votes | 3.4 | 3 | SCRUM-225 | #623 | no | Done |
| 10v | 3.4.8 Real-set field model and report | 3.4 | 3 | SCRUM-226 | #625 | no | Done |
| 10w | 3.4.9 Extractor fixes and field model retrain | 3.4 | 5 | SCRUM-228 | #631 | no | Done |
| 10x | 3.4.10 Kind word recognition from the image | 3.4 | 8 | SCRUM-229 | #634 | no | Done |
| 10y | 3.4.11 Validation fixes: threshold with the model off, NFC duplicates, missing issuer | 3.4 | 3 | SCRUM-230 | #637 | no | Done |
| 10z | 3.4.12 Name the skipped files in the dataset run | 3.4 | 1 | SCRUM-231 | #639 | no | Done |
| 10za | 3.4.20 Show an exact 90 % upper bound next to the share-wrong estimate | 3.4 | 2 | SCRUM-242 | #668 | no | In review |
| 10za | 3.4.19 Refit the duplicate model only from 10 000 candidate pairs | 3.4 | 1 | SCRUM-241 | #666 | no | Done |
| 10za | 3.4.18 Calibrate the bulk-approval threshold on a random audit sample | 3.4 | 5 | SCRUM-240 | #664 | no | Done |
| 10za | 3.4.17 Learn-then-test returns no threshold when 0.99 already fails | 3.4 | 2 | SCRUM-238 | #660 | no | Done |
| 10za | 3.4.16 Kind class dyplom suggests the Ukrainian title «Диплом», not the Latin «Dyplom» | 3.4 | 1 | SCRUM-235 | #652 | no | Done |
| 10za | 3.4.15 Field flag honours 409 request-claimed in the document check panel | 3.4 | 1 | SCRUM-234 | #650 | no | Done |
| 10za | 3.4.14 Judge read fields by the calibrated probability against the threshold in force | 3.4 | 2 | SCRUM-233 | #648 | no | Done |
| 10za | 3.4.13 Concurrency tests for the model job locks | 3.4 | 1 | SCRUM-232 | #643 | no | Done |

Total: 34 points, sprints 3–4.

## Decisions

| Date | Decision | Rationale | Reference |
|------|----------|-----------|-----------|
| 2026-12-03 | Feature 3.3 closed with notes: concurrent marks keep the last set, the badge of an approval with a document still being read and marks surviving a new reading stay open findings | None of them changes a decision or the stored award values; they matter once the marks feed the 3.4 models | 3.3 PRD §Validation |
| 2026-12-02 | Feature 3.4 PRD approved: models fitted in Python outside the application and evaluated in Java from a versioned JSON file; a private labelled set of real certificates of five consenting people outside the repository, aggregates only; the displayed confidence becomes a calibrated probability; 3.3.6 replaced by one threshold chosen by Learn-then-Test with a stated error guarantee (3.4.5, same SCRUM-217); duplicates by the Fellegi-Sunter model with EM | A confidence without a measured error rate cannot back bulk approval; the guarantee states how many matching awards can be wrong; a date typo no longer hides a duplicate | 3.4 PRD §7 D1-D8 |
| 2026-11-30 | Feature 3.3 PRD approved: preprocessing in Java inside the engine behind a switch; a document check per submitted award stored on `awards` and shared with the 3.2 outcome comparison; queue order by deadline by default, `order=check` opt-in; reviewer marks per field in `ocr_field_reviews`; `VERIFIED` set by an approval with «Документи перевірено»; nightly per-field thresholds from reviewer marks, never below 0.7 | One comparison for chip and pane, an indexed queue under 2 s, deadlines keep driving escalation; feedback that can move thresholds both ways without training a model | 3.3 PRD §7 D1-D8 |
| 2026-11-30 | Feature 3.2 closed with AC-3.5 as a recorded no-go (field share 64 % against 70 %; stamped scans 42 %) instead of holding the feature; D4 accepted on the E2E test | The pipeline, fallback to manual entry and learning work end to end; the accuracy gap is preprocessing, which is Feature 3.3's scope | 3.2 PRD §10, §Validation |
| 2026-11-30 | Feature 3.2 PRD approved: Tesseract 5 (`ukr+eng`) in its own container on an internal network, behind an `OcrEngine` port; processing of certificates and diplomas after the commit through the event registry; new status `SKIPPED`; threshold 0.7; rule-based fields with confidence; learning as issuer aliases with a two-owner rule; synthetic benchmark with a go/no-go in 3.2.1, real certificates in a private run recorded as aggregates | Free and self-hosted, no new processor of personal data; ADR-022 criteria 1 and 2 met; a cloud OCR or PaddleOCR stays an adapter if photos miss the target | 3.2 PRD §7 D1-D9 |
| 2026-10-02 | Epic 3 delivers Feature 3.1 only; Features 3.2 and 3.3 are deferred until after Epic 8 and re-planned then (engine choice: a self-hosted OCR such as Tesseract or a cloud service) | Agreed delivery order "Epic 3 upload only, OCR later"; a paid OCR service conflicts with the no-spend constraint until the server is rented | Delivery plan, ADR-021 |
| 2026-10-02 | Story 3.0.1 (production configuration) belongs to this epic as Feature 3.0 | Deployment preparation was started after Epic 2; it has no feature of its own | ADR-021 |
| 2026-10-02 | Feature 3.1: private bucket keyed `awards/<awardId>/<UUID>`, downloads only through the API (audited, award read rule), type from file content, upload and deletion on the owner's draft only, 10 MB per file and 10 files per award, MinIO server-side encryption, ClamAV scanning that fails closed, the form saves a draft before the first upload | Evidence follows the award's access rule; no personal data in object keys; US-003 phone flow and its DoD security review | Feature 3.1 PRD D-1–D-11 |
| 2026-10-02 | `V006` `documents` is the base; new columns (document type, description) land in a new migration | Versioned migrations are immutable once merged | MIGRATION_STRATEGY |
| 2026-10-02 | MinIO image `cgr.dev/chainguard/minio:latest` (runs as root) in Compose and the tests | MinIO publishes no images on Docker Hub or quay.io any more; Chainguard builds the same server from source, with the same environment variables (proposed in the 3.1.1 PR) | ADR-021 revision |
| 2026-10-02 | Encryption at rest: the application sets SSE-S3 as the bucket default and requests it on every upload; MinIO holds the static key `MINIO_KMS_SECRET_KEY` | Does not depend on MinIO's auto-encryption setting; an upload fails instead of being stored unencrypted when the key is missing | PRD D-8, AC-1.12 |
| 2026-10-02 | The backend uses its own MinIO account (`minio-init`: bucket created with SSE-S3, policy on its objects only); the root account is never given to the backend | Security review of 3.1.1: a compromised backend could otherwise open the bucket or turn off encryption | DEMO_DEPLOYMENT |
| 2026-10-02 | Problem types are slugs as in Epic 2 (`file-too-large`, `unsupported-type`, `content-mismatch`, `empty-file`, `document-limit`, `duplicate-document`, `storage-unavailable`, `document-not-found`, `document-content-missing`, `missing-parameter`); the PRD's upper-case codes name the same types | One convention for `urn:awards:problem:*` | 3.1.1 |
| 2026-10-02 | The award form had no submit confirmation; AC-2.8 adds one that opens only for an award without documents | A dialog on every submission would add a click to the common case with a certificate | 3.1.2 |
| 2026-10-02 | The frontend CSP allows `blob:` images (`img-src 'self' data: blob:`) | The image preview shows the downloaded file from an object URL; scripts stay `'self'` only | 3.1.2 |
| 2026-10-02 | `tools/e2e.ps1` runs the frontend nginx configuration in a throwaway container (port 4280) in front of the local backend | AC-1.16: the 9.5 MB upload and the 413 answer are tested through nginx, not only through the dev server proxy | 3.1.2 |
| 2026-10-04 | Story 3.0.2 (brand theming, dark mode, side menu) joins Feature 3.0: a deployment chooses its university brand with `brand.json`; precompiled Material 3 themes per brand, one responsive shell, self-hosted fonts | Review of 2026-10-04: the default Material look did not fit the university; one image must serve more universities later | ADR-016 addendum, UI_GUIDELINES |
| 2026-10-05 | 3.1.3 adds per-user upload limits next to the scan: 50 MB of documents (409 `STORAGE_QUOTA`) and 20 uploads a minute (429, Redis window); the scan runs outside any transaction, between the size and quota checks and the type check | Review of 2026-10-04: 10 MB × 10 files per award bounds one award, not one account; the scan is the most expensive step and should only see uploads that can be stored | PRD AC-3.5, AC-3.6 |
| 2026-10-05 | Feature 3.1 validated, passed with notes: findings F-1…F-5 and the refactor sweep in one story 3.1.5 (3 points); the Docker profile's per-start signing key is left for a Feature 1.x fix | The findings are UI and test gaps inside the feature; the signing key concerns every session, not uploads | PRD §12 |
| 2026-10-05 | Documentation sync: diagrams, Postman, ADR addenda and Ukrainian copies follow the shipped code; no code drift needed a fix story | Thesis-cited documents must describe what was built | `docs/sync-epic-03` |
| 2026-12-05 | Feature 3.4 validated: CI on `develop` is the full suite (decision of 2026-12-04); scenario review findings 1 (threshold run with the model off stores λ̂ = 1), 4 (NFD titles and issuers in the duplicate check) and 5 (missing issuer level differs between SQL and the study) go to one fix story; finding 2 (threshold and marks not tied to a model version) waits for a design decision | Bugs inside the feature are fixed before the manual run; the version question changes the schema | `docs/3.4-verified` |
| 2026-12-05 | Feature 3.4 done, passed with notes: manual run of §10 23 pass, step 4 failed and passed again after 3.4.12 (SCRUM-231); D2 (two backend instances) gets a concurrency test of the advisory locks in 3.4.13 (SCRUM-232) | Every AC has a test and every step of §10 a result; the existing test runs the job twice in sequence only, two transactions at once stand in for two instances because the lock lives in the database | `docs/3.4-done` |
| 2026-12-05 | Documentation sync for Features 3.2 to 3.4: data dictionary, ERD, data architecture, OpenAPI, Postman, RBAC matrix, ADR-021, ADR-022, ADR-025 addenda, ADR-025 and ADR-026 added to the thesis-cited list with Ukrainian copies, threat model, privacy documents, diagrams and Ukrainian copies follow the shipped code; reading without a consent type recorded as deliberate (PRIVACY_BY_DESIGN §4.2 addendum); no code drift needed a fix story | Thesis-cited documents must describe what was built | `docs/sync-epic-03-ocr` |

## Documentation deviations to resolve

Each item is settled in the Feature 3.1 PRD (§7, deviations 1–8) and applied in the PR of the story that touches it.

1. `openapi.yml` document ids are UUIDs; `documents.document_id` is `BIGSERIAL` and the GDPR export already links `/api/v1/documents/{id}` with a number. Align the API to `int64`, as was done for awards in 2.1.0. Applied in 3.1.1.
2. `openapi.yml` `Document` has `type` (`CERTIFICATE`, `DIPLOMA`, `SUPPORTING_DOCUMENT`, `PHOTO`), `description` and `status` (`PENDING`, `VERIFIED`, `REJECTED`); `documents` has no type or description column and its `processing_status` has six other values. Applied in 3.1.1.
3. Allowed formats: the dictionary and `ck_documents_file_type` allow PDF, JPG, JPEG, PNG, WEBP; `openapi.yml` and the document state machine name PDF, JPG, PNG; the download response lists no `image/webp`. Applied in 3.1.1.
4. The roadmap cites `THREAT_MODEL.md T-12` for virus scanning; the threat model has no T-numbered threats and no upload threat. A file-upload scenario (STRIDE: tampering, DoS, malicious content) is added to the threat model with 3.1.1. Applied in 3.1.1.
5. The document state machine uses `UPLOADING`, `UPLOADED`, `PROCESSED` and an 80 % threshold; the dictionary uses `processing_status` values and 0.7. Upload uses the dictionary values; the diagram is redrawn when OCR is planned. Applied in 3.1.1; the diagram was redrawn from `DocumentProcessingStatus` in the documentation sync of 2026-12-05.
6. `documents.storage_url` holds a pre-signed URL; downloads go through the API so every read is authorised and audited, and the column stays empty. Applied in 3.1.1.
7. The roadmap cites ADR-020 for the storage backend; ADR-021 supersedes it for the defense (MinIO in Compose). Applied in 3.1.1.

## Technical notes

- No S3 client is on the backend classpath and `application.yaml` has no storage properties; the environment variables `STORAGE_S3_ENDPOINT`, `STORAGE_S3_ACCESS_KEY`, `STORAGE_S3_SECRET_KEY` are already passed by both Compose files.
- Request body limits: Spring multipart defaults to 1 MB and the frontend nginx has no `client_max_body_size` (default 1 MB); both must allow 10 MB plus the multipart overhead, and the production reverse proxy as well.
- `fk_documents_awards` cascades on delete, so deleting a draft removes the rows but not the objects; object removal follows the row deletion after commit, with a sweep for leftovers.
- `trg_documents_audit` (V013) already writes `audit_logs` rows for every insert, update and delete of `documents`; downloads are reads and need an application audit entry.
- Integration tests run MinIO through TestContainers next to PostgreSQL and Redis.
- The GDPR export (1.3.3) lists document metadata with `api_path`; the download endpoint makes that link work.
- Epic refactor sweep (2026-10-05), applied in `refactor(epic-03)`: one `too-many-requests` problem with `Retry-After` for every throttle, `RequestThrottle` moved to `common/limit`, `maxSize` in the multipart 413, shared document test helpers (`support/DocumentApi`) and problem prefix, seed accounts and passwords exported from the E2E helpers, document E2E tests on fresh accounts, `readProblem` reused in the documents section. Left for later: typed not-found problems for awards, users and delegations (`about:blank` today, an API contract change); upload limits served by the API instead of constants in the frontend; the login page brand colours copied from the frontend brand files (one source or a comparison test).
- Refactor sweep leftovers (Feature 3.1 validation): one stream-opening helper for `DocumentUpload`, `ObjectStorage` and `MalwareScreening`; `DocumentEndpointsTest` belongs under `document/controller` with its base class in `support/`.

- Refactor sweep (Feature 3.2 validation), applied with 3.2.7 (same package, one gate): the per-field review mark
  follows `app.ocr.threshold`, unused `IssuerMatcher.Issuer.inTitle()` removed, `FieldBench` on a fixed clock. Left:
  extractor limits and field names repeat `AwardInputRules` and `FieldExtractor` (a shared constant would make
  `document.dto` depend on `document.service`); extraction fill out of the 1 237-line `award-form.component.ts`
  into a helper; one status map instead of four status sets in `award-extraction.ts`; fake timers for the
  suggestion wait in `award-form.component.spec.ts`; shared fixtures for `FieldExtractor` and `AwardOwnership`; one
  NFC-and-spaces helper in `common` for `CorrectionRecorder`, `PersonRules` and `ImportDuplicates`.
- Refactor sweep (Feature 3.3 validation), applied in #621: `FieldFlagsRequest` copies its list, one
  NFC-and-spaces collapse in `SimilarityUtils` for `CorrectionRecorder`. Left: `FieldExtractor.title()` split
  (about 50 lines, `kind` looked up twice); an `aliasStandsFor` helper in `DocumentCheck.equal()`;
  `DocumentCheck.Reading` folded into `ReadField`; `ReviewListComponent.decided()` summary as a pure function; one
  decision-dialog opener for list and queue; `review-list.component.ts` (519 lines) split into batch bar, summary
  and filters; shared award and document fixtures across about 8 backend test classes.
- Epic refactor sweep (2026-12-05, Features 3.2 to 3.4 together), applied in `refactor(epic-03)`: one binomial
  distribution function in `common.StatisticsUtils` for the analytics tests and Learn-then-Test (two copies with
  swapped argument orders before); the model job lock keys in `common.AdvisoryLockUtils`, used by the stores and
  their concurrency tests. Fix-story candidates: the award form marks a field for review by the raw confidence
  against 0.7 while the review pane uses the calibrated probability against the threshold in force, and the
  document status follows a third rule; the kind class `dyplom` reaches the Ukrainian title as "Dyplom" (kind
  words kept in four lists with no test tying them); marking a field while a colleague holds the request shows a
  generic error instead of `request-claimed`. Left: the duplicate model file and the stored fits are not checked
  like the field and kind models (version, row lengths; an unreadable file stops the start), and a fit is not
  audited; one shared fake OCR engine context for the OCR integration and functional tests (about five extra
  Spring contexts); `ml/`: one Platt fit, report paths and section headings in `common.py`.
- Validation findings left open (Feature 3.3): see the PRD §Validation (concurrent marks, badge with a document
  still being read or supporting documents only, marks across a new reading, live pane check against the stored
  chip, hyphenated surnames).
- Validation findings left open (Feature 3.2): the extraction read is not audited (downloads are); a document
  `PROCESSING` during each of three restarts uses all attempts and ends `FAILED`; a reading that ends after the
  submission gets no outcome and teaches nothing.

## Risks

Risks of 2026-10-02 (kept for the record): 1. ClamAV memory on a small server; 2. the US-003 phone target without OCR; 3. AI parsing claims unproven until 3.2 and 3.3.

Current risks (2026-12-05):

1. Memory: ClamAV (2.9 GB limit) and the OCR engine (768 MB) together with the rest of the stack fill about 6.8 GB of the 8 GB demo instance (ADR-021 addendum 2026-12-05); Elasticsearch was not deployed (ADR-007).
2. Small real set: the field model, the shipped threshold counts and the kind classifier rest on 206 real documents of 8 persons, two of them holding 81 % of the rows (`docs/ml/MODEL_REPORT.md`); the threshold guarantee holds only for documents like the marked ones, so the shipped counts are replaced by reviewer marks once 200 documents are marked.
3. Open findings: the reading is not audited (downloads are); the threshold and the marks are not tied to a model version (design question of 3.4); concurrent marks and a badge on a document still being read (PRD 3.3 §Validation).

## Quick links

- [User stories US-006, US-007](../requirements/USER_STORIES.md#us-006-intelligent-document-parsing)
- [Data dictionary § documents](../database/DATA_DICTIONARY.md#23-entity-documents)
- [Document state machine](../diagrams/uml/state-machine-document.puml)
- [Award submission data flow](../diagrams/data-flow/dfd-level2-award-submission.puml)
- [OpenAPI](../api/openapi.yml)
- [Security architecture](../security/SECURITY_ARCHITECTURE.md) · [Threat model](../security/THREAT_MODEL.md)
- [ADR-021 Deployment target](../architecture/adr/ADR-021-Deployment-Target.md)

# Feature 3.3: Confidence scoring and manual review

> **Epic**: 3 Document Processing & Parsing (SCRUM-34) · **Tracker**: `docs/epics/EPIC-03-DOCUMENT-PROCESSING-STATUS.md`
> **Sprint**: 12 to 13 (2026-11-30 to 2026-12-13) · **Points**: 25
> **Status**: Approved 2026-11-30
> **Author**: Stefan Kostyk
> **Governing docs**: roadmap § Feature 3.3, US-007 (scores per field, low confidence first, fields to verify, bulk
> approval, feedback, thresholds adjusted from flagged errors, queue < 2 s), Feature 3.2 PRD (§7 D4, D5, D9,
> §8.3 `parsed_metadata`, AC-3.5 no-go, §Validation findings), ADR-025 (engine), ADR-022 (extraction), Feature
> 4.1 (queue, batch decisions, «Документи перевірено»), `DATA_DICTIONARY.md` §2.3 `documents`, `awards`

## 1. Problem and personas

Feature 3.2 reads certificates and fills the owner's draft, but the reviewer still compares every award with its
scan by hand: the queue pane shows the document and a manual checklist («Назва й дата збігаються»), nothing says
whether the submitted title, issuer and date are what the document says. The reading itself misses the target on
stamped and script-font certificates (AC-3.5: 64 % against 70 %; stamped scans 42 %).

- **Alina, faculty secretary** (US-007): reviews dozens of awards a week; wants the awards whose fields disagree
  with the document first, sees per field what was read and how sure the reading is, approves the matching ones
  together and marks a field the reading got wrong.
- **Anastasia, lecturer** (US-006): gets more fields filled correctly from stamped and skewed scans.
- **System administrator**: sees the per-field thresholds the reviewer marks produced.

## 2. Scope

**In**
- Engine preprocessing: deskew and contrast for raster pages, kept only on a bench go (3.3.1).
- Extraction rules for script-font titles and stamp words, bench rerun for AC-3.5 (3.3.2).
- A document check of each submitted award against its read certificates and diplomas, per field and per award,
  stored for the queue; queue filter and order by it (3.3.3).
- The check in the queue pane, per-field marks «Розпізнано неправильно», documents `VERIFIED` on an approval with
  «Документи перевірено» (3.3.4).
- Bulk approval of the matching awards through the existing batch decision (3.3.5).
- Per-field thresholds computed nightly from the reviewers' marks, never below 0.7 (3.3.6).

**Out**
- Model training, a second engine, PaddleOCR or a cloud OCR (ADR-025; a no-go in 3.3.1 records the gap instead).
- Comparison of descriptions (free text; the owner may write more than the certificate says) and of English fields.
- Owner corrections (3.2 `outcome`) as calibration data: owners also correct by preference; listed in §7 D6.
- An admin screen for thresholds (API and the accuracy guide only); manual threshold overrides.
- Auditing the reading of the extraction (3.2 finding 7) and the three-restarts case (finding 6): tracker notes.

## 3. Stories

| # | Story | Pts | Parallel | Depends on |
|---|-------|-----|----------|------------|
| 3.3.1 | Deskew and contrast in the OCR engine | 5 | no | - |
| 3.3.2 | Script-font titles and stamp words in the extraction | 3 | no | 3.3.1 |
| 3.3.3 | Document check of submitted awards in the queue | 5 | no | - |
| 3.3.4 | Document check in the review pane with reviewer marks | 5 | no | 3.3.3 |
| 3.3.5 | Bulk approval of awards that match their documents | 2 | no | 3.3.4 |
| 3.3.6 | Per-field thresholds from reviewer marks | 5 | no | 3.3.4 |

Order 3.3.1 → 3.3.6. 3.3.1 and 3.3.2 change the engine and the extractor only; 3.3.3 to 3.3.6 work on whatever
the readings are, so a no-go in 3.3.1 does not stop the feature.

## 4. Acceptance criteria

### 3.3.1 Deskew and contrast in the OCR engine (SCRUM-212)

- **AC-1.1** (Deskew) Given a raster page (an image or a rendered PDF page) skewed by up to 15°, when the engine
  reads it, then it estimates the angle on a downscaled grayscale copy (projection profile, 0.5° steps), rotates
  the page by it when it exceeds 0.5°, and Tesseract reads the straightened page; a text layer is never touched.
- **AC-1.2** (Contrast) Given a raster page with a narrow gray range (a faded scan, a photo in poor light), then
  the engine stretches the 1st to the 99th percentile of gray to the full range before reading; a page already
  using the full range is unchanged.
- **AC-1.3** (Limits) Given any input, then preprocessing runs inside the 25 s deadline and the existing pixel and
  memory limits, adds at most 1.5 s at p95 to a one-page image, and a failure in it falls back to reading the page
  as it came (logged, never a failed reading).
- **AC-1.4** (Bench go/no-go) Given `tools/ocr-bench.ps1` and the rotated set extended with 5°, 10° and 15°
  documents, when it runs with and without preprocessing, then the report shows CER per condition for both; **go**
  when the stamped-scan median CER improves, no condition's median gets worse by more than 0.5 points, and p95 for
  two-page PDFs stays under 5 s. On no-go the switch `OCR_PREPROCESS` stays off by default and the result is
  recorded.

### 3.3.2 Script-font titles and stamp words in the extraction (SCRUM-213)

- **AC-2.1** (Kind words) Given a recognised line within the top third of the first page whose letters, after the
  look-alike fold, are within edit distance 2 of a kind word (ГРАМОТА, ДИПЛОМ, ПОДЯКА, СЕРТИФІКАТ, ПОСВІДЧЕННЯ,
  ВІДЗНАКА; at least 5 letters), then it counts as the kind line for the title, with the title confidence capped
  at 0.75 (a guessed kind word is marked for review).
- **AC-2.2** (Stamp words) Given the all-caps fallback for the title, then lines from the stamp lexicon (ПЕЧАТКА,
  М.П., «Для документів», «Ідентифікаційний код», ЄДРПОУ and lines of digits) are never chosen; `stamped-scan.jpg`
  no longer gets the title «Печатка».
- **AC-2.3** (Partial date) Given a date whose year is unreadable, then no `awardDate` is suggested (a day and a
  month alone are never completed with a guessed year).
- **AC-2.4** (Bench) `tools/ocr-bench.ps1 -Fields` is rerun after 3.3.2; AC-3.5 of Feature 3.2 records the new
  share against 70 % (go or a recorded no-go with the per-condition figures).

### 3.3.3 Document check of submitted awards in the queue (SCRUM-214)

- **AC-3.1** (Per field) Given an award submitted with at least one `CERTIFICATE` or `DIPLOMA` that was read, then
  for `titleUk`, `awardingOrganization` and `awardDate` the check is `MATCH` when the submitted value equals the
  read value under the comparison of the 3.2 outcome (`CorrectionRecorder`: NFC, case, spaces, quotes; an issuer
  alias counts as equal when it names a known issuer, and an owner's own alias only when it names the issuer the
  recognised text names, so an owner's vote cannot turn a different issuer into a match) and the reading's confidence is at or above the field's threshold; `LOW` when it equals
  but below the threshold; `DIFFERS` when it does not equal; `NOT_FOUND` when no document read that field. With
  several documents the best matching reading counts.
- **AC-3.2** (Per award) Then the award's `document_check` is `MATCHES` when all three fields are `MATCH`; `CHECK`
  when any is `DIFFERS`, `LOW` or `NOT_FOUND`, or every certificate and diploma ended `FAILED`; `PENDING` while any
  of them is `PENDING` or `PROCESSING`; null when the award has no certificate or diploma. `document_confidence` is
  the lowest confidence among the compared fields (null without a reading).
- **AC-3.3** (When) The check is computed at submission and resubmission, when a reading of a document of an award
  with an open request finishes, and by the nightly threshold job (3.3.6); never while the award is a draft. A
  reading that finishes after the submission thus moves the award from `PENDING` to its result.
- **AC-3.4** (Queue) Given `GET /reviews`, then every item carries `documentCheck` and `documentConfidence`;
  `check=MATCHES|CHECK|PENDING|NONE` filters (`NONE` = null); `order=check` sorts `CHECK` first by
  `documentConfidence` ascending, then `PENDING`, null, `MATCHES`, each by deadline; without `order` the order stays
  the deadline. An unknown value answers 400 `invalid-parameter`.
- **AC-3.5** (Queue UI) Given the queue at `/reviews`, then each row shows a chip «Збігається з документом»,
  «Перевірте поля», «Документ читається» (pending) or nothing; a filter «Перевірка документа» with the four values and
  an order switch «Спершу ті, що треба перевірити» next to «спершу найдавніші»; both kept in the URL.
- **AC-3.6** (Speed) Given 500 open requests in the caller's reach, then the first queue page with `order=check`
  answers in under 2 s at p95 on the local stack (US-007 DoD).

### 3.3.4 Document check in the review pane with reviewer marks (SCRUM-215)

- **AC-4.1** (Check answer) Given a reader of the award, when it calls `GET /awards/{id}/document-check`, then 200
  `DocumentCheck {check, confidence, recipientNamed, fields[]}` with per field `{field, awardValue, readValue,
  confidence, threshold, result, documentId, flagged}`; 404 `not-found` for a non-reader; a draft answers `check`
  null and no fields. The recognised text is not in the answer (3.2 D9).
- **AC-4.2** (Recipient named) Then `recipientNamed` is true when the recipient's surname stem (the surname minus
  its last two letters, at least 4 letters, folded) starts a word of a read document's text, false when the text
  has none, null without text; it is shown, never part of `check` (declension, initials).
- **AC-4.3** (Pane) Given the queue pane of a request with a reading, then a block «Перевірка документа» lists the
  three fields with the award value, the read value, «Розпізнано · NN %» and the result (✓ збігається / ≠ інакше в
  документі / низька впевненість / не знайдено), the recipient line, and ticks «Назва й дата збігаються» of the
  checklist when the award is `MATCHES`; values that differ are highlighted, not only by colour.
- **AC-4.4** (Mark) Given a caller who may decide the open request at its level, when it sends `PUT
  /documents/{id}/field-flags` with `{fields: [...]}` (fields that document read), then `ocr_field_reviews` holds
  one `flagged` row per named field (the reading's confidence, the caller, the time) and rows of fields no longer
  named are removed; 200 with the document's flags. 403 for a reader who may not decide, 404 for a non-reader, 409
  `request-closed` when no request is open at the caller's level, 422 `validation-failed` for a field the document
  did not read.
- **AC-4.5** (Verified) Given an approval with `verified: true` (single or batch), then in the same transaction
  every `COMPLETED` or `MANUAL_REVIEW` certificate and diploma of the award becomes `VERIFIED` and every read field
  without a row gets an unflagged `ocr_field_reviews` row; an approval without `verified` changes neither.
- **AC-4.6** (Privacy) `ocr_field_reviews` holds no content (field name, confidence, flag); rows go with the
  document (cascade), the reviewer becomes null when the account is erased; the caller's own marks are in `GET
  /users/me/export` (format 1.11, `ocr_field_reviews {field, flagged, reviewed_at}`).

### 3.3.5 Bulk approval of awards that match their documents (SCRUM-216)

- **AC-5.1** (Select matching) Given the queue filtered by `check=MATCHES`, when the reviewer uses «Вибрати всі на
  сторінці» and «Затвердити (N)», then the batch dialog offers «Документи перевірено» ticked by default and the
  existing `POST /reviews/decisions` runs with `verified: true`; results per item as in 4.1.4.
- **AC-5.2** (Changed meanwhile) Given an item whose award left `MATCHES` after the page loaded (a reading or the
  nightly job), then the batch still decides it (the reviewer chose it) and the result list names it «Перевірка
  документа змінилася» as a note, not a failure.
- **AC-5.3** (Verified documents) Given a batch approval with `verified: true`, then AC-4.5 holds for every `DONE`
  item and none for a `FAILED` one.

### 3.3.6 Per-field thresholds from reviewer marks (SCRUM-217)

- **AC-6.1** (Rule) Given the `ocr_field_reviews` rows of the last 180 days for a field, when the job runs, then
  the field's threshold is the smallest t of 0.70, 0.75, …, 0.95 for which the flagged share among rows with
  confidence ≥ t is at most 5 %, or 0.95 when none qualifies; with fewer than 30 rows at ≥ 0.70 it stays 0.70.
  Never below `app.ocr.threshold`.
- **AC-6.2** (Job) The job runs at `APP_OCR_CALIBRATION_CRON` (default `0 0 5 * * *`, Europe/Kyiv, outside the
  03:00-04:00 DST hour), writes `ocr_field_thresholds` (threshold, rows, flagged, computed_at), recomputes the
  document check of awards with an open request when a threshold changed, and writes one audit row
  `OCR_THRESHOLDS_COMPUTED` with the changed fields (old → new).
- **AC-6.3** (Use) Given a stored threshold, then new readings use it for `needsReview` per field and for
  `MANUAL_REVIEW` (a field below its own threshold), and the document check uses it; older readings keep their
  status.
- **AC-6.4** (Visibility) Given a system administrator, when it calls `GET /ocr/thresholds`, then 200 with
  per field `{field, threshold, reviews, flagged, computedAt}`; 403 for anyone else.

## 5. Edge cases

| Case | Expected | AC |
|------|----------|----|
| Page skewed more than 15° or upside down | read as it came, no rotation guessed | 1.1 |
| Blank or uniform page | no deskew, no stretch, same answer as before | 1.1, 1.2 |
| Preprocessing throws on a hostile image | page read unprocessed; limits unchanged | 1.3 |
| Kind word guessed from a body line («грамотами») | only the top third, whole line ≤ 3 words | 2.1 |
| Award with a certificate still `PROCESSING` at submission | `PENDING`, later its result | 3.2, 3.3 |
| Award with only `SUPPORTING_DOCUMENT` files | `document_check` null, no block in the pane | 3.2, 4.3 |
| Two certificates, one matches, one differs | best matching reading counts → `MATCH` | 3.1 |
| Award has an English title only, the reading has a Ukrainian one | `titleUk` `DIFFERS` (empty against read) | 3.1 |
| NFD title from a pasted macOS text | NFC before compare (same as 3.2 outcome) | 3.1 |
| Award returned, document removed, resubmitted | recomputed at resubmission; marks of the removed document gone | 3.3, 4.6 |
| Mark sent from a stale pane after another reviewer decided | 409 `request-closed` | 4.4 |
| Mark by a reviewer whose role was revoked mid-flow | 403 on the next mark; the pane reloads to the denied state | 4.4 |
| Same mark sent twice | idempotent, one row | 4.4 |
| Batch mixes matching and checked awards | all decided; notes for changed checks | 5.1, 5.2 |
| Fewer than 30 marks for a field | threshold 0.70 | 6.1 |
| Job runs twice (two instances, a restart) | same result; one audit row per changed run | 6.2 |
| Erased reviewer | rows kept with reviewer null; thresholds unchanged | 4.6 |

## 6. Dependencies

**Tables**: `documents` (V006, V056: `parsed_metadata`, `confidence_score`, `processing_status` incl.
`VERIFIED`); `awards` (new `document_check`, `document_confidence`); new `ocr_field_reviews`,
`ocr_field_thresholds`; `award_requests`, `review_decisions` (Epic 4).

**Endpoints**: changed `GET /reviews` (3.3.3), `POST /awards/{id}/decisions` and `POST /reviews/decisions` (3.3.4
side effects), `GET /users/me/export` (1.11); new `GET /awards/{id}/document-check`, `PUT
/documents/{id}/field-flags` (3.3.4), `GET /ocr/thresholds` (3.3.6).

**Services**: `ocr/` `CertificateReader` (preprocessing step), `FieldExtractor`, `CorrectionRecorder` (shared
comparison), new `DocumentCheck` service (award package boundary: called from submission and the reading
listener), `ReviewQueue`/`ReviewSpecifications`, the decision service, a calibration job.

**Frontend**: `review-queue` (chip, filter, order, pane block, marks, checklist tick), batch dialog, i18n uk/en.

**External**: none new; the engine image gets no new package (preprocessing is Java in the wrapper).

## 7. Technical decisions

Inherited: engine and port (ADR-025), threshold 0.7 base (3.2 D4), aliases as learning (3.2 D5), the text stays
out of every API answer (3.2 D9), batch decisions per item (4.1.4), reviewer rule (4.1.1), nightly jobs in
Europe/Kyiv outside the DST hour.

Proposed deviations:
- **D1** Preprocessing in Java inside the wrapper (ImageIO, projection-profile deskew), not ImageMagick or
  unpaper: no new native package in the engine image (ImageMagick's parser history), testable with the gate, and
  it already runs in the container that parses untrusted files. A switch `OCR_PREPROCESS` keeps a no-go reversible.
- **D2** Feature 3.3 takes the accuracy work carried from 3.2 (3.3.1, 3.3.2) besides US-007, so 25 points against
  the 8 of US-007; the roadmap's "confidence scoring algorithm" is 3.3.6 plus the 3.2 scoring already shipped.
- **D3** The check is stored on `awards` (`document_check`, `document_confidence`) and computed in Java at the
  events of AC-3.3, not in SQL at query time: the queue can filter and sort by it in one indexed query (< 2 s), and
  the comparison has one implementation shared with the 3.2 outcome, so the chip and the pane never disagree.
- **D4** The default queue order stays the deadline (escalation and overdue notices depend on it); "low
  confidence first" (US-007) is the opt-in `order=check`, kept in the URL so a reviewer can make it their link.
- **D5** Reviewer feedback is a per-field mark «Розпізнано неправильно» stored as `ocr_field_reviews`; with the
  unflagged rows written on «Документи перевірено» it gives both errors and confirmations for calibration.
- **D6** "Adjusts thresholds appropriately" (US-007) is a nightly per-field threshold from reviewer marks only
  (AC-6.1): raised where high-confidence readings were wrong, back down when newer marks show they are right; never
  below 0.7. Owner corrections are not used (they include preference edits).
- **D7** `VERIFIED` (reserved in 3.2) is set by an approval with «Документи перевірено», the badge the queue
  already has; no separate "verify document" action.
- **D8** The recipient-name line is informative only (Ukrainian declension: «Іваненку Петру»), never part of the
  award check.

## 8. Contract

### 8.1 OpenAPI changes

Written in this PRD's PR, `x-status: planned`:
- `GET /reviews` (3.3.3): query `check` enum `[MATCHES, CHECK, PENDING, NONE]`, `order` enum `[deadline, check]`
  default `deadline`; `ReviewItem` gains `documentCheck` (`DocumentCheckStatus` enum `[MATCHES, CHECK, PENDING]`,
  nullable) and `documentConfidence` (number 0-1, nullable); 400 names `check` or `order`.
- `GET /awards/{id}/document-check` (3.3.4): 200 `DocumentCheck {awardId, check: DocumentCheckStatus nullable,
  confidence nullable, recipientNamed: boolean nullable, fields: [DocumentCheckField]}`; `DocumentCheckField
  {field: enum [titleUk, awardingOrganization, awardDate], awardValue nullable, readValue nullable, confidence
  nullable, threshold, result: enum [MATCH, LOW, DIFFERS, NOT_FOUND], documentId nullable, flagged: boolean}`;
  401; 404 `not-found`.
- `PUT /documents/{id}/field-flags` (3.3.4): body `FieldFlags {fields: [enum titleUk, descriptionUk,
  awardingOrganization, awardDate], maxItems 4, uniqueItems}`; 200 `FieldFlags`; 401; 403; 404 `not-found`; 409
  `request-closed`; 422 `validation-failed` (`fields` `not-read`).
- `POST /awards/{id}/decisions`, `POST /reviews/decisions` (3.3.4): description gains the `VERIFIED` and
  `ocr_field_reviews` side effect of `verified: true`.
- `GET /ocr/thresholds` (3.3.6): 200 array `OcrFieldThreshold {field, threshold, reviews, flagged,
  computedAt nullable}`; 401; 403.
- `GET /users/me/export` (3.3.4): format 1.11, `ocr_field_reviews`.

### 8.2 Migrations

- **V059__award_document_check.sql** (3.3.3): `awards.document_check VARCHAR(10) NULL` CK `MATCHES`, `CHECK`,
  `PENDING`; `awards.document_confidence NUMERIC(5,4) NULL` CK 0-1; index `ix_awards_document_check
  (document_check, document_confidence)`. Existing awards with an open request are computed by the application at
  start once (a one-off runner keyed on a null check and an open request), not in SQL.
- **V060__ocr_field_reviews.sql** (3.3.4): `ocr_field_reviews (review_id BIGSERIAL PK, document_id BIGINT NOT NULL
  FK→documents ON DELETE CASCADE, field VARCHAR(30) NOT NULL CK the four fields, confidence NUMERIC(5,4) NOT NULL,
  flagged BOOLEAN NOT NULL, reviewer_id BIGINT NULL FK→users ON DELETE SET NULL, reviewed_at TIMESTAMPTZ NOT NULL
  DEFAULT now())`, `UNIQUE (document_id, field)`, index `(field, reviewed_at)`.
- **V061__ocr_field_thresholds.sql** (3.3.6): `ocr_field_thresholds (field VARCHAR(30) PK CK the four fields,
  threshold NUMERIC(3,2) NOT NULL CK 0.70-0.95, reviews INTEGER NOT NULL, flagged INTEGER NOT NULL, computed_at
  TIMESTAMPTZ NOT NULL)`; no seed rows (absent = `app.ocr.threshold`).

### 8.3 Configuration

`OCR_PREPROCESS` (engine, default `true` after the 3.3.1 go; `false` reads pages as they came), `APP_OCR_CALIBRATION_CRON` (`0 0 5 * * *`), window 180 days,
minimum 30 rows, error share 5 % as `app.ocr.calibration.*`.

## 9. Test plan

| AC | Unit | IT | FT | E2E |
|----|------|----|----|-----|
| 1.1-1.3 | `Deskew`, `ContrastStretch` on generated rotated and faded images; fallback on a throwing step | engine read of a rotated sample | - | - |
| 1.4 | - | bench (outside the gate) | - | - |
| 2.1-2.3 | `FieldExtractorTest` kind words, stamp lexicon, partial date | - | - | - |
| 2.4 | `FieldBench` | - | - | - |
| 3.1-3.3 | `DocumentCheckTest` per result, several documents, NFD | submission and late reading set the column (WireMock engine) | - | - |
| 3.4, 3.6 | - | `ReviewQueue` filter and order on Testcontainers; 500-request timing | `/reviews?check=&order=` 200/400 | - |
| 3.5 | component spec | - | - | queue chip, filter, order in URL |
| 4.1, 4.2 | recipient stem | - | document-check 200/404, no text key | - |
| 4.3 | component spec | - | - | pane block, checklist tick |
| 4.4 | - | flags upsert and removal | 200/403/404/409/422 | mark a field |
| 4.5, 5.3 | - | approval with/without `verified` | single and batch | - |
| 4.6 | - | cascade and erasure | export 1.11 | - |
| 5.1, 5.2 | dialog spec | - | - | bulk approve matching |
| 6.1, 6.2 | `ThresholdRule` table of cases | job writes table, audit, recheck | - | - |
| 6.3 | extractor with a stored threshold | - | - | - |
| 6.4 | - | - | 200/403 | - |

## 10. Manual verification

Preconditions: `docker compose up -d --build` from `develop` with the feature merged (includes `ocr`), dev seed,
accounts `lecturer.fmi` (owner), `secretary.fmi` and `secretary2.fmi` (level 1 reviewers of ФМІ), `dean.fmi`,
`admin@chnu.edu.ua` with the seed password; samples from `.\tools\ocr-bench.ps1 -Export build\ocr-samples`;
Chrome at `http://localhost`. For step 9 `APP_OCR_CALIBRATION_CRON` set to a minute ahead and
`app.ocr.calibration.min-reviews` = 3.

1. `.\tools\ocr-bench.ps1` (default `-Preprocess Compare`: one engine without, one with `OCR_PREPROCESS`, about
   30 min). Expected: `build/ocr-bench.md` with a table per engine (four conditions, the fourth «Scan skewed by 5,
   10 or 15°»), the comparison table and the AC-1.4 go/no-go line; skewed documents read better with
   preprocessing. `-Export` also writes `skewed-10.jpg`; uploading it with the default switch gives prefilled
   fields like `scan.png`. (AC-1.1-1.4)

   Bench of 3.3.1 (2026-11-30, 96 documents per engine, 1 CPU, 768 MB): median CER without and with
   preprocessing scan 1.4 % → 1.2 %, stamped scan 7.8 % → 6.8 %, photo 1.7 % → 1.4 %, skewed 5/10/15° 29.4 % →
   1.2 % (worst 96.7 % → 10.3 %); two-page PDFs p95 3.6 s → 4.1 s; no failed reading. AC-1.4: **go**, so
   `OCR_PREPROCESS` defaults to `true`.
2. `.\tools\ocr-bench.ps1 -Fields`. Expected: the field share and per-condition figures; `stamped-scan.jpg` never
   titled «Печатка». (AC-2.1-2.4)

   Bench of 3.3.2 (2026-12-01, 96 documents, preprocessing on): **go**, 76 % of documents reach 0.9 (scan 75 %,
   stamped 54 %, photo 83 %, skewed 92 %; exact match title 88 %, issuer 96 %, date 86 %); 71 % on the same
   readings with the 3.3.1 extractor. In the unit tests a misread kind word («ФИТЛОМ») gives the title «Диплом» at 75 %.
3. As `lecturer.fmi` submit three awards: A from `scan.png` with the filled fields kept; B from `scan.png` with the
   issuer changed; C with only a supporting document. psql `select award_id, document_check, document_confidence
   from awards where award_id in (…)`. Expected: A `MATCHES`, B `CHECK`, C null. Then submit D from `scan.png` with
   the OCR engine stopped (`docker compose stop ocr`): `PENDING`; start the engine and wait for the retry: D
   `MATCHES`. As `secretary.fmi` correct B's issuer back to the document's: B `MATCHES`. (AC-3.1-3.3)
4. As `secretary.fmi` open `/reviews`. Expected: A «Збігається з документом», B «Перевірте поля», C no chip; filter
   «Перевірка документа» = «Перевірте поля» shows B only; «Спершу ті, що треба перевірити» puts B first; reload keeps
   both. (AC-3.4, AC-3.5)
5. Select B. Expected: block «Перевірка документа» with the issuer row «≠ інакше в документі», title and date ✓,
   recipient line; `GET /awards/{B}/document-check` has no `text`. Select A: «Назва й дата збігаються» ticked.
   (AC-4.1-4.3)
6. On B mark the title «Розпізнано неправильно», then unmark, then mark again; psql `ocr_field_reviews` for B's
   document. Expected: one flagged row for `titleUk`. (AC-4.4)
7. Filter «Збігається з документом», «Вибрати всі на сторінці», «Затвердити (N)» with «Документи перевірено».
   Expected: all `DONE`; A's document `VERIFIED`, unflagged rows for its read fields. (AC-5.1, AC-5.3, AC-4.5)
8. `GET /users/me/export` as `secretary.fmi`. Expected: format 1.11 with its `ocr_field_reviews`. (AC-4.6)
9. Seed four flagged `titleUk` rows at confidence 0.9 (psql), wait for the job. Expected: `ocr_field_thresholds`
   `titleUk` 0.95, audit row `OCR_THRESHOLDS_COMPUTED`, B rechecked; `GET /ocr/thresholds` as admin 200, as
   `secretary.fmi` 403. (AC-6.1-6.4)
10. 500 open requests seeded with psql (`generate_series` copies of award A, as the IT does) and `order=check`:
    p95 of 20 calls of the first page under 2 s. (AC-3.6)

### Detours

- D1 Open `/reviews?check=CHECK&order=check` directly after sign-in. Expected: filter and order applied.
- D2 Submit an award while the engine is stopped. Expected: `PENDING` chip; after the engine starts and the reading
  finishes, the chip changes on reload without resubmission.
- D3 Restart the backend between marking a field and approving. Expected: the mark kept; the approval adds rows
  only for the unmarked fields.
- D4 Session expired in an open pane, then mark a field. Expected: sign-in, the mark not stored, nothing half-done.
- D5 Two reviewers (`secretary.fmi`, `secretary2.fmi`) on B: the first approves, the second then marks a field
  from the stale pane. Expected: 409 «Розгляд уже завершено», pane reloads.
- D6 Back after a batch approval and approve again. Expected: items `FAILED` `request-closed`, documents unchanged.
- D7 Hidden in state: on a draft, a returned award and an approved award the pane shows no marks and `PUT
  /documents/{id}/field-flags` answers 409 `request-closed`; the owner calling it answers 403.
- D8 Revoked mid-flow: with B's pane open, `admin` removes `secretary.fmi`'s faculty secretary role. Expected: the
  next mark 401/403 and the pane goes to the denied state; `secretary2.fmi` can still mark and decide B.
- D9 Hidden in state for the filter: `check=NONE` with only supporting documents; `check=FOO` answers 400.
- D10 A title pasted in NFD as the award title equal to the reading. Expected: `MATCH`.
- D11 DST: the default `0 0 5 * * *` and the `docker-compose.yaml` value lie outside 03:00-04:00 Kyiv, so the job
  runs once on 2027-03-28 and 2027-10-31 (scheduler unit test with `CronExpression.next` over both days); running
  it twice in a day gives the same thresholds and no second audit row.

## 11. Risks

| Risk | Likelihood | Impact | Mitigation |
|------|-----------|--------|------------|
| Deskew helps stamped scans and hurts clean ones | Medium | Medium | bench go/no-go per condition, switch off on no-go |
| AC-3.5 stays below 70 % | High | Medium | recorded honestly; the reviewer check does not depend on it |
| Few reviewer marks, so thresholds never move | High | Low | minimum 30 rows; the rule and bench documented as a method |
| A wrong `MATCHES` leads to a careless bulk approval | Low | High | `MATCHES` needs all three fields at threshold; the reviewer still chooses the items; marks raise thresholds |
| Queue slower with the new order | Low | Medium | stored column with index, 500-request timing in the IT |
| Running past the defense (~2026-12-15) | Medium | Low | 3.3.3 and 3.3.4 first carry the reviewer story |

## 12. Definition of Done

- `.\tools\gate.ps1` green incl. `ocr/`: unit, IT, FT, JaCoCo ≥ 85 %, Checkstyle, PMD, SpotBugs 0, frontend lint and
  tests; Playwright for 3.3.3 to 3.3.5.
- Bench results for 3.3.1 and 3.3.2 recorded in §10; AC-3.5 of 3.2 updated.
- Screenshots of the queue chip and the pane block at 360 and 1280 px, light and dark, uk and en; axe 0.
- Docs in the story that changes them: `openapi.yml` (`x-status: implemented`), `DATA_DICTIONARY.md` (`awards`,
  the two tables, audit action), ADR-025 addendum (preprocessing), `state-machine-document.puml` (`VERIFIED`), the
  export format note, a reviewer section in `docs/user/USER_GUIDE.md` and an accuracy and thresholds section in
  `docs/user/ADMIN_GUIDE.md` (US-007 DoD),
  `CHANGELOG.md [Unreleased]`, the epic tracker and `BACKLOG.md`.

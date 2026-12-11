# Feature 3.4: Recognition decision models

> **Epic**: 3 Document Processing & Parsing (SCRUM-34) · **Tracker**: `docs/epics/EPIC-03-DOCUMENT-PROCESSING-STATUS.md`
> **Sprint**: 12 to 13 (2026-12-02 to 2026-12-13) · **Points**: 30
> **Status**: Done 2026-12-05 (validated and manual run of §10 on 2026-12-05; fixes 3.4.11 and 3.4.12)
> **Author**: Stefan Kostyk
> **Governing docs**: US-006 (suggestions, learning), US-007 (confidence per field, bulk approval, thresholds from
> flagged errors), Feature 3.2 PRD (§7 D4 threshold 0.7, D5 aliases, D9 text never in an answer, §8.3
> `parsed_metadata`), Feature 3.3 PRD (AC-3.1 comparison, AC-4.4 reviewer marks, AC-4.5 `verified`, 3.3.6 replaced
> here), Feature 2.x duplicate check (`DuplicateFinder`, problem `award-possible-duplicate`), ADR-025 (engine),
> ADR-022 (extraction), `DATA_DICTIONARY.md` §2.3 `documents`, `awards`, `ocr_field_reviews`

## 1. Problem and personas

The document check of 3.3.3 compares a confidence with a fixed 0.7. That confidence is a product of the Tesseract
line score and a hand-set rule certainty (1.0, 0.8, 0.6, a 0.75 cap); nothing says that a field read at 0.8 is
right 80 % of the time, and the bench shows it is not (stamped scans: high line scores, wrong titles). Bulk approval
of `MATCHES` awards (3.3.5) therefore rests on a number without a measured error rate, and the per-field rule of
3.3.6 (smallest t with at most 5 % flagged) has no statement of how sure that 5 % is with 30 marks. The duplicate
check needs the same award date and a title similarity of 0.6: a typo in the date hides a real duplicate, and
yearly events with the same title («Чемпіонат області з стрільби з лука») on the same date of different years are
the only thing keeping them apart.

- **Alina, faculty secretary** (US-007): approves matching awards together and needs to know how many of them can
  be wrong, not a colour; sees per field how likely the reading is right.
- **Anastasia, lecturer** (US-006): is warned about a duplicate she entered with a slightly different date, and not
  warned about this year's championship because last year's has the same title.
- **System administrator**: sees the threshold in force, the evidence behind it and the error bound it gives.

## 2. Scope

**In**
- Reading features: the numbers the engine and the extractor already compute (line confidence, rule, issuer
  similarity, skew angle, gray range, source, pages) kept per field in the stored reading, no text (3.4.1).
- A labelled set: the synthetic generator at scale (thousands of certificates, more templates and conditions) and a
  local labelling tool for a private set of real certificates and diplomas; aggregates only in the repository
  (3.4.2).
- A model study outside the gate: logistic regression, logistic regression with an issuer random intercept, random
  forest, gradient boosting and a small neural network predicting a wrong field; grouped cross-validation by person
  and by issuer; synthetic to real transfer; Platt and isotonic calibration; Brier score, ECE, AUC, reliability
  diagrams; cost-sensitive threshold; the chosen model exported for the backend (3.4.3).
- The calibrated probability per field in the document check and the pane instead of the raw confidence (3.4.4).
- A threshold with a guarantee: Learn-then-Test over the calibrated probabilities, so that among awards the check
  calls `MATCHES` and that have a wrong field make up at most ε of all checked awards, with probability at least
  1 − δ; recomputed nightly from
  reviewer marks; shown in the bulk approval dialog and to the administrator. Replaces 3.3.6 (3.4.5, SCRUM-217).
- Duplicate detection by the Fellegi-Sunter model with parameters estimated by EM, replacing the fixed trigram
  rule; the match probability in the existing problem answer and dialog (3.4.6).

**Out**
- Title to category classification (same method as 3.4.3, no new decision in the system).
- Image models (CNN) and any model on the recognised text: the sets are too small and the text stays out of the
  model (3.2 D9).
- Active learning for the labelling order; survival or queueing models of review time (no real logs).
- Real documents in the repository, CI or the demo server; training inside the application.
- Owner corrections as labels (3.3 D6 still holds: owners also correct by preference).

## 3. Stories

| # | Story | Pts | Parallel | Depends on |
|---|-------|-----|----------|------------|
| 3.4.1 | Reading features in the engine answer and the stored reading | 5 | no | 3.3.4 merged |
| 3.4.2 | Labelled set: synthetic generator at scale and the labelling tool | 5 | no | 3.4.1 |
| 3.4.3 | Model study: wrong-field prediction and calibration | 5 | no | 3.4.2 |
| 3.4.4 | Calibrated field probability in the document check | 5 | no | 3.4.3 |
| 3.4.5 | Document check threshold with an error guarantee (SCRUM-217) | 5 | no | 3.4.4, 3.3.5 |
| 3.4.6 | Probabilistic duplicate detection | 5 | no | 3.4.2 |
| 3.4.10 | Kind word recognition from the image (SCRUM-229) | 8 | no | 3.4.9 |

Order 3.4.1 → 3.4.5, then 3.4.6 (it needs only the labelled awards of 3.4.2). Feature 3.3 keeps 3.3.4 and 3.3.5;
its 3.3.6 moves here as 3.4.5 under the same keys (SCRUM-217, #596).

## 4. Acceptance criteria

### 3.4.1 Reading features in the engine answer and the stored reading (SCRUM-218)

- **AC-1.1** (Engine answer) Given a raster page read with preprocessing, when the engine answers, then each page
  carries `angle` (the applied deskew in degrees, 0 when none) and `grayRange` ((p99 − p1) / 255 before the
  stretch, 0 to 1); a text-layer page carries neither. The answer stays free of image data.
- **AC-1.2** (Field features) Given a reading, when the extractor finds a field, then the stored reading keeps
  under `fields.<field>.features` the numbers `lineConfidence` (mean of its lines), `rule` (`ANCHORED`,
  `POSITIONAL`, `FALLBACK`, `GUESSED`), `issuerSimilarity` (normalised Levenshtein similarity to the nearest known
  issuer or alias, issuer only), `length` (characters), `letterShare`, `dateComplete` (date only), and per document
  `source`, `pages`, `angle`, `grayRange`, `meanConfidence` (all lines), `lineCount`, with `featuresVersion` 1. No
  value in `features` is text from the document.
- **AC-1.3** (Unchanged behaviour) Given the features stored, then the field values, confidences, document status
  and the document check are the same as before the story (the features are recorded, not used, until 3.4.4).
- **AC-1.4** (Privacy) Given `GET /documents/{id}/extraction` or any other answer, then `features` is not returned to
  the owner or a reviewer; the export of the owner (format 1.11) keeps the stored reading as before.

### 3.4.2 Labelled set: synthetic generator at scale and the labelling tool (SCRUM-219)

- **AC-2.1** (Generator) Given `tools/ml-dataset.ps1 -Synthetic -Count n` (default 3000), when it runs, then it
  generates certificates from at least 40 templates (school, university, sport, science and civic kinds; one and two
  pages; varied layouts and fonts), issuers from a list of at least 60 organisations, random recipients and dates in
  four formats, under the bench conditions plus blur, JPEG quality and uneven light, reads them with the engine
  image, extracts the fields with the backend extractor and writes `build/ml/synthetic.csv`: one row per extracted
  field with the features of AC-1.2, `document` (a number that groups the fields of one certificate; `sameAs`
  copies share it), `template`, `condition`, `issuerGroup` (the issuer's group in
  `ocr/src/test/resources/dataset/issuers.txt`), `field`, `confidence` (the stored field confidence, added in 3.4.3)
  and the label `wrong`. In the real set `template` holds the
  kind chosen while labelling and `condition` is `real`.
- **AC-2.2** (Label) Given a read field and its truth, then `wrong` is 0 when the values are equal under the
  comparison of 3.3 AC-3.1 (NFC, case, spaces, quotes, a known issuer alias) and 1 otherwise; a field the extractor
  did not find gives no row and counts in a separate `notFound` share.
- **AC-2.3** (Labelling tool) Given a private directory with subdirectories `P1` … `Pn` (one per person), when `python
  ml/label.py <dir>` runs, then a page on `127.0.0.1` only (random port, a token in the URL) shows each document with
  the fields read by the engine prefilled (title, issuer, date), keys to accept, correct, mark «unreadable» and name
  another file as the same certificate (`sameAs`); it saves `truth.json` in that directory atomically after each
  document and resumes where it stopped.
- **AC-2.4** (Real set) Given the labelled private directory, when `tools/ml-dataset.ps1 -Private <dir>` runs, then
  it writes `<dir>/ml/real.csv` with the same columns plus `person` (P1 … Pn) and never writes a file name, a value
  or text into the repository or `build/`; `build/ml/real-summary.md` gets counts only (documents, fields, wrong
  share per field, per person and per kind).
- **AC-2.5** (Tests) Given `ml/tests`, then pytest covers the label comparison against the Java comparison on a
  shared fixture, the CSV writer's column set and the tool's refusal to bind to anything but `127.0.0.1`; the gate
  runs them when `ml/` changed.

### 3.4.3 Model study: wrong-field prediction and calibration (SCRUM-220)

- **AC-3.1** (Models) Given the synthetic and real CSV files, when `python ml/study.py --out <dir>` runs, then it fits
  and compares: M0 the current confidence (isotonic only), M1 logistic regression (L2), M2 logistic regression with
  a Gaussian random intercept per issuer group (penalised likelihood, variance chosen by inner cross-validation;
  an unseen issuer gets 0), M3 random forest, M4 gradient boosting, M5 a one-hidden-layer neural network.
- **AC-3.2** (Validation) Then every model is evaluated by leave-one-person-out on the real set, by 5-fold grouped
  by issuer on the real set, trained on synthetic and tested on real, and trained on synthetic plus real folds;
  hyperparameters are chosen inside the training folds only.
- **AC-3.3** (Metrics) Then the report gives per model and scheme AUC, average precision, Brier score with its
  reliability-resolution decomposition, log loss and ECE (15 equal-mass bins), each with a 95 % cluster bootstrap
  interval over persons or issuers, reliability diagrams, ROC and PR curves, and a learning curve over the size of
  the real training set.
- **AC-3.4** (Calibration) Then Platt and isotonic calibration are compared on held-out folds for M1-M5 and the
  better one by Brier score is kept per model.
- **AC-3.5** (Cost threshold) Then the report gives the expected cost per document over the threshold for cost
  ratios c_miss / c_review of 5, 10 and 20, the Bayes threshold τ* = c_review / (c_review + c_miss) on the calibrated
  probability of a wrong field, and its observed cost against the 0.7 rule.
- **AC-3.6** (Choice and export) Then the model with the lowest grouped Brier score is chosen, the simpler one when
  the bootstrap intervals overlap, refit on all rows of the main scheme (the real set when there is one, since the
  synthetic rows lower the real-set score; 3.4.8) and written to `backend/src/main/resources/ocr/field-model.json`
  (`version`, `trainedAt`, `family`, feature list, coefficients or trees, calibration map, a fallback calibration
  of the raw confidence for readings without features, the aggregate counts of 3.4.5 and the metrics summary); no
  row, id or text of the real set is in it, and tree leaves hold at least 20 rows.
- **AC-3.7** (Reproducibility) Then the run is deterministic for a given seed and data, `ml/requirements.txt` pins
  every package, and `docs/ml/MODEL_REPORT.md` records the aggregates of the chosen run.

### 3.4.4 Calibrated field probability in the document check (SCRUM-221)

- **AC-4.1** (Probability) Given a new reading, then each field gets `probability` (the calibrated probability that
  the read value is right, from `field-model.json`) next to `confidence`; a stored reading without features gets it
  from the fallback calibration when the check is computed.
- **AC-4.2** (Check) Given the document check of 3.3 AC-3.1, then the field result uses `probability` against the
  threshold in force (0.7 until 3.4.5) instead of `confidence`; `document_confidence` becomes the lowest probability;
  `MANUAL_REVIEW` of a new reading follows the same rule.
- **AC-4.3** (Recompute) Given a deployment with a new model version, when the application starts, then the check of
  every award with an open request is recomputed once (keyed on the stored model version) and logged with the count.
- **AC-4.4** (Pane and API) Given `GET /awards/{id}/document-check`, then each field carries `probability`; the pane
  shows «Імовірність правильного розпізнавання · NN %» instead of «Розпізнано · NN %»; marks of 3.3.4 store the
  probability the pane showed.
- **AC-4.5** (Switch) Given `APP_OCR_MODEL_ENABLED=false`, then the check and the pane use `confidence` as in 3.3.3;
  a model file that fails to load (version, feature list) keeps the application up with the switch effectively off
  and a health detail `fieldModel: DOWN`.

### 3.4.5 Document check threshold with an error guarantee (SCRUM-217)

- **AC-5.1** (Procedure) Given n calibration units (one per document with its compared fields: the lowest
  probability and whether any field is wrong), when the threshold is computed, then for λ = 0.99, 0.98, …, 0.50 in
  that order k(λ) is the number of units with lowest probability ≥ λ and a wrong field and p(λ) = P(Bin(n, ε) ≤
  k(λ)); the walk stops at the first λ with p(λ) > δ and λ̂ is the last λ before it; when 0.99 already fails, there is no
  threshold (λ̂ = +∞, stored as 1): no award is `MATCHES`, not even one with probability 1, and bulk approval is off
  until the next run finds one. Defaults ε = 0.02, δ = 0.10 (`app.ocr.risk.*`). The share of wrong units among those at
  or above λ̂ is stored as an estimate, not a bound.
- **AC-5.2** (Guarantee) Given exchangeable units, then the procedure gives P(share of awards that are `MATCHES` and
  have a wrong field ≤ ε) ≥ 1 − δ (the joint risk is monotone in λ, so the fixed sequence needs no correction);
  the unit test checks it on simulated data (10 000 runs, observed violation rate within the binomial interval of
  δ), and the admin guide states the condition.
- **AC-5.3** (Source) Given reviewer marks of verified approvals of the last 365 days on documents of the random audit
  sample (3.4.18: drawn at upload with p = 0.10, never decided in a batch) (3.3 AC-4.5: unit wrong when a
  field is flagged), when there are at least 200 units, then they are the calibration units; otherwise the counts
  shipped in `field-model.json` (the real set's calibration split) are used; the source is stored.
- **AC-5.4** (Job) The job runs at `APP_OCR_CALIBRATION_CRON` (default `0 0 5 * * *`, Europe/Kyiv), stores a row in
  `ocr_risk_thresholds` (λ̂, ε, δ, source, n and k at λ̂, curve, computed_at), recomputes the check of awards with
  an open request when λ̂ changed and writes one audit row `OCR_THRESHOLD_COMPUTED` (old → new, source).
- **AC-5.5** (Visibility) Given a system administrator, when it calls `GET /ocr/thresholds`, then 200 `OcrRiskThreshold
  {threshold, epsilon, delta, source, units, errors, computedAt, curve[]}`; 403 for anyone else. Given the batch
  dialog of 3.3.5 with «Документи перевірено» and λ̂ < 1, then it shows «Нагород, що збігаються з документом і
  містять помилку, не більше 2 % від усіх перевірених, з імовірністю 90 %» with the values in force.
- **AC-5.6** (Replaces) The per-field 5 % rule and `ocr_field_thresholds` of the 3.3 PRD are not built; the 3.3 PRD
  points here.

### 3.4.6 Probabilistic duplicate detection (SCRUM-222)

- **AC-6.1** (Comparison vector) Given two awards of the same block (personal: same owner; unit: same recipient
  unit, as `DuplicateFinder` today), then the comparison vector has title similarity (highest pg_trgm similarity of
  the Ukrainian and English titles: ≥ 0.9, 0.7-0.9, 0.5-0.7, below), date (same, ≤ 7 days, ≤ 366 days, more or
  missing), issuer (same organisation or equal text, similarity ≥ 0.8, different, missing), category (same,
  different) and a shared document file (yes, no); candidate pairs need title similarity ≥ 0.3.
- **AC-6.2** (Model) Then a pair belongs to one of three latent classes, duplicate D, series S (the same event of
  another year) and unrelated U, with the comparison levels conditionally independent within a class; the match
  probability is P(D | γ) = π_D ∏ θ_Dj(γ_j) / Σ_c π_c ∏ θ_cj(γ_j), with π and θ estimated by EM (add-one smoothing,
  stop when the log-likelihood gains less than 1e-6 or after 300 iterations; D is the class with the most pairs at
  the top title level and a date within 7 days); a pair is a possible duplicate when the probability is at least 0.5
  and the title similarity at least 0.5 (two different awards of one day would otherwise outweigh a weak title). A
  fit whose D class is not closer in title and date than the others, or weighs more than one half, is refused. The
  two-class model is kept in the study as the baseline.
- **AC-6.3** (Parameters) Given at least 10 000 candidate pairs in the database, when the weekly job runs (`0 30 5 * *
  MON`), then EM refits on them and a row goes to `duplicate_model_fits` (parameters, pairs, iterations,
  log-likelihood, source); with fewer pairs the parameters shipped in `duplicate-model.json` (fit on the synthetic
  and real labelled awards by the study) are used.
- **AC-6.4** (Answer) Given a save that finds possible duplicates, then the problem `award-possible-duplicate` lists
  them as before with `matchProbability` added, and the dialog shows «Імовірність дубліката NN %»; acknowledging
  works as before.
- **AC-6.5** (Study) Given `python ml/duplicates.py`, then the report compares the model with EM parameters, with
  supervised parameters and the current rule (same date and similarity ≥ 0.6) by precision, recall and F1 on the
  real labelled awards (`sameAs` pairs, yearly events as hard negatives) and on synthetic perturbed copies, with
  bootstrap intervals; `docs/ml/MODEL_REPORT.md` records the aggregates.

### 3.4.10 Kind word recognition from the image (SCRUM-229)

Added 2026-12-04 after 3.4.9: on 33 of the 35 real documents with a wrong title, the decorative kind word is in no
word Tesseract read, because the layout analysis drops it as a picture.

- **AC-10.1** (Language data) The best-quality LSTM data (`tessdata_best` 4.1.0, pinned and checksummed) is kept
  only if the bench error does not rise in any condition, real title, issuer and date errors do not rise, and
  two-page PDFs stay at or under 10 s at p95.
- **AC-10.2** (Engine) On the straightened first page the engine finds the lines of the largest lettering from the
  image alone and classifies the three tallest into the kind words or "other" with a model fitted in Python and
  evaluated in Java from a versioned JSON file; a file that does not match is refused and the engine answers
  without kinds (ADR-026 addendum 3.4.10).
- **AC-10.3** (Answer) The read answer carries `kind {value, probability, page, box}` when the calibrated
  probability reaches the model's threshold, and `engine.kindModel` (fingerprint or `off`); a text layer and a page
  read as it came carry no kind (ADR-025).
- **AC-10.4** (Title) Given no kind line in the text, then the image kind is the title (rule `IMAGE`, the
  probability as its confidence, a modifier line «Почесна», «Похвальна» joined); a kind line in the text wins.
- **AC-10.5** (Study) Evaluated leave-one-person-out on the real set: precision at the threshold at least 0.95,
  calibration reported, synthetic training alone compared with synthetic plus the other persons' weakly labelled
  bands; Python and Java agree on fixed rows (`ml/kind.py`, `docs/ml/MODEL_REPORT.md`).
- **AC-10.6** (Refit) The field model is refitted on readings of the shipped engine and λ̂ recomputed; real title
  errors and the synthetic bench field share reported before and after (aggregates only).

As built (3.4.10, 2026-12-04): `tessdata_best` measured and not kept (AC-10.1 fails: bench CER of scans 1.2 → 1.9 %,
of stamped scans 6.8 → 7.9 %, two-page PDF p95 3.6 → 11.2 s; real issuer and date not better; ADR-025). Kind study
on 209 real documents of 8 persons: synthetic training alone gives top-1 64.6 %, threshold 0.62, 124 answered,
precision 0.952 [0.898, 0.982]; with the other persons' weakly labelled bands (shipped, `1ff204b0e525f199`) top-1
69.4 %, Platt ECE 0.089, threshold 0.63, 133 answered, 128 right, precision 0.962 [0.914, 0.988]; of the 115
documents without a kind line in the text, 59 answered, 55 right. Real titles wrong 42 of 138 read → 10 of 207
(rule `IMAGE` 3 of 106). Field model refitted on the new readings (M1 again, Platt; leave-one-person-out Brier 0.056,
AUC 0.915; the field-and-rule baseline reaches 0.047 with an overlapping interval); λ̂ stays 0.96, now with 62 of 206
calibration documents above it (1 wrong) instead of 16 of 158. Synthetic bench field share 75 % → 75 %. Kind
recognition takes 7 ms p50, 19 ms p95 per page.

## 5. Edge cases

| Case | Expected | AC |
|------|----------|----|
| Text-layer PDF | no `angle`, `grayRange`; `source` = text layer; the model uses its own level | 1.1, 1.2 |
| Reading stored before 3.4.1 | fallback calibration of the raw confidence | 4.1 |
| Field not found | `NOT_FOUND` as before; no probability | 2.2, 4.2 |
| Model file of a newer feature version than the extractor writes | load refused, switch off, health DOWN | 4.5 |
| One person dominates the real set | leave-one-person-out shows it; summary flags a person above 40 % | 3.2, 2.4 |
| Issuer never seen in training | random intercept 0; trees use the numeric features only | 3.1 |
| Fewer than 200 marked units | shipped counts used, source `SHIPPED` | 5.3 |
| No λ passes | λ̂ = 1, every award `CHECK`, dialog shows no bound | 5.1, 5.5 |
| Job twice in a day, two instances | same λ̂, one audit row per change | 5.4 |
| Yearly event with the same title and day, another year | date level «more» keeps the probability below 0.5 | 6.1, 6.2 |
| Same certificate entered with the date off by two days | date level «≤ 7 days» and the same file or issuer give ≥ 0.5 | 6.1, 6.2 |
| EM converges to swapped classes | constraint m(top title) > u(top title) swaps them back | 6.2 |
| Labelling tool opened from another machine | not reachable (loopback bind, token) | 2.3 |
| A real file name or value in `build/` or a commit | never written; pytest and a grep of `build/ml` in the gate | 2.4, 2.5 |

## 6. Dependencies

**Tables**: `documents.parsed_metadata` (JSONB, features added, no migration); `awards.document_check`,
`document_confidence` (V059); `ocr_field_reviews` (V060, 3.3.4); new `awards.document_check_model` (V061), new
`ocr_risk_thresholds` (V062), new `duplicate_model_fits` (V063).

**Endpoints**: changed `GET /awards/{id}/document-check` (probability), `GET /ocr/thresholds` (new schema), the
problem `award-possible-duplicate` (`matchProbability`); no new path.

**Services**: `ocr/` `Preprocessor` (angle, gray range in the answer), `FieldExtractor` (features),
`ReadingRecorder`, new `FieldModel` (load, evaluate, calibrate), `DocumentCheck`, new `RiskThreshold` (procedure)
and its job, `DuplicateFinder` (comparison vector, probability), new `DuplicateModel` (EM) and its job.

**Tooling**: `ml/` (Python 3.12+, numpy, scipy, pandas, scikit-learn, matplotlib, pytest; pinned),
`tools/ml-dataset.ps1`, the gate runs `ml/tests` when `ml/` changed.

**Frontend**: review pane wording, batch dialog bound line, duplicate dialog probability, i18n uk/en.

**External**: none; the private set stays in a directory outside the repository.

## 7. Technical decisions

Inherited: engine and port (ADR-025), the text stays out of every answer (3.2 D9), comparison of 3.3 AC-3.1, marks
and `verified` (3.3 D5, D7), nightly jobs in Europe/Kyiv outside the DST hour, duplicate blocks and acknowledgement
of the duplicate check.

Proposed deviations:
- **D1** The models are fitted in Python outside the application (`ml/`, run by hand like the bench) and evaluated
  in Java from a versioned JSON file; no ML runtime in the backend. Logistic regression is a dot product and a
  sigmoid; a tree ensemble is a loop over split tables; isotonic calibration is a step function. New ADR-026.
- **D2** Real labelled data: my own certificates and diplomas and those of four people who agreed to it, in a
  directory outside the repository with one subdirectory per person; only aggregates reach the repository. The
  shipped model holds coefficients or trees with at least 20 rows per leaf, which carry no single document.
  This is not university data, so the research authorisation of the open item does not apply to it.
  As built (3.4.8, 2026-12-04): nine persons instead of five; 220 files answered (215 labelled, 5 unreadable)
  against the target of 300 to 400; 186 documents of eight persons give 303 field rows (the ninth person's files
  are HEIC or scanned PDFs the engine refuses); the two largest persons hold 81 % of the rows, above the 40 %
  bound, so the leave-one-person-out intervals are wide; 19 of the 215 labelled documents (9 %) are in another
  language, below the 10 % at which they would form their own group. Results in `docs/ml/MODEL_REPORT.md`.
  After the extractor fixes (3.4.9, 2026-12-04; same readings, same labels): wrong share of the read titles 66 % →
  30 % (right titles 62 → 96 of 204), of the read issuers 94 % → 53 % (right 4 → 31 of 138); field rows 303 → 257
  because a misread line no longer becomes a title or an issuer. The kind rules (anchored, guessed) give no wrong
  title; the positional title stays wrong in 42 of 45 rows and the model gives it a low probability. The model
  was refitted (M1 again, Platt calibration, ECE 0.005 → 0.001); the shipped threshold moves from λ̂ = 0.99 (1 of 186
  calibration documents above it) to 0.96 (16 of 158, none with a wrong field). The synthetic bench field share is 75 % against
  76 %: one photo no longer gets a misread line as its title; scored against the same kind-only truth, the old
  extractor is wrong on 48 more bench titles.
- **D3** The displayed «NN %» becomes the calibrated probability that the field is right; the raw confidence stays
  stored as a feature and for the fallback.
- **D4** 3.3.6 (SCRUM-217) is replaced by 3.4.5: one threshold on the lowest field probability chosen by
  Learn-then-Test with a stated guarantee, instead of per-field thresholds from a 5 % rule without one;
  `ocr_field_thresholds` (planned V061 of 3.3) is not created; `ocr_risk_thresholds` is V062 (V061 is the model
  version column of 3.4.4).
- **D5a** (amended 2026-12-02 after the Monte Carlo study) The guarantee bounds the joint risk P(`MATCHES` and
  wrong), not the share among `MATCHES`: the conditional bound with a fixed sequence from 0.99 never passes (too few
  units at strict λ) and with Bonferroni over the grid needs about 3000 labelled documents to approve anything,
  while the joint bound is valid from about 200 units and lets 24 to 34 % of awards through. The conditional share
  is reported as an estimate (9.7.21: from 3000 marked documents the job bounds the conditional share instead,
  with Bonferroni over the 50 tested values; ADR-026 addendum 9.7.21). Duplicates use three latent classes: yearly events break the conditional independence
  of the two-class model (F1 0.17 against 0.93 with three classes at 10 000 pairs). The three-class fit trails the
  current rule at 500 and 2000 pairs (0.50 and 0.79 against 0.89) and passes it only at 10 000 (0.93 against 0.88),
  hence the minimum of 10 000 pairs (3.4.19; 2000 before).
- **D5** The guarantee is on the share of `MATCHES` awards with a wrong field (the risk bulk approval takes), not on
  single fields; λ walks from strict to lenient so no multiple-testing correction is needed (fixed-sequence
  testing).
- **D6** Duplicates: Fellegi-Sunter with EM because pairs are unlabelled in production; the same date is no longer
  required (a date typo was invisible), the blocks stay as they are, and the problem shape gains one field.
- **D7** The issuer random intercept and the neural network are compared in the study; the shipped model is chosen
  by the rule of AC-3.6, so an interpretable logistic regression wins ties.
- **D8** Python tests join the gate only when `ml/` changed (under a minute); the study and the dataset runs stay outside
  it (minutes to hours, needs the engine and the private directory).

## 8. Contract

### 8.1 OpenAPI changes

Written in this PRD's PR, `x-status: planned`:
- `GET /awards/{id}/document-check` (3.4.4): `DocumentCheckField` gains `probability` (number 0-1, nullable); the
  description names the calibrated probability and the threshold in force.
- `GET /ocr/thresholds` (3.4.5): replaces the 3.3.6 stub; 200 `OcrRiskThreshold {threshold (0.5-1), epsilon,
  delta, source enum [MARKS, SHIPPED], units, errors, computedAt nullable, curve: [{threshold, units, errors,
  pValue}]}`; 401; 403. `OcrFieldThreshold` is removed.
- `GET /ocr/thresholds/bound` (3.4.5, added in the story): 200 `OcrRiskBound {guaranteed, epsilon, delta}` for
  reviewers (`award:approve:level1`), since the batch dialog of AC-5.5 is shown to reviewers and the full threshold
  is for the administrator only; 401; 403.
- Problem `award-possible-duplicate` (3.4.6): `DuplicateMatch` gains `matchProbability` (number 0-1); its
  description no longer requires the same award date.

### 8.2 Migrations

- **V061__award_document_check_model.sql** (3.4.4): `awards.document_check_model VARCHAR(16) NULL`, the version
  (file fingerprint, `off` while the model is off) the stored check used; AC-4.3 recomputes the checks of another
  version at start.
- **V062__ocr_risk_thresholds.sql** (3.4.5): `ocr_risk_thresholds (computation_id BIGSERIAL PK, threshold
  NUMERIC(3,2) NOT NULL CK 0.50-1.00, epsilon NUMERIC(4,3) NOT NULL, delta NUMERIC(4,3) NOT NULL, source VARCHAR(10)
  NOT NULL CK `MARKS`, `SHIPPED`, units INTEGER NOT NULL, errors INTEGER NOT NULL, curve JSONB NOT NULL, computed_at
  TIMESTAMPTZ NOT NULL DEFAULT now())`, index `(computed_at DESC)`; no seed (no row = shipped counts on first run).
- **V063__duplicate_model_fits.sql** (3.4.6): `duplicate_model_fits (fit_id BIGSERIAL PK, source VARCHAR(10) NOT
  NULL CK `EM`, `SHIPPED`, pairs INTEGER NOT NULL, match_share NUMERIC(6,5) NOT NULL, parameters JSONB NOT NULL,
  iterations INTEGER NOT NULL, log_likelihood DOUBLE PRECISION NULL, fitted_at TIMESTAMPTZ NOT NULL DEFAULT now())`,
  index `(fitted_at DESC)`.

### 8.3 Configuration

`APP_OCR_MODEL_ENABLED` (default `true`), `app.ocr.risk.epsilon` 0.02, `app.ocr.risk.delta` 0.10,
`app.ocr.risk.min-units` 200, `app.ocr.risk.window-days` 365, `APP_OCR_CALIBRATION_CRON` (`0 0 5 * * *`),
`APP_DUPLICATE_FIT_CRON` (`0 30 5 * * MON`), `app.duplicates.min-pairs` 10 000, `app.duplicates.probability` 0.5.

## 9. Test plan

| AC | Unit | IT | FT | E2E |
|----|------|----|----|-----|
| 1.1 | `Preprocessor` angle and gray range | engine answer of a rotated sample | - | - |
| 1.2-1.4 | `FieldExtractorTest` features per rule, no text | stored reading has features | reading answer without `features` | - |
| 2.1, 2.2, 2.4 | pytest label comparison, CSV columns | - | - | - |
| 2.3, 2.5 | pytest loopback bind, token, atomic save | - | - | - |
| 3.1-3.7 | pytest on a small fixture set (shapes, determinism, no ids in the export) | - | - | - |
| 4.1, 4.2 | `FieldModel` logistic, trees, isotonic, fallback; Java and Python agree on fixtures | check with probability | - | - |
| 4.3, 4.5 | load refusal | recompute on start, switch off | health detail | - |
| 4.4 | component spec | - | document-check `probability` | pane wording |
| 5.1, 5.2 | `RiskThreshold` table of cases; 10 000-run simulation of the guarantee | - | - | - |
| 5.3, 5.4 | - | job from marks and from shipped counts, audit, recheck | - | - |
| 5.5 | dialog spec | - | 200/403 | batch dialog line |
| 6.1, 6.2 | comparison levels; EM on simulated pairs recovers the parameters | - | - | - |
| 6.3 | - | weekly fit and fallback | - | - |
| 6.4 | dialog spec | duplicate on a near date | problem with `matchProbability` | duplicate dialog |
| 6.5 | pytest on the duplicate fixture | - | - | - |

## 10. Manual verification

Preconditions: `docker compose up -d --build` from `develop` with the feature merged (includes `ocr`), dev seed,
accounts `lecturer.fmi` (owner), `secretary.fmi` and `secretary2.fmi` (level 1 reviewers of ФМІ), `admin@chnu.edu.ua`
with the seed password; samples from `.\tools\ocr-bench.ps1 -Export build\ocr-samples`; the private directory with
`truth.json` labelled; Python with `ml/requirements.txt`; Chrome at `http://localhost`. For steps 8-9
`APP_OCR_CALIBRATION_CRON` a minute ahead and `APP_OCR_RISK_MINUNITS=100`; for step 11 `APP_DUPLICATE_FIT_CRON` a
minute ahead and `APP_DUPLICATES_MINPAIRS=10`; for step 13 `OCR_KIND=false`. Each is set in the shell or `.env`
before `docker compose up -d app ocr` (the Compose file passes them through, defaults as in §9).

1. Upload `stamped-scan.jpg` and `skewed-10.jpg` as `lecturer.fmi`; psql `select parsed_metadata->'fields' from
   documents where …`. Expected: `features` per field with the AC-1.2 keys, `angle` near ±10 (sign of the skew) for the skewed one, the document numbers in every field, no
   text in `features`; `GET /documents/{id}/extraction` has no `features`. (AC-1.1-1.4)
2. `.\tools\ml-dataset.ps1 -Synthetic -Count 200` (about 15 minutes with two workers). Expected:
   `build/ml/synthetic.csv` with the AC-2.1 columns, at least 40 templates in `template`, all seven conditions, a
   not-found and a `wrong` share per condition in the console; a second run reads nothing again. (AC-2.1, AC-2.2)
3. With the files in `D:\Secrets\ocr-samples\P1` and `P2`: `.\tools\ml-dataset.ps1 -Private D:\Secrets\ocr-samples`
   (ends by asking for the labelling), then `python ml/label.py D:\Secrets\ocr-samples`; open the printed URL, accept
   one document (Enter), correct one, mark one unreadable (Alt+U), stop with Ctrl+C, start again. Expected:
   prefilled fields, `truth.json` updated after each, resumes at the fourth; the URL without the token answers 403;
   `--host 0.0.0.0` is refused; `netstat -ano | findstr <port>` shows `127.0.0.1` only; a scanned PDF shows each
   page as an image, never a black frame. (AC-2.3, 3.4.8)
4. `.\tools\ml-dataset.ps1 -Private D:\Secrets\ocr-samples` again; `git status`; grep `build/ml` for a labelled
   title. Expected: the run prints the files skipped for their format (HEIC) and does not read again a file the
   engine refused for good (415 or 422), so it passes with those present; `real.csv` in `<dir>\ml`,
   `build/ml/real-summary.md` with counts only, nothing new tracked, no match. (AC-2.4, 3.4.8)
5. `python ml/study.py --private D:\Secrets\ocr-samples --trained-at 2026-12-10 --out build\ml\study` (about 20
   minutes), then the same with `--out build\ml\study2`. Expected: `report.md` with the six models and the two
   lookup baselines (field; field and rule), the real-set and labels sections, four schemes, metrics with intervals,
   reliability, ROC, PR, cost and learning-curve figures; `field-model.json` without ids or text; `results.json` and
   `field-model.json` of both runs identical; the gate's `build/ml` check passes. (AC-3.1-3.7)
6. Restart the backend; submit award A from `scan.png` as `lecturer.fmi`; as `secretary.fmi` open it in `/reviews`.
   Expected: «Імовірність правильного розпізнавання · NN %» per field, `probability` in `GET
   /awards/{A}/document-check`, the start log names the model version and the recomputed count;
   `select document_check_model from awards where award_id = A` gives that version; marking a field wrong stores the
   shown probability in `ocr_field_reviews.confidence`. In the award form of a new draft from the same scan, each
   filled field shows the same «Імовірність правильного розпізнавання · NN %» as the pane, «Перевірте» exactly on the
   fields the pane shows below the threshold of `GET /ocr/thresholds`, and `GET /documents/{id}/extraction` gives
   `probability` per field; the document is `MANUAL_REVIEW` when its lowest probability is below that threshold.
   (AC-4.1-4.4, 3.4.14)
7. Set `APP_OCR_MODEL_ENABLED=false`, restart. Expected: «Розпізнано · NN %» (pane and award form, «Перевірте»
   below 0.7) and the 3.3.3 result, `probability`
   null, `document_check_model` = `off` after the start recompute; the health component `fieldModel` is UP with
   `state: OFF`. With the switch on and a broken copy of `field-model.json` (e.g. `"featuresVersion": 2`): the
   application starts, `fieldModel` is DEGRADED with `state: DOWN`, the pane as with the switch off. With the
   switch off and `APP_OCR_CALIBRATION_CRON` a minute ahead: no new `ocr_risk_thresholds` row, no
   `OCR_THRESHOLD_COMPUTED` audit row, the log line «Document check threshold not computed». (AC-4.5, 3.4.11)
8. Seed 152 verified units with psql (`VERIFIED` documents with `audit_sample` true and marks on title, issuer and
   date: 150 at 0.995, 2 with the title flagged at 0.97; with ε 0.02 fewer than 114 units can never pass 0.99;
   units outside the audit sample do not count, 3.4.18), wait for the job.
   Expected: an `ocr_risk_thresholds` row with source `MARKS`, λ̂ = 0.98, errors 0 and a curve of 3 points (0.97
   fails); audit `OCR_THRESHOLD_COMPUTED` (`to` 0.98); checks of open requests recomputed; a second run stores a
   row and no audit row. (AC-5.1, AC-5.3, AC-5.4)
9. `GET /ocr/thresholds` as admin, then as `secretary.fmi`. Expected: 200 with the AC-5.5 fields, then 403;
   `GET /ocr/thresholds/bound` as `secretary.fmi`: 200 `{guaranteed: true, epsilon: 0.02, delta: 0.1,
   guarantee: "JOINT", matching}` (`CONDITIONAL` with `epsilon: 0.05` once 3000 documents carry marks, 9.7.21, 9.7.23),
   where `matching` holds the calibration documents at or above the threshold, the wrong ones, their share and the
   Clopper-Pearson upper bound (`upper` ≥ `share`, `confidence` 0.9). (AC-5.5, 3.4.20)
10. As `secretary.fmi` filter «Збігається з документом», select all, «Затвердити (N)». Expected: the line «Нагород, що
    збігаються з документом і містять помилку, не більше 2 % від усіх перевірених, з імовірністю 90 %», and below it
    «Серед N документів калібрування, що збіглися: з помилкою S %, не більше U % з імовірністю 90 %» with the values
    of `matching` from step 9 (U rounded up). (AC-5.5, 3.4.20)
    Under the `CONDITIONAL` guarantee (9.7.21) the first line reads «Серед нагород, що збігаються з документом, з
    помилкою не більше 5 %, з імовірністю 90 %» (the conditional epsilon, 9.7.23).
11. As `lecturer.fmi` enter an award with the title and issuer of an existing one and the date two days later.
    Expected: the duplicate dialog with «Імовірність дубліката NN %» ≥ 50 %; an award with the same title a year
    later: no dialog. The same award sent through `POST /awards` with the title and issuer in NFD (Python
    `unicodedata.normalize('NFD', …)`): stored in NFC, the dialog as above. After the weekly job: a
    `duplicate_model_fits` row with source `EM`. (AC-6.1-6.4, 3.4.11)
12. `python ml/duplicates.py --out build\ml\dup` (with `--private <dir>` also on the real labelled awards).
    Expected: `duplicates.md` with precision, recall and F1 of the rule, EM with three and with two classes and the
    supervised parameters, each with a bootstrap interval over persons; only aggregates in `build\ml\dup`. (AC-6.5)
13. `docker compose up -d --build ocr app`; `GET /health` of the engine from the `app` container
    (`docker compose exec app curl -s http://ocr:8090/health`). Expected: `engine.kindModel` is 16 hex digits.
    Generate a page with `python ml/kind_pages.py render --count 3 --out build\ml\kind-try` and submit award B
    from a page whose label (`labels.jsonl`) has a kind as `lecturer.fmi`. Expected: in psql
    `parsed_metadata->'fields'->'titleUk'` of its document has the kind as the value (a `dyplom` page gives
    «Диплом», not «Dyplom», 3.4.16) and, when the text read no kind line, `features.rule = 'IMAGE'`; with `OCR_KIND=false` and a restart the same page gives no `IMAGE` rule and
    `kindModel` is `off`. (AC-10.2-10.4)
14. `python ml/kind.py --synthetic build\ml\kind-synth --pages build\ml\kind-pages --private <dir>` after
    `python ml/kind_pages.py render` and the `KindFeatureDump` runs of `docs/ml/MODEL_REPORT.md`. Expected: the two
    variants with top-1, ECE, threshold and precision at the threshold ≥ 0.95; only aggregates outside `<dir>`.
    (AC-10.5)

### Detours

- D1 Replace `field-model.json` with a file of feature version 2 and restart. Expected: the application starts,
  health `fieldModel: DOWN`, the check uses `confidence`.
- D2 Run the job twice in a minute and from two backend instances. Expected: one audit row, same λ̂. Two instances
  at once: `OcrThresholdFT#d2_*` and `DuplicateModelFT#d2_*` start two runs behind the held advisory lock and check
  that both wait on it.
- D3 Leave fewer than 200 units (default). Expected: source `SHIPPED`, λ̂ from the shipped counts.
- D4 Seed units so that λ = 0.99 already fails. Expected: no threshold (stored as 1), every award «Перевірте поля»,
  including one whose fields all read with probability 1, no bound line in the dialog.
- D5 Session expired with the batch dialog open, then approve. Expected: sign-in, nothing decided.
- D6 Hidden in state: the bound line is absent when the filter is not «Збігається з документом» and in a batch
  without «Документи перевірено».
- D7 Revoked mid-flow: with the batch dialog open, `admin` removes `secretary.fmi`'s faculty secretary role.
  Expected: the revoke signs `secretary.fmi` out everywhere, so «Затвердити» leads to the sign-in page and nothing
  is decided; `secretary2.fmi` approves the same awards; the role is granted back afterwards.
- D8 Revoked mid-flow (admin): `GET /api/v1/ocr/thresholds` with the administrator's token answers 200; a second
  administrator removes its `SYSTEM_ADMIN` role; the same call after a token refresh answers 403.
- D9 Back after acknowledging a duplicate. Expected: Back opens an empty new-award form, so nothing is saved again
  and no second award is created; a draft submitted again (Cancel, Back, Forward) shows the dialog with the same
  probability.
- D10 Labelling tool killed mid-save. Expected: `truth.json` is the previous or the new version, never cut.
- D11 DST: the two cron values lie outside 03:00-04:00 Kyiv (`CronExpression.next` over 2027-03-28 and 2027-10-31).

### Run 2026-12-05

Compose stack rebuilt from develop 733a670 (V064 applied), dev seed; per step APP_OCR_MODEL_ENABLED, APP_OCR_CALIBRATION_CRON '0 * * * * *', APP_OCR_RISK_MINUNITS=100, APP_DUPLICATE_FIT_CRON '0 * * * * *', APP_DUPLICATES_MINPAIRS=10, OCR_KIND=false passed to docker compose up and reset afterwards; uploads by the fresh FMI account mr34a (lecturer.fmi over its storage quota); threshold steps on seeded VERIFIED units, removed at the end; steps 3-4 on a trial private dir (6 files, deleted afterwards). Result: 23 pass, 1 fail, 1 blocked.

| Step | Result | Evidence |
|---|---|---|
| 1 | PASS | docs 607 (stamped-scan) and 608 (skewed-10) as CERTIFICATE on awards 3798/3799 (fresh FMI account mr34a; lecturer.fmi over its 50 MB quota): features per field with rule, angle, grayRange, lineCount, lineConfidence, meanConfidence, letterShare, issuerSimilarity on the issuer, featuresVersion 1, numbers only; angle -2.5 and -10.0; GET /documents/608/extraction 200 without features |
| 2 | PASS | ml-dataset.ps1 -Synthetic -Count 200 (empty build/ml synthetic files; 3000 set restored afterwards): 200 read, 0 refused, 11 min; synthetic.csv 378 rows with document, template, condition, issuerGroup, field, features, confidence, wrong; 45 templates, all 7 conditions; console table of not-found (24-51 %) and wrong share (7-19 %) per condition; second run «Dataset: 0 read» in 32 s |
| 3 | PASS | trial private dir D:\Secrets\ocr-try (P1: scanned PDF + 3 JPG, P2: HEIC, 422 PDF, JPG): ml-dataset -Private ends with «Label the documents with: python ml\label.py …»; label.py: 6 documents, prefilled fields (e.g. «Диплом», issuer read), accept (Enter), correction, Alt+U unreadable: truth.json 1-2-3 entries after each; Ctrl+C and restart resumes at «4. … 3 of 6 answered»; URL without token 403, with token 200; --host 0.0.0.0 «binds to 127.0.0.1 only»; netstat 127.0.0.1:52660 only; scanned PDF (source OCR) shown as a 1224x1584 page image, mean brightness 230 (not black) |
| 4 | FAIL | second -Private run on the trial dir: «Dataset: 0 read, 0 refused for good» (the 422 PDF is not read again), passes with the HEIC and the refused PDF present; real.csv in D:\Secrets\ocr-try\ml; build/ml/real-summary.md counts only (3 labelled, 1 unreadable); git status clean; no labelled title in build/ml. Defect: the console does not show the files skipped for their format: MlDataset prints «Dataset: 1 files skipped, format not read by the engine» (a count, no names) to dataset-ocr.log only, ml-dataset.ps1 echoes just the «N read» line (SCRUM-231, #639) |
| 5 | PASS | study.py --private, two runs (11.5 and 11.3 min) to build/ml/study and study2: report.md with M0-M5 and the two lookup baselines (field; field and rule), Real set and Labels sections, four schemes, metrics with 95 % intervals, reliability/ROC/PR per scheme, cost and learning-curve figures; field-model.json keys only (no ids, no Cyrillic text); results.json and field-model.json byte-identical (cmp); gate build/ml check 0 stray files |
| 6 | PASS | award A 3800 from scan.png (mr34a), /reviews as secretary.fmi: «Імовірність правильного розпізнавання · 93 % / 72 % / 97 %»; document-check probability 0.9266/0.7191/0.9721; document_check_model 1bb09cabb73db057; start log «Field model 1bb09cabb73db057 loaded» (recompute line logs only when a check changes, seen in step 7); issuer marked wrong: ocr_field_reviews 107 confidence 0.7191 |
| 7 | PASS | APP_OCR_MODEL_ENABLED=false: pane «Розпізнано · 96/97/96 %», «Збігається з документом», probability null, document_check_model off (start: 145 pending recomputed, field model off), health fieldModel UP state OFF; with cron '0 * * * * *' 3 runs logged «Document check threshold not computed», ocr_risk_thresholds stays 5 rows, 0 OCR_THRESHOLD_COMPUTED audit rows. Switch on + featuresVersion 2: starts healthy, fieldModel DEGRADED state DOWN (reason featuresVersion must be 1), check and pane as with the switch off |
| 8 | PASS | 152 VERIFIED seed documents on draft 3796 (150 at 0.995, 2 with titleUk flagged at 0.97) plus 28 earlier units below 0.97; APP_OCR_RISK_MINUNITS=100, cron each minute: row 6 threshold 0.98 MARKS units 180 errors 0, curve 0.99 (150/0, p 0.026), 0.98 (150/0), 0.97 (152/2, p 0.300) fails; audit 68923 OCR_THRESHOLD_COMPUTED {from 0.99, to 0.98}; log «threshold 0.98 (MARKS), 145 pending awards rechecked»; run 2 stored row 7 (same values), no audit row |
| 9 | PASS | GET /ocr/thresholds as admin 200 {threshold 0.98, epsilon 0.02, delta 0.1, source MARKS, units 180, errors 0, computedAt, curve of 3}; as secretary.fmi 403 access-denied (system:config); /ocr/thresholds/bound as secretary.fmi 200 {guaranteed true, epsilon 0.02, delta 0.1} |
| 10 | PASS | λ̂ 0.66 from marks (row 15: 680 units, 0.65 fails with 101 errors); secretary.fmi, filter «Збігається з документом»: 2 awards (3800 and one of 03.12), «Затвердити (2)»: dialog with «Документи перевірено» ticked and «Нагород, що збігаються з документом і містять помилку, не більше 2 % від усіх перевірених, з імовірністю 90 %» |
| 11 | PASS | API POST /awards as mr34a, award A copy dated 2 days later: POSSIBLE_DUPLICATE matchProbability 0.989; a year later: no warning; form /awards/new with «Подяка Київської міської ради» / «Київська міська рада» 2 days after 3807: dialog «Імовірність дубліката 96 % / 99 %»; NFD copies (issuer 36 → 35 chars, title with ї 32 → 29): stored NFC, warning 0.989 as for NFC; APP_DUPLICATE_FIT_CRON each minute, APP_DUPLICATES_MINPAIRS=10: duplicate_model_fits row 1 source EM, 1191 pairs, prior 0.0442 |
| 12 | PASS | duplicates.py --private --out build/ml/dup (15 s): duplicates.md with precision/recall/F1 of rule, EM 3 classes (F1 0.927 [0.893, 0.958]), EM 2 classes, supervised, each with a bootstrap interval over persons, synthetic and real tables; build/ml/dup holds duplicates.md and duplicates.json only, no names |
| 13 | PASS | images built from 733a670; GET http://ocr:8090/health from app: engine.kindModel 1ff204b0e525f199; pages of kind_pages.py render: page-00001 «Подяка» and page-00002 «Диплом» read from the text (ANCHORED), page-00005..08 titleUk «Certificate», «Сертифікат», «Dyplom», «Сертифікат» with features.rule IMAGE (award 3812), engine block kindModel 1ff204b0e525f199; OCR_KIND=false and engine restart: health kindModel off, page-00006 no titleUk, page-00007 «Кубок перемоги» POSITIONAL, no IMAGE rule |
| 14 | PASS | kind.py --synthetic build/ml/kind-synth --pages build/ml/kind-pages --private D:\Secrets\ocr-samples (inputs of the published run, 3 min): both variants with top-1 (64.6 %, 69.4 %), leave-one-person-out Platt ECE (0.051, 0.089), threshold (0.62, 0.63) and precision at the threshold 0.9516 [0.898, 0.982] and 0.9624 [0.914, 0.988] ≥ 0.95; output outside the private dir only build/ml/kind-report.md (aggregates), git status clean |
| D1 | PASS | featuresVersion 2 in the container's field-model.json, restart: application UP, fieldModel DEGRADED/DOWN, log «Field model not loaded, the check uses the reading confidence», document-check probability null, result from confidence (MATCH) |
| D2 | BLOCKED | job twice: runs 10:20 and 10:21 gave rows 6 and 7 with λ̂ 0.98 and one audit row (pass); two backend instances not runnable on the one-app Compose stack: covered by the advisory lock in RiskThresholdStore.lock and OcrThresholdFT#ac5_3_ac5_4_* |
| D3 | PASS | 180 units < 200 (default APP_OCR_RISK_MINUNITS), cron each minute: row 14 threshold 0.96 source SHIPPED units 206 errors 1 (the shipped counts, λ̂ as MODEL_REPORT), curve 5 points; audit {from 0.98, to 0.96, source SHIPPED} |
| D4 | PASS | 50 more units at 0.995 with titleUk flagged: row 30 threshold 1.00 MARKS, curve one point 0.99 (200 units, 50 errors, p 1.0); every pending award with a reading CHECK (the 128 MATCHES rows are load-test awards without documents); bound 200 {guaranteed false}; secretary2.fmi queue 5 «Перевірте поля», 0 «Збігається»; batch dialog of 5 with «Документи перевірено»: no bound line |
| D5 | PASS | batch dialog of 3810 opened as secretary.fmi at 10:41:13, its authorizations removed (refresh token gone), access token TTL 15 min: by 10:57:43 the page had gone to /login on its own, dialog closed, 3810 PENDING with no REVIEW_DECISION (an earlier try clicked after 5 min with the access token still valid and approved 3803, as it should) |
| D6 | PASS | batch of 14 without the check filter: no «Документи перевірено», no bound line; filtered batch: unticking «Документи перевірено» removes the line (decision-bound count 0), ticking shows it again |
| D7 | PASS | step text corrected: with the batch dialog of 3800 and 3631 open, admin revoked secretary.fmi's FACULTY_SECRETARY #2516 (ROLE_REVOKED audit, signOutEverywhere); «Затвердити» took the page to sign-in, both awards stayed PENDING; secretary2.fmi approved both as verified (APPROVED at FACULTY_SECRETARY; unflagged marks on doc 609 at 0.9721/0.9266); role granted back afterwards |
| D8 | PASS | API: fresh administrator mr34adm GET /ocr/thresholds 200 (0.66 MARKS); admin revoked its SYSTEM_ADMIN #2949; the same call after a new sign-in 403 access-denied «permission system:configure is required» |
| D9 | PASS | step text corrected: after «Це інша нагорода — подати» (3809 submitted) Back opens an empty /awards/new form, nothing is saved again; draft 3808 submitted twice (Cancel, Back, Forward) shows «Імовірність дубліката 99 %» both times; Kyiv awards stay 3807, 3808, 3809 |
| D10 | PASS | tool killed right after an Enter on document 4: truth.json parses with 4 entries (the new version); save writes truth.json.tmp then os.replace (ml/label.py:160-165), no .tmp left |
| D11 | PASS | ModelJobScheduleTest (both crons over 2027-03-28 and 2027-10-31) run locally: exit 0 |

Step 4 again after SCRUM-231 (#641), 2026-12-05: PASS. `ml-dataset.ps1 -Private` on a directory with
`P1/notes.tiff`, `P2/IMG_0412.HEIC` and `P2/Грамота.heic` prints «Dataset: 3 files skipped, format not read by the
engine» and one «Dataset: skipped …» line per file, the Cyrillic name intact (read from `ml\skipped.txt`); a missing
directory stops at once. D2, two instances at once: `OcrThresholdFT#ac5_3_ac5_4_*` runs the job twice in sequence
only, so the advisory lock in `RiskThresholdStore.lock` gets its concurrency test in 3.4.13 (SCRUM-232).

D2 after 3.4.13, 2026-12-05: PASS on tests. `OcrThresholdFT#d2_two_instances_at_once_store_the_same_threshold_and_audit_it_once`:
two runs wait on the held `ocr-risk` lock, then store two rows with the same threshold and one
`OCR_THRESHOLD_COMPUTED` audit row; `DuplicateModelFT#d2_two_instances_at_once_fit_one_after_the_other`: two runs
wait on `duplicate-fit`, then store one fit each. Both fail with `store.lock()` removed from the job (no run waits).

## 11. Risks

| Risk | Likelihood | Impact | Mitigation |
|------|-----------|--------|------------|
| The learned model barely beats the current confidence | Medium | Medium | M0 is in the comparison; the calibration and the guarantee hold for either; a recorded result |
| Synthetic to real gap large | High | Medium | real folds in training; the gap is a reported result |
| Labelled real set too small or one person dominates | Medium | High | target 300 to 400 documents, at most 40 % per person; leave-one-person-out |
| Reviewer marks biased (only verified approvals marked) | High | Medium | exchangeability condition stated; shipped counts as fallback; source stored |
| λ̂ = 1 for long (no evidence) | Medium | Low | bulk approval still works by choice; the dialog shows no bound |
| EM poor on few pairs | Medium | Medium | minimum 10 000 pairs, shipped parameters otherwise |
| Real data leaks into the repository | Low | High | private directory only, loopback tool, grep check in the gate, aggregates only |

## 12. Definition of Done

- `.\tools\gate.ps1` green incl. `ocr/` and `ml/tests`: unit, IT, FT, JaCoCo ≥ 85 %, Checkstyle, PMD, SpotBugs 0,
  frontend lint and tests; Playwright for 3.4.4 to 3.4.6.
- Study and duplicate reports run and their aggregates in `docs/ml/MODEL_REPORT.md`; `field-model.json` and
  `duplicate-model.json` committed with their version.
- Screenshots of the pane, the batch dialog and the duplicate dialog at 360 and 1280 px, light and dark, uk and en;
  axe 0.
- Docs in the story that changes them: `openapi.yml` (`x-status: implemented`), `DATA_DICTIONARY.md`
  (`parsed_metadata` features, the two tables, audit action), ADR-026, the accuracy and threshold section of
  `docs/user/ADMIN_GUIDE.md` (guarantee and its condition), the reviewer section of `docs/user/USER_GUIDE.md`,
  `CHANGELOG.md [Unreleased]`, the epic tracker and `BACKLOG.md`.

## Validation

2026-12-05 on `develop` 0c63461 (3.4.1 to 3.4.10 merged: SCRUM-218 to SCRUM-222, SCRUM-217, SCRUM-225, SCRUM-226,
SCRUM-228, SCRUM-229). Result: **PASSED WITH NOTES**, pending the manual run of §10 and the fix story for findings 1, 4 and 5 below.

Suite: CI pipeline on 0c63461 (run 47443422907), all jobs green: backend 1 709 unit and 698 IT/FT, the coverage gate met; `ocr` 108 unit and 11 IT; Checkstyle 0, PMD, SpotBugs 0; frontend lint, 1 755 tests and the production build; Playwright 307 passed (4 shards and the phone accessibility run), none flaky. `OpenApiContractTest` compares `/v3/api-docs` with `openapi.yml`; the migrations V061 to V063 apply on the empty Testcontainers database of every IT. `docker compose up --build` from 0c63461: all services healthy, the engine answers `kindModel` 1ff204b0e525f199, the backend loads field model 1bb09cabb73db057 and recomputes 144 pending checks at start (AC-4.3).

| AC | Evidence | Result |
|----|----------|--------|
| 1.1 | `PreprocessorTest#ac1_1_*` (4: angle, gray range before the stretch, none unprocessed, per PDF page), `PreprocessIT#ac1_1_the_answer_names_the_applied_angle_and_gray_range_per_raster_page_only`, `HttpOcrEngineTest#ac1_1_*` | pass |
| 1.2 | `ReadingRecorderTest#ac1_2_*` (2, incl. text layer without angle), `FieldExtractorTest#ac1_2_*` (2: rule and line confidence, issuer similarity only for the issuer) | pass |
| 1.3 | `ReadingRecorderTest#ac1_3_theFeaturesLeaveTheValuesConfidencesAndStatusAsBefore`, `FieldExtractorTest#ac1_3_keeps_the_rule_evidence_when_a_value_is_capped` | pass |
| 1.4 | `DocumentCheckReviewFT#ac1_4_neither_the_owner_nor_a_reviewer_gets_the_features_and_the_owner_export_keeps_them` | pass |
| 2.1, 2.2 | pytest `test_dataset.py` `test_ac21_*`, `test_ac22_not_found_field_gives_no_row`; `test_compare.py` `test_ac22_*` (4, against the Java comparison) | pass |
| 2.3 | pytest `test_label.py` `test_ac23_*` (loopback, random port, token, host header, prefill, atomic save and resume, refusals) | pass |
| 2.4 | pytest `test_dataset.py` `test_ac24_*` (private dir only, counts-only summary, repository dir refused, `sameAs`) | pass |
| 2.5 | `test_label.py#test_ac25_refuses_to_bind_to_anything_but_loopback`, `test_dataset.py#test_ac25_*`; gate runs `ml/tests` when `ml/` changed | pass |
| 3.1-3.5 | pytest `test_study_models.py` (M0-M5, random intercept, tuning inside folds, calibrator choice), `test_study_metrics.py` (Brier and decomposition, ECE 15 equal-mass bins, cluster bootstrap, Bayes threshold and cost), `test_study.py#test_ac32_*`, `#test_ac33_*`, `#test_ac34_*`, `#test_ac35_*` | pass |
| 3.6, 3.7 | `test_study.py#test_ac36_*` (contract, no identifiers, simplest model on overlap, refit on the main scheme), `#test_ac32_ac37_*` (determinism); `ml/requirements.txt` pinned; `docs/ml/MODEL_REPORT.md` | pass |
| 4.1 | `FieldModelTest#ac4_1_*` (6: title, issuer, date against the Python evaluation, fallback, other features version, Platt), `DocumentCheckReviewFT#ac41_ac42_ac4_4_*` | pass |
| 4.2 | `DocumentCheckTest` (lowest probability against the threshold), `DocumentCheckReviewFT#ac41_ac42_ac4_4_the_check_lists_each_field_with_its_probability_and_names_the_recipient` | pass |
| 4.3 | `DocumentCheckReviewFT#ac4_3_a_check_stored_with_another_model_version_is_recomputed_once_at_start` | pass |
| 4.4 | `DocumentCheckReviewFT#ac44_ac4_4_*`, `#ac45_ac4_4_*` (marks store the probability shown); `document-check-panel.component.spec#ac4_4_shows_the_probability_and_falls_back_to_the_confidence_when_the_model_is_off`; E2E `review-queue` `ac4_3 ac4_4 the pane compares the fields with the document and keeps the reviewer marks` (wording) | pass |
| 4.5 | `FieldModelTest#ac4_5_*` (6 refusals, switch off), `FieldModelHealthIndicatorTest#ac4_5_*` (2), `RiskThresholdsTest#ac4_5_*` | pass |
| 5.1 | `LearnThenTestUtilsTest#ac5_1_*` (5: exact binomial CDF, stop at the first failure, λ̂ = 1, no units, clean units) | pass |
| 5.2 | `LearnThenTestUtilsTest#ac5_2_the_joint_risk_stays_within_epsilon_with_probability_one_minus_delta` (10 000 runs); `ADMIN_GUIDE.md` condition | pass |
| 5.3 | `OcrThresholdFT#ac5_3_too_few_marks_keep_the_shipped_counts`, `RiskThresholdsTest#ac5_3_*` (3) | pass |
| 5.4 | `OcrThresholdFT#ac5_3_ac5_4_the_job_uses_enough_marks_audits_a_change_once_and_rechecks_open_requests_every_run`; `ModelJobScheduleTest` (added) | pass |
| 5.5 | `OcrThresholdFT#ac5_5_the_administrator_reads_the_threshold_and_a_reviewer_only_the_bound`, `RiskThresholdsTest#ac5_5_*`; `decision-dialog.component.spec#ac5_5_*` (2); E2E `review-queue` `ac5_1 ac5_2 ac5_3 3.4 ac5_5 matching awards are approved together with their documents verified` | pass |
| 5.6 | no `ocr_field_thresholds` (V062 is `ocr_risk_thresholds`); the 3.3 PRD points here | pass |
| 6.1, 6.2 | `DuplicateModelUtilsTest#ac6_2_*` (2: EM recovers the classes, yearly event below and date typo above), `DuplicateFinderIT#ac6_1_ac6_2_*`, `#ac6_2_*`, `#ac2_4_ac6_2_*`; pytest `test_duplicates.py#test_ac6_1_*` (pg_trgm parity), `#test_ac6_2_*` | pass |
| 6.3 | `DuplicateModelJobTest#ac6_3_*` (2), `DuplicateModelUtilsTest#ac6_3_*` (2), `DuplicateModelFT#ac6_3_*` (2); `ModelJobScheduleTest` (added) | pass |
| 6.4 | `AwardFT#ac2_4_ac2_5_ac6_4_aPossibleDuplicateIsSubmittedOnlyWhenAcknowledged`; `duplicate-dialog.component.spec#ac2_6_ac6_4_*`; E2E `awards` `ac2_4 ac2_5 ac2_6 3.4 ac6_4 a possible duplicate is submitted only after confirmation` | pass |
| 6.5 | pytest `test_duplicates.py#test_ac6_5_*` (2); `MODEL_REPORT.md` duplicate section | pass |
| 10.1 | measured and not kept (bench and p95 above, ADR-025); the decision rule held | pass |
| 10.2 | `KindRecognitionTest#ac2_*` (7: bands, features, threshold, refused file, off without a model or a preprocessed page) | pass |
| 10.3 | `HttpOcrEngineTest#ac3_theKindFromTheImageAndTheModelVersionAreKept`, `OcrEngineIT#ac3_the_answer_names_the_shipped_kind_model`, `KindRecognitionTest#ac2_the_preprocessor_answers_the_kind_of_a_straightened_page_and_none_when_off` | pass |
| 10.4 | `FieldExtractorRulesTest#ac4_the_kind_from_the_image_is_the_title_only_when_the_text_has_no_kind_line`, `#ac2_reads_the_kind_phrase_in_full_without_the_issuer` | pass |
| 10.5 | `KindRecognitionTest#ac5_the_shipped_model_loads_and_gives_the_probabilities_of_the_python_study`; pytest `test_kind.py` (8); precision 0.962 [0.914, 0.988] (`MODEL_REPORT.md`) | pass |
| 10.6 | `FieldModelTest#ac4_1_*` pinned to the refit; title errors 42 of 138 → 10 of 207, bench field share 75 % → 75 %, λ̂ 0.96 (`MODEL_REPORT.md`) | pass |

Edge cases (§5): text layer (`ReadingRecorderTest#ac1_2_aTextLayerReadingHasNoAngleOrGrayRange`), reading before
3.4.1 and newer feature version (`FieldModelTest#ac4_1_*`, `#ac4_5_newer_feature_version_is_refused`), field not
found (`test_dataset.py#test_ac22_not_found_field_gives_no_row`), unseen issuer
(`test_study_models.py#test_ac31_random_intercept_gives_an_unseen_issuer_zero`), fewer than 200 units
(`OcrThresholdFT#ac5_3_too_few_marks_keep_the_shipped_counts`), no λ passes
(`LearnThenTestUtilsTest#ac5_1_threshold_is_one_when_the_first_test_fails`, `decision-dialog` spec), job twice
(`OcrThresholdFT#ac5_3_ac5_4_*`; two instances by the advisory lock in `RiskThresholdStore`, not run concurrently),
yearly event and date typo (`DuplicateModelUtilsTest#ac6_2_*`, `DuplicateFinderIT#ac6_1_ac6_2_*`), swapped classes
(`DuplicateModelUtilsTest#ac6_2_em_recovers_the_simulated_classes_with_the_duplicate_class_first`), loopback tool
(`test_label.py#test_ac23_*`), real data in `build/` (`test_dataset.py#test_ac24_*`, gate grep). One person above
40 % is reported by the summary (§7 D2 as built).

Security: A01 `GET /ocr/thresholds` for `SYSTEM_ADMIN` only and `GET /ocr/thresholds/bound` for
`award:approve:level1` (`OcrThresholdFT#ac5_5_*`, 403 otherwise); the document check and marks keep the 3.3 rules;
`features` never in an answer to the owner or a reviewer (`DocumentCheckReviewFT#ac1_4_*`). A03 the model files are
parsed into fixed shapes and refused on any mismatch (`FieldModelTest#ac4_5_*`, `KindRecognitionTest#ac2_a_model_file_that_does_not_match_the_code_is_refused`);
SQL through bound parameters. A02 and A07 unchanged. Privacy: the labelling tool binds to `127.0.0.1` with a token;
the real set stays in the private directory and only aggregates reach the repository (no ids or text in
`field-model.json`, `duplicate-model.json` or the kind model; `test_study.py#test_ac36_*`).

Scenario review findings (each confirmed by reading the code path; 1, 3, 4 and 5 fixed in 3.4.11, SCRUM-230):
1. A threshold run while the field model is off or DOWN computes over the empty shipped counts, stores λ̂ = 1 with
   an audit row, and that row stays in force after the model is fixed until the next run: every open award becomes
   «Перевірте поля» (`RiskThresholdJob.compute` does not check that the model is active).
2. The latest threshold row and the marks are not tied to a model version: after a refit the old λ̂ applies to the
   new probabilities until the next run, and marks of an earlier model calibrate the new one. Design question for
   the epic review (a model column on `ocr_risk_thresholds` and `ocr_field_reviews`, or a run at start when the
   version changes).
3. `docker-compose.yaml` passes neither `APP_OCR_CALIBRATION_CRON`, `APP_DUPLICATE_FIT_CRON`, the two minimums nor
   `OCR_KIND` to the containers, so steps 8, 11 and 13 cannot set them as written.
4. Duplicate check with NFD input: the titles and the issuer are compared as stored, so an NFD copy of an NFC award
   gets title similarity 0.837 instead of 1 (measured on PostgreSQL 17) and an issuer level of «similar» or
   «different» instead of «same»; the award form and the API store what they receive.
5. A missing issuer (a draft) gets the issuer level «different» in SQL (`btrim(NULL) = ''` is null) and «missing» in
   `ml/duplicates.py`, so the fitted parameters and the probabilities in production disagree for those pairs.
6. Suspected, low impact: a start recompute and a decision of the same award at once can leave a recomputed check on
   a decided award (the store has no `PENDING` predicate); nothing is lost.
7. By design: the bound line is read when the batch dialog opens; a recompute while it is open shows the old line
   (each approval still answers the check it found, `DocumentCheckReviewFT#ac52_*`).
8. D8 has no page: `/ocr/thresholds` is an API, rewritten below as an API call.

Added by the validation: `ModelJobScheduleTest` (D11, both crons over 2027-03-28 and 2027-10-31, 4 of 4 locally).

Refactor sweep (done 2026-12-05 in one `refactor(document)` PR; behaviour unchanged): the refit-pinned
probabilities in `FieldModelTest`, `DocumentCheckTest` and `DocumentCheckReviewFT` as named constants of
`FieldModelFixture` (or a frozen test copy of `field-model.json`); one clamp-and-round helper for `FieldModel`,
`ReadingRecorder` and `DocumentReadingUtils`; the duplicate level columns and the share rounding written once;
`DuplicateFinder.THRESHOLD` moved to `ImportDuplicates`; shared FT document helpers; in `ml/`, one report-section
writer, a common `FIELDS`/`PERSON`, and the equal-width ECE of `kind.py` named apart from the 15-bin ECE of the study.

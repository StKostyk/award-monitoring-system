# ADR-026: Field Model Fitted in Python, Evaluated in Java

**Status**: Accepted  
**Date**: 2026-12-04  
**Author**: Stefan Kostyk  
**Stakeholders**: Faculty secretaries, award owners, system administrators, Thesis Supervisor

---

## Context

Feature 3.3 compared the submitted title, issuer and date of an award with what its certificates read and called a
field `MATCH` when the reading confidence reached 0.7. The reading confidence is the OCR engine's opinion of the
characters, not the probability that the extracted value is the right one: on the real labelled set (3.4.8,
`docs/ml/MODEL_REPORT.md`) the confidence alone scores AUC 0.635 and Brier 0.221 for "the field is wrong", while a
logistic model on the reading features scores AUC 0.946 and Brier 0.057 (leave-one-person-out, 303 rows).

Feature 3.4 therefore shows and compares a calibrated probability that each read field is right (story 3.4.4) and
later chooses the threshold with an error guarantee (3.4.5). The model has to be fitted, compared and calibrated
somewhere, and evaluated on every document check.

### Assumptions
- The models worth shipping are small: a logistic regression, a tree ensemble or a two-layer network over about 20
  encoded features, and a monotone calibration map.
- Refitting happens by hand, a few times a year, after new labelled readings; not inside a request.
- The backend has no ML runtime today, and the demo server has little memory to spare (ADR-021, ADR-025).

## Decision

### Chosen Approach
The models are fitted in Python outside the application (`ml/study*.py`, run by hand like the OCR bench) and the
chosen one is written to a versioned JSON file, `backend/src/main/resources/ocr/field-model.json`. The backend
evaluates it in plain Java (`FieldModel`):

1. Encode the features stored with the field (`parsed_metadata.fields.<field>.features`, `ReadingFeaturesUtils`)
   in the file's order: identity, `abs` or `log1p` for numbers, one-hot for field, rule and source; an absent value
   is 0, as in training.
2. Standardise with the file's mean and scale, take the dot product with the coefficients plus the intercept, and
   apply the sigmoid: the raw probability that the field is wrong.
3. Apply the calibration map (isotonic: linear interpolation between the points, clipped; or Platt), and show one
   minus the result.
4. A reading stored without features, or with another feature version, goes through the file's fallback map from
   the reading confidence.

The file is refused at start when its `version`, its `featuresVersion` (against `ReadingFeaturesUtils.VERSION`), its
`family` (only `logistic` is evaluated), a feature column or transform, or a parameter length is not the expected
one. A refused file leaves the application up with the model off: the check uses the confidence as in 3.3.3, and the
health component `fieldModel` reports DEGRADED (ranked below UP) with `state: DOWN`. `APP_OCR_MODEL_ENABLED=false`
switches the model off on purpose.

The version a stored check used is the first 16 hex digits of the SHA-256 of the file (`off` while the model is
off), kept in `awards.document_check_model` (V061). At start, the check of every pending award whose stored version
differs is recomputed once and logged with the count.

### Rationale
- Python has the fitting, cross-validation and calibration tools; Java only needs a dot product, a sigmoid and an
  interpolation, about a hundred lines with no dependency.
- A JSON file in the repository is reviewed in the pull request that changes it, its fingerprint versions the
  checks, and it holds coefficients, not documents (PRD 3.4 D2).
- Refusing an unknown file rather than guessing keeps a model trained on another feature set from producing
  confident wrong numbers.

## Consequences

### Positive Consequences
- The pane shows a probability that means what it says (3.4 D3), and 3.4.5 can bound the error of `MATCHES`.
- No new runtime, container or memory on the server.
- Java and Python agree on fixed rows to four decimals (`FieldModelTest`).

### Negative Consequences
- Two implementations of the encoding: a change to the features needs both `ReadingFeaturesUtils` and
  `ml/study_data.py`, and a new `featuresVersion`.
- Only the logistic family is evaluated; shipping a tree ensemble or a network needs Java code first.

### Neutral Consequences
- A new model is a new file in a pull request; the start after the deploy recomputes the open checks.

## Alternatives Considered

### Alternative 1: An ML runtime in the backend (ONNX Runtime, Tribuo, DJL)
- Evaluates any family exported to the format.
- Rejected: native libraries and tens of megabytes for a dot product, a new supply-chain surface, and the
  calibration map still needs custom code.

### Alternative 2: A Python scoring service next to the OCR engine
- One implementation of the encoding.
- Rejected: a network call on every document check and page load, another container on a small server, and a
  failure mode for a computation that cannot fail in-process.

### Alternative 3: Keep the reading confidence and tune one threshold
- No model at all.
- Rejected: the confidence separates right from wrong fields barely better than chance on the real set (AUC 0.635).

## Implementation Notes
- `FieldModel` (component), `FieldModelDefinition` (loaded file), `FieldModelFileUtils` (reading and refusing the
  parts), `FieldModelHealthIndicator`; `DocumentCheck`, `ReadingRecorder`, `DocumentCheckView`, `FieldFlagging` and
  `DocumentVerification` use the probability while the model is on.
- `ml/study_export.py` writes the file; `docs/ml/MODEL_REPORT.md` reports the study it comes from.
- Addendum 3.4.5: the file's `calibrationUnits` (the real set's calibration split, counts per lowest probability
  in hundredths) are read with the model (`FieldModel.shippedUnits`). `LearnThenTestUtils` chooses the one threshold
  on the lowest field probability; `RiskThresholdJob` stores a run in `ocr_risk_thresholds` (reviewer marks once
  there are 200 of them, the shipped counts before), and `RiskThresholds` gives the value in force to
  `DocumentCheck` and `DocumentCheckView`: the latest row, the shipped computation without one, the reading
  threshold 0.7 while the model is off.
- Addendum 3.4.6: the duplicate model follows the same split. `ml/duplicates.py` fits the Fellegi-Sunter model with
  three latent classes by EM and writes `duplicates/duplicate-model.json` (parameters only); `DuplicateModelUtils`
  evaluates and refits it in Java, `DuplicateModelJob` stores each weekly fit in `duplicate_model_fits` (EM on the
  database's candidate pairs once there are 2000, the shipped parameters before), and `DuplicateFinder` keeps the
  pairs whose probability reaches 0.5. No Python runs in production.
- Addendum 9.7.19: both EM fits (the study and the weekly job) run from the heuristic start and 20 seeded random
  starts and keep the run with the highest log-likelihood whose D class passes the check of the job; the study reports
  how far the passing starts differ (`MODEL_REPORT.md`). Each uses its own random generator, so their random starts
  differ; the stored log-likelihood is that of the returned parameters.
- Addendum 3.4.10: the kind word classifier follows the same split, but is evaluated in the OCR engine, which has the
  image. `ml/kind_pages.py` renders synthetic certificate pages (pinned OFL fonts, `ml/kind-fonts.txt`); the ocr
  test `KindFeatureDump` applies the engine's own band finder and features to them and to the real pages, so Python
  never reimplements the features; `ml/kind.py` fits a multinomial logistic model over the kind words and "other"
  on the synthetic bands plus the other persons' weakly labelled real bands, calibrates the page's highest kind
  probability with Platt scaling on leave-one-person-out scores, picks the threshold at 95 % precision and writes
  `ocr/src/main/resources/kind/kind-model.json` with fixed rows for the Java check (`KindModel`, no JSON or ML
  library in the engine: `JsonReader`). The file is refused at start on another version, family, calibration
  method, feature layout or parameter length; the engine then answers without kinds and reports `kindModel: off`.
  The backend takes the kind as the title only when the text has no kind line (`FieldExtractor`, rule `IMAGE`, the
  calibrated probability as its confidence); the field model gains the `IMAGE` category of the rule one-hot.
- Addendum 9.7.20: the review queue in check order no longer assumes that a lower lowest field probability S means
  a likelier wrong document. Each threshold run fits the share of wrong documents as a non-increasing step function
  of S by pool-adjacent-violators over the same calibration bins (`IsotonicErrorUtils`, the weighted least-squares
  and maximum-likelihood fit under that order; neighbouring bins whose shares rise or stay equal are pooled) and
  stores the steps in `ocr_risk_thresholds.error_steps`. `CHECK` awards are ranked by the step S falls in, highest
  estimated error first, and awards of one step by deadline. For estimated errors p and any k, reviewing the k
  awards with the largest p first maximises the expected number of wrong documents among the first k reviewed
  (rearrangement inequality), so this order is optimal for every queue length without a monotonicity assumption:
  the data decide where S does not separate documents (on the shipped counts, S below 0.18 is one step with every
  document wrong). Without a stored run the steps come from the shipped counts; with the model off the queue orders
  by S, which is then the reading confidence.
- Addendum 9.7.21: once the reviewer marks of the window reach `app.ocr.risk.conditional-min-units` documents
  (3000), the job bounds the conditional risk, the share of wrong documents among those at or above the threshold,
  instead of the joint one. Every value 0.99 ... 0.50 is tested by a binomial test on the documents at or above it at
  level δ/50 (Bonferroni), and the most lenient rejected value is chosen: the family-wise error of the 50 tests stays
  within δ, so the bound holds for any value among the rejected ones, and a failing strict value does not end the
  walk. The switch depends on the number of marked documents only, never on their errors, so the guarantee a run
  states holds at level δ whichever procedure ran. Each run stores its `guarantee` (`JOINT` or `CONDITIONAL`, V067);
  the threshold and bound endpoints return it, the batch approval dialog states the conditional bound in its own
  words, and a change of guarantee alone is audited like a change of threshold.
- Addendum 9.7.23: the conditional procedure has its own epsilon, `app.ocr.risk.conditional-epsilon` (0.05); the
  joint one keeps `app.ocr.risk.epsilon` (0.02). At 0.02 a value passes the test at level δ/50 only with at least
  308 error-free documents at or above it, and a simulation at 3000 documents finds a threshold in 0.75 % of the
  runs, so the switch would end batch approval; at 0.05 it finds one in 77 %. A bound of 5 % among the `MATCHES`
  documents is not weaker than the joint 2 % at 30 % of the documents approved together (up to 6.7 % among them).
  Each run stores the epsilon it used, and the bound endpoint and the dialog state that one.
- Addendum 9.7.22: every retraining (`ml/study.py`) compares the chosen model with the (field, rule) lookup on the
  main scheme by the paired cluster bootstrap of the Brier difference. The lookup is shipped only when the whole
  95 % interval lies above 0 (the lookup better) and the real set holds more than 15 persons; with fewer clusters
  the interval is optimistic. A shipped lookup is a file of family `lookup`: the training wrong share and row count
  per (field, rule) cell, the overall share for an unseen cell, no calibration map (`FieldLookup`; the logistic
  family is `FieldLogistic`). On the shipped data the lookup is better (+0.0096 [+0.0067, +0.0107]) but on 8
  persons, so M1 stays shipped; the result is in `results.json` and the model report.

## Compliance & Quality

### Security Implications
- The file is read from the classpath only; no upload or endpoint changes it. The health reason is shown to
  authorised callers only (`show-details: when_authorized`).

### Performance Impact
- About 20 multiplications per field and a scan of 16 calibration points; negligible next to the database reads of a
  check.

### Maintainability
- The refusal rules and the fixed-row comparison catch a file and code that drift apart.

## Related Documents
- PRD `docs/features/epic-03/feature-3.4-recognition-decision-models.md` (D1, D3, story 3.4.4)
- `docs/ml/MODEL_REPORT.md`
- ADR-025 (OCR engine)

## Revision History

| **Date** | **Author** | **Changes** | **Reason** |
|----------|------------|-------------|------------|
| 2026-12-04 | Stefan Kostyk | Initial decision | Story 3.4.4 (SCRUM-221) |
| 2026-12-04 | Stefan Kostyk | Addendum: shipped calibration counts and the threshold in force | Story 3.4.5 (SCRUM-217) |
| 2026-12-04 | Stefan Kostyk | Addendum: duplicate model fitted in Python, evaluated and refitted in Java | Story 3.4.6 (SCRUM-222) |
| 2026-12-04 | Stefan Kostyk | Addendum: kind word classifier fitted in Python, evaluated in the OCR engine | Story 3.4.10 (SCRUM-229) |
| 2026-12-08 | Stefan Kostyk | Addendum: multi-start EM for the duplicate model | Story 9.7.19 (SCRUM-245) |
| 2026-12-08 | Stefan Kostyk | Addendum: review queue ordered by a monotone estimate of document error | Story 9.7.20 (SCRUM-246) |
| 2026-12-08 | Stefan Kostyk | Addendum: conditional guarantee once reviewer marks suffice | Story 9.7.21 (SCRUM-247) |
| 2026-12-08 | Stefan Kostyk | Addendum: comparison with the (field, rule) lookup at every retraining | Story 9.7.22 (SCRUM-248) |
| 2026-12-11 | Stefan Kostyk | Addendum: own epsilon of the conditional guarantee | Story 9.7.23 (SCRUM-266) |

# Model report: wrong-field prediction (Feature 3.4, story 3.4.3)

Model file version 1, trained 2026-12-03; chosen **M1** (M1 logistic (L2)), calibration `platt`.

> Development run on the synthetic set only: no real set was given, so the schemes of AC-3.2 that need it did not run.

Choice rule: lowest Brier score on the main scheme (`synthetic-issuer-5-fold`); among the models whose 95 % cluster bootstrap interval overlaps the winner's, the simplest (M1, M2, M5, M4, M3) is shipped. Values: estimate [95 % interval]. The figures named below are written to the run directory (`--out`), not to the repository.

## synthetic-issuer-5-fold

5 outer folds, 5633 held-out fields, clusters `issuer` (9).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.686 [0.662, 0.764] | 0.577 [0.529, 0.627] | 0.135 [0.104, 0.155] | 0.0037 | 0.0489 | 0.443 [0.364, 0.493] | 0.050 [0.037, 0.078] |
| M1 logistic (L2) | 0.912 [0.880, 0.935] | 0.793 [0.703, 0.853] | 0.098 [0.086, 0.115] | 0.0009 | 0.0854 | 0.296 [0.260, 0.346] | 0.020 [0.016, 0.092] |
| M2 logistic + issuer intercept | 0.910 [0.878, 0.932] | 0.790 [0.694, 0.851] | 0.100 [0.085, 0.117] | 0.0010 | 0.0840 | 0.300 [0.262, 0.353] | 0.022 [0.019, 0.093] |
| M3 random forest | 0.924 [0.898, 0.943] | 0.833 [0.779, 0.877] | 0.087 [0.074, 0.098] | 0.0018 | 0.0980 | 0.263 [0.230, 0.296] | 0.024 [0.016, 0.079] |
| M4 gradient boosting | 0.913 [0.893, 0.937] | 0.807 [0.750, 0.853] | 0.085 [0.072, 0.094] | 0.0051 | 0.1019 | 0.263 [0.233, 0.294] | 0.045 [0.028, 0.079] |
| M5 neural network | 0.917 [0.893, 0.939] | 0.824 [0.768, 0.870] | 0.089 [0.076, 0.097] | 0.0020 | 0.0975 | 0.276 [0.246, 0.300] | 0.030 [0.025, 0.084] |

Figures: `reliability-synthetic-issuer-5-fold.png`, `roc-synthetic-issuer-5-fold.png`, `pr-synthetic-issuer-5-fold.png`.

## Calibration (AC-3.4)

| Model | Kept |
|---|---|
| M1 logistic (L2) | platt |
| M2 logistic + issuer intercept | platt |
| M3 random forest | platt |
| M4 gradient boosting | isotonic |
| M5 neural network | platt |

## Cost per document (AC-3.5)

2875 documents, 1285 with a wrong field; cost in units of one unnecessary review (a reviewed document without an error), a passed document with an error costs the ratio.

| c_miss / c_review | Bayes τ* | Cost at τ* | Reviewed at τ* | 0.7 rule | Reviewed (0.7) | Best τ | Cost at best τ | Review all | Review none |
|---|---|---|---|---|---|---|---|---|---|
| 5 | 0.167 | 0.496 | 0.84 | 0.986 | 0.50 | 0.02 | 0.471 | 0.553 | 2.235 |
| 10 | 0.091 | 0.531 | 0.87 | 1.767 | 0.50 | 0.02 | 0.478 | 0.553 | 4.470 |
| 20 | 0.048 | 0.592 | 0.89 | 3.328 | 0.50 | 0.01 | 0.482 | 0.553 | 8.939 |

Figure: `cost.png`.

## Learning curve

| Share kept | Documents per fold | Brier |
|---|---|---|
| 0.25 | 575 | 0.1084 |
| 0.50 | 1150 | 0.1026 |
| 0.75 | 1725 | 0.0993 |
| 1.00 | 2300 | 0.0982 |

Figure: `learning-curve.png`.

## Shipped file

`field-model.json`: family `logistic`, 20 features (features version 1), fallback calibration of the raw confidence, 2875 calibration units (1285 wrong, source `synthetic`) for 3.4.5.

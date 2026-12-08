# Model report: wrong-field prediction (Feature 3.4, story 3.4.3)

Model file version 1, trained 2026-12-04; chosen **M1** (M1 logistic (L2)), calibration `platt`.

Choice rule: lowest Brier score on the main scheme (`leave-one-person-out`); among the models whose 95 % cluster bootstrap interval overlaps the winner's, the simplest (M1, M2, M5, M4, M3) is shipped. Values: estimate [95 % interval]. The figures named below are written to the run directory (`--out`), not to the repository. The two baselines predict the training wrong share of the row's field, or of its field and extraction rule; a model that does not beat them adds nothing over the rule that fired.

## Real set

206 documents with at least one read field, 326 field rows, 8 persons; the two largest persons hold 81% of the rows, so the leave-one-person-out intervals rest on few clusters. Rows by kind: school 18, science 13, sport 281, university 14. A field the engine did not find gives no row.

| Field | Rule | Rows | Wrong |
|---|---|---|---|
| awardDate | FALLBACK | 7 | 0 |
| awardDate | POSITIONAL | 46 | 1 |
| awardingOrganization | ANCHORED | 25 | 7 |
| awardingOrganization | FALLBACK | 31 | 27 |
| awardingOrganization | POSITIONAL | 10 | 1 |
| titleUk | ANCHORED | 83 | 0 |
| titleUk | GUESSED | 10 | 0 |
| titleUk | IMAGE | 106 | 3 |
| titleUk | POSITIONAL | 8 | 7 |

## Labels

- Title: the printed document-type line (Подяка, Диплом, Почесна грамота, Dyplom), not the reason or the event.
- Issuer: the body that signs and stamps, in the nominative, never a person; a ministry header on a school blank is not the issuer, a Подяка signed by the ministry is; of several co-granting bodies, the first.
- Date: the issue date; a range gives its last day; a year or a month alone gives no date.
- A certificate shared by several persons is kept once; certificates in other languages are kept.
- A read value is wrong when it differs from the label under the comparison of `ml/compare.py` (case, spacing, quotes, apostrophes and dashes folded; for the issuer also another form of the same known issuer).

## leave-one-person-out

8 outer folds, 326 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.784 [0.677, 0.862] | 0.473 [0.369, 0.594] | 0.085 [0.073, 0.128] | 0.0019 | 0.0413 | 0.327 [0.263, 0.416] | 0.035 [0.027, 0.143] |
| M1 logistic (L2) | 0.915 [0.845, 0.953] | 0.796 [0.739, 0.910] | 0.056 [0.038, 0.069] | 0.0017 | 0.0624 | 0.209 [0.161, 0.275] | 0.031 [0.032, 0.104] |
| M2 logistic + issuer intercept | 0.915 [0.853, 0.955] | 0.792 [0.733, 0.891] | 0.059 [0.041, 0.071] | 0.0021 | 0.0618 | 0.213 [0.160, 0.280] | 0.038 [0.032, 0.092] |
| M3 random forest | 0.881 [0.824, 0.950] | 0.693 [0.568, 0.869] | 0.066 [0.037, 0.086] | 0.0054 | 0.0551 | 0.452 [0.208, 0.660] | 0.050 [0.033, 0.083] |
| M4 gradient boosting | 0.889 [0.843, 0.971] | 0.766 [0.706, 0.914] | 0.065 [0.041, 0.070] | 0.0072 | 0.0589 | 0.236 [0.173, 0.256] | 0.060 [0.044, 0.089] |
| M5 neural network | 0.849 [0.812, 0.934] | 0.583 [0.495, 0.812] | 0.078 [0.057, 0.098] | 0.0022 | 0.0469 | 0.282 [0.206, 0.349] | 0.037 [0.030, 0.113] |
| Baseline: wrong share per field | 0.814 [0.741, 0.875] | 0.401 [0.368, 0.595] | 0.085 [0.070, 0.104] | 0.0062 | 0.0375 | 0.315 [0.241, 0.573] | 0.052 [0.028, 0.138] |
| Baseline: wrong share per (field, rule) | 0.917 [0.875, 0.956] | 0.724 [0.671, 0.895] | 0.047 [0.028, 0.060] | 0.0023 | 0.0741 | 0.270 [0.175, 0.436] | 0.035 [0.025, 0.065] |

Brier difference M1 minus baseline, paired cluster bootstrap (the same resampled clusters score both): below 0 the model is better. Figure: `brier-difference.png`.

| Baseline | Difference [95 % interval] | Bootstrap p | Interval holds 0 |
|---|---|---|---|
| Baseline: wrong share per field | -0.0287 [-0.0452, -0.0242] | < 0.001 | no |
| Baseline: wrong share per (field, rule) | +0.0096 [+0.0067, +0.0107] | < 0.001 | no |

The resampling unit has 8 clusters: with few clusters the interval is narrow and the p-value optimistic, and a p below 1/rounds only means no resample crossed 0.

Figures: `reliability-leave-one-person-out.png`, `roc-leave-one-person-out.png`, `pr-leave-one-person-out.png`.

## issuer-5-fold

4 outer folds, 326 held-out fields, clusters `issuer` (4).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.780 [0.756, 0.932] | 0.485 [0.465, 0.786] | 0.111 [0.092, 0.188] | 0.0236 | 0.0368 | 0.847 [0.284, 0.879] | 0.128 [0.093, 0.214] |
| M1 logistic (L2) | 0.883 [0.868, 1.000] | 0.478 [0.472, 1.000] | 0.134 [0.106, 0.150] | 0.0637 | 0.0510 | 0.657 [0.348, 0.672] | 0.192 [0.166, 0.220] |
| M2 logistic + issuer intercept | 0.899 [0.877, 1.000] | 0.517 [0.506, 1.000] | 0.123 [0.009, 0.129] | 0.0621 | 0.0545 | 0.559 [0.065, 0.586] | 0.200 [0.059, 0.221] |
| M3 random forest | 0.581 [0.504, 1.000] | 0.274 [0.124, 1.000] | 0.146 [0.007, 0.154] | 0.0404 | 0.0070 | 0.539 [0.067, 1.985] | 0.191 [0.063, 0.208] |
| M4 gradient boosting | 0.541 [0.504, 1.000] | 0.232 [0.124, 1.000] | 0.138 [0.079, 0.146] | 0.0312 | 0.0045 | 0.493 [0.229, 1.373] | 0.171 [0.116, 0.176] |
| M5 neural network | 0.888 [0.874, 1.000] | 0.551 [0.540, 1.000] | 0.130 [0.124, 0.221] | 0.0588 | 0.0466 | 0.706 [0.449, 0.719] | 0.127 [0.118, 0.267] |
| Baseline: wrong share per field | 0.818 [0.776, 1.000] | 0.407 [0.392, 1.000] | 0.138 [0.068, 0.185] | 0.0495 | 0.0369 | 1.523 [0.216, 1.610] | 0.153 [0.140, 0.255] |
| Baseline: wrong share per (field, rule) | 0.931 [0.918, 1.000] | 0.732 [0.686, 1.000] | 0.048 [0.006, 0.052] | 0.0036 | 0.0709 | 0.447 [0.047, 0.479] | 0.035 [0.029, 0.064] |

Brier difference M1 minus baseline, paired cluster bootstrap (the same resampled clusters score both): below 0 the model is better. Figure: `brier-difference.png`.

| Baseline | Difference [95 % interval] | Bootstrap p | Interval holds 0 |
|---|---|---|---|
| Baseline: wrong share per field | -0.0037 [-0.0662, +0.0650] | 0.492 | yes |
| Baseline: wrong share per (field, rule) | +0.0856 [+0.0813, +0.1420] | < 0.001 | no |

The resampling unit has 4 clusters: with few clusters the interval is narrow and the p-value optimistic, and a p below 1/rounds only means no resample crossed 0.

Figures: `reliability-issuer-5-fold.png`, `roc-issuer-5-fold.png`, `pr-issuer-5-fold.png`.

## synthetic-to-real

1 outer folds, 326 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.786 [0.752, 0.854] | 0.467 [0.429, 0.589] | 0.095 [0.086, 0.133] | 0.0049 | 0.0330 | 0.338 [0.309, 0.420] | 0.046 [0.046, 0.130] |
| M1 logistic (L2) | 0.663 [0.606, 0.767] | 0.558 [0.494, 0.714] | 0.098 [0.086, 0.118] | 0.0234 | 0.0462 | 0.427 [0.360, 0.489] | 0.119 [0.111, 0.176] |
| M2 logistic + issuer intercept | 0.674 [0.613, 0.776] | 0.559 [0.485, 0.722] | 0.099 [0.086, 0.122] | 0.0216 | 0.0451 | 0.433 [0.368, 0.508] | 0.120 [0.103, 0.175] |
| M3 random forest | 0.712 [0.658, 0.816] | 0.547 [0.494, 0.721] | 0.147 [0.130, 0.177] | 0.0725 | 0.0480 | 0.523 [0.440, 0.570] | 0.182 [0.163, 0.261] |
| M4 gradient boosting | 0.714 [0.658, 0.814] | 0.427 [0.298, 0.672] | 0.182 [0.149, 0.208] | 0.0819 | 0.0213 | 0.592 [0.483, 0.652] | 0.188 [0.169, 0.219] |
| M5 neural network | 0.476 [0.385, 0.582] | 0.284 [0.211, 0.403] | 0.320 [0.286, 0.462] | 0.2112 | 0.0119 | 1.331 [1.191, 1.810] | 0.365 [0.340, 0.512] |
| Baseline: wrong share per field | 0.326 [0.255, 0.347] | 0.139 [0.131, 0.194] | 0.150 [0.142, 0.207] | 0.0607 | 0.0345 | 0.517 [0.481, 0.731] | 0.211 [0.200, 0.289] |
| Baseline: wrong share per (field, rule) | 0.560 [0.528, 0.603] | 0.306 [0.260, 0.388] | 0.109 [0.102, 0.155] | 0.0488 | 0.0493 | 0.612 [0.513, 0.750] | 0.146 [0.136, 0.212] |

Brier difference M1 minus baseline, paired cluster bootstrap (the same resampled clusters score both): below 0 the model is better. Figure: `brier-difference.png`.

| Baseline | Difference [95 % interval] | Bootstrap p | Interval holds 0 |
|---|---|---|---|
| Baseline: wrong share per field | -0.0528 [-0.1026, -0.0429] | < 0.001 | no |
| Baseline: wrong share per (field, rule) | -0.0118 [-0.0537, -0.0006] | 0.036 | no |

The resampling unit has 8 clusters: with few clusters the interval is narrow and the p-value optimistic, and a p below 1/rounds only means no resample crossed 0.

Figures: `reliability-synthetic-to-real.png`, `roc-synthetic-to-real.png`, `pr-synthetic-to-real.png`.

## synthetic-plus-real

8 outer folds, 326 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.770 [0.725, 0.847] | 0.446 [0.411, 0.587] | 0.095 [0.085, 0.133] | 0.0064 | 0.0290 | 0.338 [0.308, 0.421] | 0.055 [0.048, 0.135] |
| M1 logistic (L2) | 0.742 [0.706, 0.840] | 0.627 [0.571, 0.799] | 0.082 [0.069, 0.093] | 0.0156 | 0.0527 | 0.328 [0.275, 0.358] | 0.100 [0.087, 0.135] |
| M2 logistic + issuer intercept | 0.755 [0.714, 0.847] | 0.636 [0.581, 0.813] | 0.082 [0.070, 0.095] | 0.0128 | 0.0508 | 0.330 [0.281, 0.370] | 0.085 [0.077, 0.134] |
| M3 random forest | 0.796 [0.739, 0.909] | 0.660 [0.586, 0.825] | 0.077 [0.062, 0.090] | 0.0062 | 0.0473 | 0.287 [0.228, 0.330] | 0.059 [0.052, 0.105] |
| M4 gradient boosting | 0.801 [0.757, 0.939] | 0.662 [0.605, 0.867] | 0.080 [0.062, 0.089] | 0.0067 | 0.0463 | 0.312 [0.213, 0.343] | 0.069 [0.063, 0.096] |
| M5 neural network | 0.717 [0.644, 0.861] | 0.578 [0.498, 0.772] | 0.088 [0.070, 0.100] | 0.0114 | 0.0405 | 0.346 [0.276, 0.407] | 0.085 [0.076, 0.131] |
| Baseline: wrong share per field | 0.327 [0.265, 0.352] | 0.111 [0.109, 0.164] | 0.144 [0.136, 0.195] | 0.0534 | 0.0320 | 0.487 [0.454, 0.680] | 0.201 [0.189, 0.271] |
| Baseline: wrong share per (field, rule) | 0.794 [0.723, 0.868] | 0.538 [0.466, 0.736] | 0.103 [0.095, 0.144] | 0.0413 | 0.0526 | 0.380 [0.348, 0.545] | 0.132 [0.117, 0.202] |

Brier difference M1 minus baseline, paired cluster bootstrap (the same resampled clusters score both): below 0 the model is better. Figure: `brier-difference.png`.

| Baseline | Difference [95 % interval] | Bootstrap p | Interval holds 0 |
|---|---|---|---|
| Baseline: wrong share per field | -0.0620 [-0.1191, -0.0501] | < 0.001 | no |
| Baseline: wrong share per (field, rule) | -0.0207 [-0.0688, -0.0129] | < 0.001 | no |

The resampling unit has 8 clusters: with few clusters the interval is narrow and the p-value optimistic, and a p below 1/rounds only means no resample crossed 0.

Figures: `reliability-synthetic-plus-real.png`, `roc-synthetic-plus-real.png`, `pr-synthetic-plus-real.png`.

## Calibration (AC-3.4)

| Model | Kept |
|---|---|
| M1 logistic (L2) | platt |
| M2 logistic + issuer intercept | platt |
| M3 random forest | isotonic |
| M4 gradient boosting | platt |
| M5 neural network | platt |

## Cost per document (AC-3.5)

206 documents, 46 with a wrong field; cost in units of one unnecessary review (a reviewed document without an error), a passed document with an error costs the ratio.

| c_miss / c_review | Bayes τ* | Cost at τ* | Reviewed at τ* | 0.7 rule | Reviewed (0.7) | Best τ | Cost at best τ | Review all | Review none |
|---|---|---|---|---|---|---|---|---|---|
| 5 | 0.167 | 0.306 | 0.27 | 0.432 | 0.33 | 0.13 | 0.291 | 0.777 | 1.117 |
| 10 | 0.091 | 0.505 | 0.35 | 0.699 | 0.33 | 0.10 | 0.485 | 0.777 | 2.233 |
| 20 | 0.048 | 0.534 | 0.66 | 1.233 | 0.33 | 0.04 | 0.578 | 0.777 | 4.466 |

Figure: `cost.png`.

## Learning curve

| Share kept | Documents per fold | Brier |
|---|---|---|
| 0.25 | 45 | 0.0718 |
| 0.50 | 90 | 0.0734 |
| 0.75 | 135 | 0.0643 |
| 1.00 | 180 | 0.0565 |

Figure: `learning-curve.png`.

## Baseline check (9.7.22)

Every retraining compares M1 with the baseline: wrong share per (field, rule) on `leave-one-person-out`. The lookup replaces the chosen model only when the 95 % paired interval of the Brier difference lies entirely above 0 and the real set holds more than 15 persons (fewer clusters give an optimistic interval).

Difference M1 minus lookup: +0.0096 [+0.0067, +0.0107]; 8 persons; the lookup predicts better, but the real set is too small to switch: the chosen model is shipped (`M1`).

## Shipped file

`field-model.json`: family `logistic` fitted on the real rows of the main scheme, 20 features (features version 1), fallback calibration of the raw confidence, 206 calibration units (46 wrong, source `real`) for 3.4.5.

## Duplicate model (3.4.6)

Fellegi-Sunter with three latent classes (duplicate, series, unrelated) by EM, against the two-class EM baseline, supervised parameters and the rule before 3.4.6 (same date, title similarity ≥ 0.6). A pair is a possible duplicate at P(D | γ) ≥ 0.5 with a title similarity of at least 0.5; intervals are 95 % percentile intervals of a bootstrap over persons.

**synthetic (held out)**: 1190 awards, 732 candidate pairs, 147 duplicates, 178 series pairs (0 duplicates below the candidate similarity).

| Method | Precision | Recall | F1 |
|---|---|---|---|
| rule | 0.858 [0.784, 0.930] | 0.619 [0.539, 0.700] | 0.719 [0.651, 0.780] |
| EM, 3 classes | 0.903 [0.850, 0.953] | 0.952 [0.912, 0.987] | 0.927 [0.893, 0.958] |
| EM, 2 classes | 0.333 [0.296, 0.369] | 1.000 [1.000, 1.000] | 0.500 [0.457, 0.540] |
| supervised | 0.897 [0.838, 0.952] | 0.952 [0.914, 0.986] | 0.924 [0.890, 0.956] |

**real**: 215 awards, 2322 candidate pairs, 3 duplicates, 1375 series pairs (0 duplicates below the candidate similarity).

| Method | Precision | Recall | F1 |
|---|---|---|---|
| rule | 0.143 [0.000, 0.167] | 1.000 [0.000, 1.000] | 0.250 [0.000, 0.286] |
| EM, 3 classes | 0.120 [0.000, 0.154] | 1.000 [0.000, 1.000] | 0.214 [0.000, 0.267] |
| EM, 2 classes | 0.002 [0.000, 0.003] | 1.000 [0.000, 1.000] | 0.005 [0.000, 0.006] |
| supervised | 0.120 [0.000, 0.154] | 1.000 [0.000, 1.000] | 0.214 [0.000, 0.267] |

The real set holds few duplicate pairs (`sameAs`), so its intervals are wide; its false matches are different certificates of one person with a similar title on a near date, and the rule has them too.

Shipped parameters: EM on 3235 candidate pairs, 119 iterations, duplicate share 0.06906.

Dependence on the start: EM ran from the heuristic start and 20 random starts; 21 of 21 pass the D-class check of the backend and end at most 0.116 below the best log-likelihood (1 within 0.001); the shipped parameters come from random start 1. Over the observed comparison vectors, P(D | γ) of a passing start differs from the shipped one by at most 0.0043, and the possible-duplicate decisions agree on at least 100.0 % of the candidate pairs.

## Kind word classifier (3.4.10)

Run 2026-12-04.

- Synthetic bands: 8741 (194 ambiguous dropped); 5-fold accuracy by C {'0.01': 0.9667, '0.03': 0.9697, '0.1': 0.9706, '0.3': 0.9713, '1.0': 0.9708}, chosen C 0.3.
- Real documents read by OCR: 209 of 8 persons; truth {'certificate': 5, 'диплом': 97, 'подяка': 16, 'dyplom': 4, 'other': 13, 'diploma': 4, 'грамота': 67, 'сертифікат': 3}.
- Reproduce: `python ml/kind_pages.py fonts`, `python ml/kind_pages.py render --count 3000`; in `ocr/` `mvnw test -Dtest=KindFeatureDump -Dkind.in=../build/ml/kind-pages -Dkind.out=../build/ml/kind-synth` and the same with `-Dkind.in=<dir> -Dkind.out=<dir>/ml/kind-real` (after `python ml/kind_pages.py pdf-pages --private <dir>`); then `python ml/kind.py --synthetic build/ml/kind-synth --pages build/ml/kind-pages --private <dir> --publish`.

Synthetic training only: top-1 kind right 64.6%; leave-one-person-out Platt ECE 0.051; threshold 0.62: 124 answered, 118 right (precision 0.9516, 95 % interval [0.898, 0.982]); without a kind line in the text 115: 55 answered, 51 right; wrong above the threshold {'dyplom->грамота': 1, 'диплом->посвідчення': 1, 'подяка->сертифікат': 1, 'диплом->грамота': 1, 'подяка->свідоцтво': 1, 'сертифікат->подяка': 1}.

Synthetic and the other persons' weakly labelled bands (shipped): top-1 kind right 69.4%; leave-one-person-out Platt ECE 0.089; threshold 0.63: 133 answered, 128 right (precision 0.9624, 95 % interval [0.914, 0.988]); without a kind line in the text 115: 59 answered, 55 right; wrong above the threshold {'other->диплом': 1, 'грамота->диплом': 1, 'подяка->сертифікат': 1, 'подяка->диплом': 1, 'диплом->грамота': 1}.

Shipped `kind-model.json` 1ff204b0e525f199.

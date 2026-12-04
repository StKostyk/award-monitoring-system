# Model report: wrong-field prediction (Feature 3.4, story 3.4.3)

Model file version 1, trained 2026-12-04; chosen **M1** (M1 logistic (L2)), calibration `isotonic`.

Choice rule: lowest Brier score on the main scheme (`leave-one-person-out`); among the models whose 95 % cluster bootstrap interval overlaps the winner's, the simplest (M1, M2, M5, M4, M3) is shipped. Values: estimate [95 % interval]. The figures named below are written to the run directory (`--out`), not to the repository. The two baselines predict the training wrong share of the row's field, or of its field and extraction rule; a model that does not beat them adds nothing over the rule that fired.

## Real set

186 documents with at least one read field, 303 field rows, 8 persons; the two largest persons hold 81% of the rows, so the leave-one-person-out intervals rest on few clusters. Rows by kind: school 14, science 13, sport 264, university 12. A field the engine did not find gives no row.

| Field | Rule | Rows | Wrong |
|---|---|---|---|
| awardDate | FALLBACK | 7 | 0 |
| awardDate | POSITIONAL | 46 | 1 |
| awardingOrganization | ANCHORED | 25 | 25 |
| awardingOrganization | FALLBACK | 33 | 29 |
| awardingOrganization | POSITIONAL | 10 | 10 |
| titleUk | ANCHORED | 74 | 23 |
| titleUk | GUESSED | 13 | 5 |
| titleUk | POSITIONAL | 95 | 92 |

## Labels

- Title: the printed document-type line (Подяка, Диплом, Почесна грамота, Dyplom), not the reason or the event.
- Issuer: the body that signs and stamps, in the nominative, never a person; a ministry header on a school blank is not the issuer, a Подяка signed by the ministry is; of several co-granting bodies, the first.
- Date: the issue date; a range gives its last day; a year or a month alone gives no date.
- A certificate shared by several persons is kept once; certificates in other languages are kept.
- A read value is wrong when it differs from the label under the comparison of `ml/compare.py` (case, spacing, quotes, apostrophes and dashes folded; for the issuer also another form of the same known issuer).

## leave-one-person-out

8 outer folds, 303 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.635 [0.591, 0.744] | 0.743 [0.698, 0.779] | 0.221 [0.198, 0.243] | 0.0166 | 0.0345 | 0.698 [0.568, 0.947] | 0.094 [0.063, 0.210] |
| M1 logistic (L2) | 0.946 [0.932, 0.991] | 0.947 [0.929, 0.993] | 0.057 [0.029, 0.070] | 0.0050 | 0.1792 | 0.231 [0.122, 0.264] | 0.049 [0.043, 0.079] |
| M2 logistic + issuer intercept | 0.943 [0.929, 0.979] | 0.946 [0.929, 0.990] | 0.052 [0.027, 0.060] | 0.0042 | 0.1795 | 0.254 [0.172, 0.441] | 0.049 [0.041, 0.073] |
| M3 random forest | 0.950 [0.922, 0.985] | 0.940 [0.915, 0.989] | 0.058 [0.040, 0.073] | 0.0060 | 0.1845 | 0.251 [0.154, 0.366] | 0.059 [0.044, 0.088] |
| M4 gradient boosting | 0.959 [0.942, 0.987] | 0.971 [0.955, 0.993] | 0.053 [0.030, 0.061] | 0.0030 | 0.1864 | 0.212 [0.138, 0.254] | 0.046 [0.038, 0.088] |
| M5 neural network | 0.930 [0.905, 0.966] | 0.938 [0.907, 0.973] | 0.073 [0.049, 0.096] | 0.0073 | 0.1676 | 0.380 [0.210, 0.632] | 0.059 [0.051, 0.120] |
| Baseline: wrong share per field | 0.763 [0.706, 0.797] | 0.807 [0.762, 0.837] | 0.154 [0.146, 0.194] | 0.0119 | 0.0813 | 0.497 [0.438, 0.787] | 0.081 [0.045, 0.192] |
| Baseline: wrong share per (field, rule) | 0.927 [0.908, 0.961] | 0.948 [0.933, 0.968] | 0.092 [0.068, 0.108] | 0.0128 | 0.1554 | 0.334 [0.238, 0.548] | 0.074 [0.033, 0.141] |

Figures: `reliability-leave-one-person-out.png`, `roc-leave-one-person-out.png`, `pr-leave-one-person-out.png`.

## issuer-5-fold

4 outer folds, 303 held-out fields, clusters `issuer` (4).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.645 [0.638, 0.944] | 0.759 [0.755, 0.889] | 0.300 [0.174, 0.308] | 0.1036 | 0.0400 | 2.312 [0.498, 2.462] | 0.264 [0.178, 0.278] |
| M1 logistic (L2) | 0.874 [0.873, 1.000] | 0.891 [0.889, 1.000] | 0.155 [0.115, 0.157] | 0.0438 | 0.1215 | 1.743 [0.367, 1.857] | 0.163 [0.151, 0.223] |
| M2 logistic + issuer intercept | 0.876 [0.876, 1.000] | 0.893 [0.891, 1.000] | 0.149 [0.102, 0.151] | 0.0347 | 0.1242 | 1.694 [0.359, 1.806] | 0.136 [0.130, 0.209] |
| M3 random forest | 0.564 [0.508, 1.000] | 0.657 [0.628, 1.000] | 0.242 [0.066, 0.255] | 0.0390 | 0.0280 | 0.667 [0.185, 0.703] | 0.178 [0.119, 0.182] |
| M4 gradient boosting | 0.580 [0.508, 1.000] | 0.661 [0.628, 1.000] | 0.237 [0.000, 0.255] | 0.0324 | 0.0240 | 0.653 [0.000, 0.702] | 0.160 [0.000, 0.179] |
| M5 neural network | 0.889 [0.886, 0.972] | 0.901 [0.898, 0.968] | 0.121 [0.078, 0.123] | 0.0256 | 0.1362 | 1.614 [0.332, 1.692] | 0.112 [0.086, 0.127] |
| Baseline: wrong share per field | 0.777 [0.769, 0.919] | 0.806 [0.802, 0.934] | 0.232 [0.160, 0.237] | 0.0900 | 0.0858 | 0.784 [0.449, 0.813] | 0.243 [0.156, 0.285] |
| Baseline: wrong share per (field, rule) | 0.877 [0.876, 1.000] | 0.892 [0.890, 1.000] | 0.156 [0.041, 0.166] | 0.0617 | 0.1433 | 1.748 [0.176, 1.881] | 0.184 [0.144, 0.195] |

Figures: `reliability-issuer-5-fold.png`, `roc-issuer-5-fold.png`, `pr-issuer-5-fold.png`.

## synthetic-to-real

1 outer folds, 303 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.669 [0.630, 0.784] | 0.761 [0.715, 0.796] | 0.290 [0.244, 0.318] | 0.0969 | 0.0436 | 0.808 [0.702, 0.879] | 0.263 [0.214, 0.308] |
| M1 logistic (L2) | 0.684 [0.649, 0.770] | 0.805 [0.784, 0.843] | 0.281 [0.217, 0.309] | 0.1062 | 0.0655 | 1.062 [0.739, 1.282] | 0.247 [0.206, 0.295] |
| M2 logistic + issuer intercept | 0.676 [0.641, 0.770] | 0.802 [0.783, 0.842] | 0.281 [0.218, 0.309] | 0.1071 | 0.0636 | 1.125 [0.776, 1.348] | 0.244 [0.200, 0.297] |
| M3 random forest | 0.759 [0.722, 0.829] | 0.864 [0.833, 0.895] | 0.237 [0.186, 0.260] | 0.0818 | 0.0842 | 0.940 [0.679, 1.040] | 0.211 [0.186, 0.253] |
| M4 gradient boosting | 0.735 [0.703, 0.778] | 0.838 [0.817, 0.866] | 0.270 [0.218, 0.294] | 0.1367 | 0.1036 | 0.930 [0.714, 1.032] | 0.278 [0.211, 0.305] |
| M5 neural network | 0.705 [0.678, 0.736] | 0.803 [0.730, 0.819] | 0.285 [0.267, 0.304] | 0.1051 | 0.0619 | 1.259 [1.079, 1.504] | 0.246 [0.233, 0.329] |
| Baseline: wrong share per field | 0.638 [0.518, 0.673] | 0.686 [0.532, 0.723] | 0.320 [0.312, 0.338] | 0.1710 | 0.0898 | 0.885 [0.859, 0.997] | 0.317 [0.283, 0.338] |
| Baseline: wrong share per (field, rule) | 0.696 [0.646, 0.715] | 0.819 [0.783, 0.832] | 0.255 [0.224, 0.274] | 0.1398 | 0.1188 | 1.737 [1.210, 2.024] | 0.275 [0.238, 0.311] |

Figures: `reliability-synthetic-to-real.png`, `roc-synthetic-to-real.png`, `pr-synthetic-to-real.png`.

## synthetic-plus-real

8 outer folds, 303 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.651 [0.618, 0.765] | 0.769 [0.720, 0.812] | 0.285 [0.238, 0.313] | 0.0912 | 0.0439 | 0.792 [0.682, 0.862] | 0.255 [0.214, 0.302] |
| M1 logistic (L2) | 0.755 [0.719, 0.808] | 0.839 [0.802, 0.873] | 0.229 [0.196, 0.256] | 0.0886 | 0.0963 | 0.699 [0.570, 0.842] | 0.205 [0.165, 0.256] |
| M2 logistic + issuer intercept | 0.755 [0.716, 0.815] | 0.840 [0.808, 0.877] | 0.225 [0.189, 0.252] | 0.0822 | 0.0940 | 0.677 [0.545, 0.800] | 0.201 [0.150, 0.256] |
| M3 random forest | 0.902 [0.865, 0.952] | 0.928 [0.901, 0.972] | 0.136 [0.097, 0.160] | 0.0167 | 0.1164 | 0.426 [0.338, 0.490] | 0.109 [0.104, 0.171] |
| M4 gradient boosting | 0.850 [0.827, 0.883] | 0.899 [0.881, 0.927] | 0.165 [0.141, 0.177] | 0.0277 | 0.1003 | 0.503 [0.426, 0.554] | 0.096 [0.088, 0.198] |
| M5 neural network | 0.921 [0.880, 0.968] | 0.940 [0.905, 0.982] | 0.107 [0.059, 0.135] | 0.0049 | 0.1356 | 0.344 [0.231, 0.426] | 0.052 [0.037, 0.121] |
| Baseline: wrong share per field | 0.605 [0.442, 0.656] | 0.643 [0.476, 0.706] | 0.306 [0.298, 0.318] | 0.1549 | 0.0827 | 0.830 [0.804, 0.927] | 0.296 [0.281, 0.337] |
| Baseline: wrong share per (field, rule) | 0.752 [0.667, 0.771] | 0.842 [0.786, 0.853] | 0.238 [0.206, 0.255] | 0.1312 | 0.1276 | 0.747 [0.648, 0.807] | 0.228 [0.219, 0.301] |

Figures: `reliability-synthetic-plus-real.png`, `roc-synthetic-plus-real.png`, `pr-synthetic-plus-real.png`.

## Calibration (AC-3.4)

| Model | Kept |
|---|---|
| M1 logistic (L2) | isotonic |
| M2 logistic + issuer intercept | isotonic |
| M3 random forest | platt |
| M4 gradient boosting | platt |
| M5 neural network | isotonic |

## Cost per document (AC-3.5)

186 documents, 147 with a wrong field; cost in units of one unnecessary review (a reviewed document without an error), a passed document with an error costs the ratio.

| c_miss / c_review | Bayes τ* | Cost at τ* | Reviewed at τ* | 0.7 rule | Reviewed (0.7) | Best τ | Cost at best τ | Review all | Review none |
|---|---|---|---|---|---|---|---|---|---|
| 5 | 0.167 | 0.108 | 0.83 | 1.425 | 0.60 | 0.05 | 0.108 | 0.210 | 3.952 |
| 10 | 0.091 | 0.161 | 0.83 | 2.769 | 0.60 | 0.05 | 0.161 | 0.210 | 7.903 |
| 20 | 0.048 | 0.269 | 0.83 | 5.457 | 0.60 | 0.00 | 0.204 | 0.210 | 15.806 |

Figure: `cost.png`.

## Learning curve

| Share kept | Documents per fold | Brier |
|---|---|---|
| 0.25 | 41 | 0.0653 |
| 0.50 | 81 | 0.0555 |
| 0.75 | 122 | 0.0477 |
| 1.00 | 163 | 0.0571 |

Figure: `learning-curve.png`.

## Shipped file

`field-model.json`: family `logistic` fitted on the real rows of the main scheme, 20 features (features version 1), fallback calibration of the raw confidence, 186 calibration units (147 wrong, source `real`) for 3.4.5.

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

Shipped parameters: EM on 3235 candidate pairs, 300 iterations, duplicate share 0.06901.

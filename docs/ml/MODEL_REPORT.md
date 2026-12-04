# Model report: wrong-field prediction (Feature 3.4, story 3.4.3)

Model file version 1, trained 2026-12-04; chosen **M1** (M1 logistic (L2)), calibration `platt`.

Choice rule: lowest Brier score on the main scheme (`leave-one-person-out`); among the models whose 95 % cluster bootstrap interval overlaps the winner's, the simplest (M1, M2, M5, M4, M3) is shipped. Values: estimate [95 % interval]. The figures named below are written to the run directory (`--out`), not to the repository. The two baselines predict the training wrong share of the row's field, or of its field and extraction rule; a model that does not beat them adds nothing over the rule that fired.

## Real set

158 documents with at least one read field, 257 field rows, 8 persons; the two largest persons hold 81% of the rows, so the leave-one-person-out intervals rest on few clusters. Rows by kind: school 13, science 13, sport 220, university 11. A field the engine did not find gives no row.

| Field | Rule | Rows | Wrong |
|---|---|---|---|
| awardDate | FALLBACK | 7 | 0 |
| awardDate | POSITIONAL | 46 | 1 |
| awardingOrganization | ANCHORED | 25 | 7 |
| awardingOrganization | FALLBACK | 31 | 27 |
| awardingOrganization | POSITIONAL | 10 | 1 |
| titleUk | ANCHORED | 83 | 0 |
| titleUk | GUESSED | 10 | 0 |
| titleUk | POSITIONAL | 45 | 42 |

## Labels

- Title: the printed document-type line (Подяка, Диплом, Почесна грамота, Dyplom), not the reason or the event.
- Issuer: the body that signs and stamps, in the nominative, never a person; a ministry header on a school blank is not the issuer, a Подяка signed by the ministry is; of several co-granting bodies, the first.
- Date: the issue date; a range gives its last day; a year or a month alone gives no date.
- A certificate shared by several persons is kept once; certificates in other languages are kept.
- A read value is wrong when it differs from the label under the comparison of `ml/compare.py` (case, spacing, quotes, apostrophes and dashes folded; for the issuer also another form of the same known issuer).

## leave-one-person-out

8 outer folds, 257 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.806 [0.722, 0.838] | 0.651 [0.501, 0.739] | 0.134 [0.123, 0.185] | 0.0109 | 0.0896 | 0.476 [0.416, 0.566] | 0.088 [0.048, 0.215] |
| M1 logistic (L2) | 0.935 [0.912, 0.963] | 0.890 [0.877, 0.945] | 0.082 [0.061, 0.095] | 0.0013 | 0.1308 | 0.281 [0.223, 0.328] | 0.030 [0.032, 0.128] |
| M2 logistic + issuer intercept | 0.935 [0.911, 0.963] | 0.890 [0.878, 0.945] | 0.082 [0.062, 0.095] | 0.0013 | 0.1281 | 0.281 [0.223, 0.329] | 0.029 [0.031, 0.129] |
| M3 random forest | 0.940 [0.895, 0.975] | 0.887 [0.856, 0.956] | 0.086 [0.061, 0.109] | 0.0085 | 0.1299 | 0.287 [0.213, 0.403] | 0.067 [0.045, 0.114] |
| M4 gradient boosting | 0.973 [0.951, 0.997] | 0.928 [0.891, 0.994] | 0.056 [0.033, 0.071] | 0.0088 | 0.1642 | 0.199 [0.125, 0.254] | 0.058 [0.049, 0.087] |
| M5 neural network | 0.931 [0.885, 0.952] | 0.862 [0.849, 0.909] | 0.093 [0.075, 0.116] | 0.0049 | 0.1226 | 0.313 [0.264, 0.400] | 0.052 [0.038, 0.139] |
| Baseline: wrong share per field | 0.676 [0.638, 0.763] | 0.420 [0.396, 0.577] | 0.187 [0.161, 0.209] | 0.0175 | 0.0402 | 0.578 [0.482, 0.879] | 0.101 [0.047, 0.260] |
| Baseline: wrong share per (field, rule) | 0.953 [0.941, 0.974] | 0.869 [0.860, 0.963] | 0.055 [0.032, 0.067] | 0.0044 | 0.1546 | 0.276 [0.193, 0.470] | 0.044 [0.029, 0.067] |

Figures: `reliability-leave-one-person-out.png`, `roc-leave-one-person-out.png`, `pr-leave-one-person-out.png`.

## issuer-5-fold

4 outer folds, 257 held-out fields, clusters `issuer` (4).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.821 [0.806, 0.972] | 0.683 [0.670, 0.969] | 0.159 [0.130, 0.243] | 0.0281 | 0.0831 | 1.021 [0.391, 1.072] | 0.143 [0.135, 0.316] |
| M1 logistic (L2) | 0.921 [0.920, 1.000] | 0.732 [0.728, 1.000] | 0.106 [0.099, 0.150] | 0.0220 | 0.1322 | 1.166 [0.299, 1.247] | 0.090 [0.090, 0.265] |
| M2 logistic + issuer intercept | 0.921 [0.921, 1.000] | 0.733 [0.728, 1.000] | 0.104 [0.094, 0.127] | 0.0216 | 0.1322 | 1.157 [0.289, 1.238] | 0.088 [0.087, 0.245] |
| M3 random forest | 0.569 [0.496, 1.000] | 0.378 [0.292, 1.000] | 0.217 [0.084, 0.227] | 0.0260 | 0.0196 | 0.620 [0.273, 0.647] | 0.129 [0.128, 0.251] |
| M4 gradient boosting | 0.586 [0.510, 1.000] | 0.397 [0.305, 1.000] | 0.207 [0.000, 0.224] | 0.0261 | 0.0242 | 0.591 [0.001, 0.640] | 0.131 [0.001, 0.157] |
| M5 neural network | 0.919 [0.918, 1.000] | 0.718 [0.713, 1.000] | 0.113 [0.103, 0.218] | 0.0272 | 0.1377 | 1.295 [0.546, 1.354] | 0.109 [0.093, 0.277] |
| Baseline: wrong share per field | 0.701 [0.690, 0.933] | 0.428 [0.409, 0.939] | 0.247 [0.141, 0.255] | 0.0600 | 0.0328 | 2.074 [0.429, 2.224] | 0.147 [0.142, 0.333] |
| Baseline: wrong share per (field, rule) | 0.961 [0.958, 1.000] | 0.867 [0.859, 1.000] | 0.061 [0.006, 0.066] | 0.0082 | 0.1523 | 0.519 [0.051, 0.562] | 0.055 [0.047, 0.062] |

Figures: `reliability-issuer-5-fold.png`, `roc-issuer-5-fold.png`, `pr-issuer-5-fold.png`.

## synthetic-to-real

1 outer folds, 257 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.815 [0.779, 0.839] | 0.673 [0.589, 0.730] | 0.147 [0.135, 0.192] | 0.0112 | 0.0763 | 0.486 [0.450, 0.591] | 0.088 [0.072, 0.196] |
| M1 logistic (L2) | 0.807 [0.760, 0.854] | 0.776 [0.724, 0.840] | 0.203 [0.183, 0.226] | 0.0825 | 0.0914 | 0.687 [0.619, 0.759] | 0.199 [0.189, 0.261] |
| M2 logistic + issuer intercept | 0.814 [0.764, 0.860] | 0.779 [0.723, 0.846] | 0.210 [0.189, 0.238] | 0.0884 | 0.0886 | 0.741 [0.660, 0.848] | 0.216 [0.192, 0.272] |
| M3 random forest | 0.847 [0.808, 0.887] | 0.801 [0.767, 0.855] | 0.144 [0.128, 0.176] | 0.0488 | 0.1157 | 0.505 [0.428, 0.541] | 0.155 [0.136, 0.254] |
| M4 gradient boosting | 0.820 [0.772, 0.863] | 0.747 [0.698, 0.815] | 0.194 [0.171, 0.227] | 0.0750 | 0.0900 | 0.627 [0.551, 0.674] | 0.182 [0.162, 0.270] |
| M5 neural network | 0.666 [0.617, 0.719] | 0.484 [0.421, 0.597] | 0.301 [0.278, 0.322] | 0.1185 | 0.0312 | 1.425 [1.237, 1.551] | 0.289 [0.265, 0.331] |
| Baseline: wrong share per field | 0.565 [0.414, 0.605] | 0.337 [0.282, 0.394] | 0.234 [0.219, 0.295] | 0.0550 | 0.0347 | 0.708 [0.661, 0.957] | 0.152 [0.131, 0.316] |
| Baseline: wrong share per (field, rule) | 0.863 [0.823, 0.911] | 0.816 [0.775, 0.893] | 0.131 [0.123, 0.179] | 0.0622 | 0.1327 | 0.730 [0.607, 0.873] | 0.162 [0.137, 0.242] |

Figures: `reliability-synthetic-to-real.png`, `roc-synthetic-to-real.png`, `pr-synthetic-to-real.png`.

## synthetic-plus-real

8 outer folds, 257 held-out fields, clusters `person` (8).

| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |
|---|---|---|---|---|---|---|---|
| M0 confidence (isotonic) | 0.804 [0.750, 0.831] | 0.661 [0.567, 0.733] | 0.146 [0.134, 0.192] | 0.0120 | 0.0699 | 0.484 [0.449, 0.591] | 0.087 [0.070, 0.201] |
| M1 logistic (L2) | 0.859 [0.828, 0.895] | 0.822 [0.786, 0.881] | 0.117 [0.106, 0.132] | 0.0120 | 0.1051 | 0.416 [0.362, 0.450] | 0.089 [0.071, 0.158] |
| M2 logistic + issuer intercept | 0.866 [0.836, 0.897] | 0.828 [0.792, 0.884] | 0.118 [0.107, 0.134] | 0.0122 | 0.1047 | 0.421 [0.372, 0.461] | 0.081 [0.071, 0.160] |
| M3 random forest | 0.883 [0.847, 0.936] | 0.849 [0.814, 0.918] | 0.104 [0.084, 0.113] | 0.0085 | 0.1161 | 0.372 [0.280, 0.410] | 0.061 [0.059, 0.122] |
| M4 gradient boosting | 0.879 [0.854, 0.935] | 0.853 [0.820, 0.922] | 0.100 [0.079, 0.115] | 0.0038 | 0.1120 | 0.361 [0.271, 0.412] | 0.051 [0.051, 0.137] |
| M5 neural network | 0.851 [0.793, 0.953] | 0.768 [0.679, 0.888] | 0.121 [0.079, 0.154] | 0.0074 | 0.0973 | 0.419 [0.281, 0.527] | 0.072 [0.060, 0.188] |
| Baseline: wrong share per field | 0.534 [0.331, 0.604] | 0.308 [0.252, 0.384] | 0.229 [0.214, 0.285] | 0.0616 | 0.0434 | 0.678 [0.632, 0.910] | 0.170 [0.136, 0.326] |
| Baseline: wrong share per (field, rule) | 0.890 [0.851, 0.926] | 0.825 [0.787, 0.893] | 0.124 [0.117, 0.166] | 0.0568 | 0.1326 | 0.445 [0.410, 0.623] | 0.156 [0.123, 0.232] |

Figures: `reliability-synthetic-plus-real.png`, `roc-synthetic-plus-real.png`, `pr-synthetic-plus-real.png`.

## Calibration (AC-3.4)

| Model | Kept |
|---|---|
| M1 logistic (L2) | platt |
| M2 logistic + issuer intercept | platt |
| M3 random forest | platt |
| M4 gradient boosting | platt |
| M5 neural network | platt |

## Cost per document (AC-3.5)

158 documents, 76 with a wrong field; cost in units of one unnecessary review (a reviewed document without an error), a passed document with an error costs the ratio.

| c_miss / c_review | Bayes τ* | Cost at τ* | Reviewed at τ* | 0.7 rule | Reviewed (0.7) | Best τ | Cost at best τ | Review all | Review none |
|---|---|---|---|---|---|---|---|---|---|
| 5 | 0.167 | 0.291 | 0.54 | 0.639 | 0.59 | 0.09 | 0.259 | 0.519 | 2.405 |
| 10 | 0.091 | 0.354 | 0.63 | 1.082 | 0.59 | 0.06 | 0.335 | 0.519 | 4.810 |
| 20 | 0.048 | 0.481 | 0.83 | 1.968 | 0.59 | 0.06 | 0.399 | 0.519 | 9.620 |

Figure: `cost.png`.

## Learning curve

| Share kept | Documents per fold | Brier |
|---|---|---|
| 0.25 | 34 | 0.0939 |
| 0.50 | 69 | 0.0815 |
| 0.75 | 104 | 0.0933 |
| 1.00 | 138 | 0.0817 |

Figure: `learning-curve.png`.

## Shipped file

`field-model.json`: family `logistic` fitted on the real rows of the main scheme, 20 features (features version 1), fallback calibration of the raw confidence, 158 calibration units (76 wrong, source `real`) for 3.4.5.

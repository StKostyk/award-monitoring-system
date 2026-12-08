"""Figures and the Markdown report of the model study (3.4.3 AC-3.3, AC-3.5, AC-3.7); aggregates only."""

from __future__ import annotations

from collections import Counter
from pathlib import Path

import matplotlib

matplotlib.use("Agg")

import matplotlib.pyplot as plt  # noqa: E402
from sklearn.metrics import precision_recall_curve, roc_curve  # noqa: E402

import study_metrics  # noqa: E402

NAMES = {"M0": "M0 confidence (isotonic)", "M1": "M1 logistic (L2)", "M2": "M2 logistic + issuer intercept",
         "M3": "M3 random forest", "M4": "M4 gradient boosting", "M5": "M5 neural network"}
BASELINE_NAMES = {"field": "Baseline: wrong share per field", "field+rule": "Baseline: wrong share per (field, rule)"}


def metrics_summary(results: dict) -> dict:
    """Brier, AUC and ECE with intervals per scheme and model, for the model file."""
    return {"mainScheme": results["mainScheme"], "chosen": results["chosen"],
            "rule": "lowest grouped Brier score; the simplest model whose interval overlaps it",
            "schemes": {scheme: {model: {name: [values[name]["value"], values[name]["low"], values[name]["high"]]
                                         for name in ("brier", "auc", "ece")}
                                 for model, values in data["models"].items()}
                        for scheme, data in results["schemes"].items()}}


def real_set(rows: list[dict]) -> dict:
    """Aggregates of the real set: counts, the share of the two largest persons, kinds and (field, rule) cells."""
    persons = Counter(row["person"] for row in rows)
    cells: dict[tuple[str, str], list[int]] = {}
    for row in rows:
        cells.setdefault((row["field"], row["rule"]), []).append(int(row["wrong"]))
    return {"persons": len(persons), "documents": len({row["document"] for row in rows}), "rows": len(rows),
            "largestTwoShare": sum(count for _, count in persons.most_common(2)) / len(rows) if rows else 0.0,
            "kinds": dict(sorted(Counter(row["template"] for row in rows).items())),
            "cells": [{"field": field, "rule": rule, "rows": len(values), "wrong": sum(values)}
                      for (field, rule), values in sorted(cells.items())]}


def _real_set_lines(data: dict) -> list[str]:
    kinds = ", ".join(f"{kind} {count}" for kind, count in data["kinds"].items())
    lines = ["## Real set", "",
             f"{data['documents']} documents with at least one read field, {data['rows']} field rows, "
             f"{data['persons']} persons; the two largest persons hold {data['largestTwoShare']:.0%} of the rows, so "
             "the leave-one-person-out intervals rest on few clusters. Rows by kind: " + kinds + ". A field the "
             "engine did not find gives no row.", "",
             "| Field | Rule | Rows | Wrong |", "|---|---|---|---|"]
    lines += [f"| {cell['field']} | {cell['rule']} | {cell['rows']} | {cell['wrong']} |" for cell in data["cells"]]
    lines += ["", "## Labels", "", *LABEL_RULES, ""]
    return lines


LABEL_RULES = [
    "- Title: the printed document-type line (Подяка, Диплом, Почесна грамота, Dyplom), not the reason or the event.",
    "- Issuer: the body that signs and stamps, in the nominative, never a person; a ministry header on a school "
    "blank is not the issuer, a Подяка signed by the ministry is; of several co-granting bodies, the first.",
    "- Date: the issue date; a range gives its last day; a year or a month alone gives no date.",
    "- A certificate shared by several persons is kept once; certificates in other languages are kept.",
    "- A read value is wrong when it differs from the label under the comparison of `ml/compare.py` (case, "
    "spacing, quotes, apostrophes and dashes folded; for the issuer also another form of the same known issuer).",
]


def _save(figure, path: Path) -> None:
    figure.tight_layout()
    figure.savefig(path, dpi=110, metadata={"Software": None})
    plt.close(figure)


def figures(out: Path, predictions: dict, results: dict) -> None:
    """Reliability, ROC and PR figures per scheme; the cost curves and the learning curve."""
    for scheme, (data, models) in predictions.items():
        reliability, roc, pr = (plt.subplots(figsize=(6, 5)) for _ in range(3))
        reliability[1].plot([0, 1], [0, 1], color="grey", linestyle=":")
        for name, p in models.items():
            bins = study_metrics.equal_mass_bins(p)
            reliability[1].plot([p[b].mean() for b in bins], [data.y[b].mean() for b in bins], marker="o",
                                label=NAMES[name])
            if 0 < data.y.sum() < data.y.size:
                fpr, tpr, _ = roc_curve(data.y, p)
                roc[1].plot(fpr, tpr, label=NAMES[name])
                precision, recall, _ = precision_recall_curve(data.y, p)
                pr[1].plot(recall, precision, label=NAMES[name])
        for (figure, axes), kind, labels in ((reliability, "reliability", ("predicted", "observed wrong share")),
                                             (roc, "roc", ("false positive rate", "true positive rate")),
                                             (pr, "pr", ("recall", "precision"))):
            axes.set_xlabel(labels[0])
            axes.set_ylabel(labels[1])
            axes.set_title(f"{kind.upper() if kind != 'reliability' else 'Reliability'}: {scheme}")
            axes.legend(fontsize=7)
            _save(figure, out / f"{kind}-{scheme}.png")
    _difference_figure(out, results)
    figure, axes = plt.subplots(figsize=(6, 4))
    cost = results["cost"]
    for row in cost["ratios"]:
        line = axes.plot(cost["grid"], cost["curves"][str(row["ratio"])], label=f"c_miss/c_review = {row['ratio']}")
        axes.axhline(row["rule07"], color=line[0].get_color(), linestyle=":")
        axes.axvline(row["bayesThreshold"], color=line[0].get_color(), linestyle="--")
    axes.set_xlabel("threshold on the probability of a wrong field")
    axes.set_ylabel("cost per document (reviews)")
    axes.set_title("Cost; dotted: 0.7 rule, dashed: Bayes threshold")
    axes.legend(fontsize=7)
    _save(figure, out / "cost.png")
    figure, axes = plt.subplots(figsize=(6, 4))
    curve = results["learningCurve"]
    axes.plot([row["documents"] for row in curve], [row["brier"] for row in curve], marker="o")
    axes.set_xlabel("training documents per fold")
    axes.set_ylabel("Brier score")
    axes.set_title(f"Learning curve: {results['chosen']}")
    _save(figure, out / "learning-curve.png")


def _difference_row(label: str, value: dict) -> str:
    if value["low"] is None or value["rounds"] < 1:
        return f"| {label} | {value['value']:+.4f} [n/a, n/a] | n/a | n/a |"
    holds = "yes" if value["low"] <= 0 <= value["high"] else "no"
    floor = 1 / value["rounds"]
    p_text = f"< {floor:.3f}" if value["pValue"] < floor else f"{value['pValue']:.3f}"
    return f"| {label} | {value['value']:+.4f} [{value['low']:+.4f}, {value['high']:+.4f}] | {p_text} | {holds} |"


def _difference_figure(out: Path, results: dict) -> None:
    rows = [(f"{scheme}\nvs {name}", value) for scheme, data in results["schemes"].items()
            for name, value in data.get("differences", {}).items() if value["rounds"] > 0]
    figure, axes = plt.subplots(figsize=(6, 0.5 + 0.5 * max(1, len(rows))))
    for index, (_, value) in enumerate(rows):
        axes.plot([value["low"], value["high"]], [index, index], color="black", marker="|", markersize=10)
        axes.plot(value["value"], index, "o", color="black")
    axes.axvline(0, color="grey", linestyle=":")
    axes.set_yticks(range(len(rows)), [label for label, _ in rows], fontsize=7)
    axes.invert_yaxis()
    axes.set_xlabel(f"Brier {results['chosen']} minus baseline (95 % paired cluster bootstrap)")
    axes.set_title("Brier difference: below 0 the model is better")
    _save(figure, out / "brier-difference.png")


def _baseline_check_lines(results: dict) -> list[str]:
    check = results["baselineCheck"]
    difference = check["difference"]
    interval = ("[n/a, n/a]" if difference["low"] is None or difference["rounds"] < 1
                else f"[{difference['low']:+.4f}, {difference['high']:+.4f}]")
    verdict = ("the lookup predicts better and the real set is large enough: the lookup is shipped"
               if check["switched"] else
               "the lookup predicts better, but the real set is too small to switch: the chosen model is shipped"
               if check["lookupBetter"] else
               "the lookup is not better with the whole interval above 0: the chosen model is shipped")
    return ["## Baseline check (9.7.22)", "",
            f"Every retraining compares {results['chosen']} with the {BASELINE_NAMES[check['baseline']].lower()} on "
            f"`{results['mainScheme']}`. The lookup replaces the chosen model only when the 95 % paired interval of "
            f"the Brier difference lies entirely above 0 and the real set holds more than {check['minPersons']} "
            "persons (fewer clusters give an optimistic interval).", "",
            f"Difference {results['chosen']} minus lookup: {difference['value']:+.4f} {interval}; {check['persons']} persons; "
            f"{verdict} (`{results['shipped']}`).", ""]


def _cell(value: dict) -> str:
    if value["value"] is None:
        return "n/a"
    low = "n/a" if value["low"] is None else f"{value['low']:.3f}"
    high = "n/a" if value["high"] is None else f"{value['high']:.3f}"
    return f"{value['value']:.3f} [{low}, {high}]"


def markdown(results: dict, model: dict, has_real: bool) -> str:
    """The report: data, per-scheme metrics, calibration, choice, cost and learning curve."""
    lines = ["# Model report: wrong-field prediction (Feature 3.4, story 3.4.3)", "",
             f"Model file version {model['version']}, trained {model['trainedAt']}; chosen **{results['chosen']}** "
             f"({NAMES[results['chosen']]}), calibration `{model['calibration']['method']}`.", ""]
    if not has_real:
        lines += ["> Development run on the synthetic set only: no real set was given, so the schemes of AC-3.2 that "
                  "need it did not run.", ""]
    lines += ["Choice rule: lowest Brier score on the main scheme "
              f"(`{results['mainScheme']}`); among the models whose 95 % cluster bootstrap interval overlaps the "
              "winner's, the simplest (M1, M2, M5, M4, M3) is shipped. Values: estimate [95 % interval]. The figures "
              "named below are written to the run directory (`--out`), not to the repository. The two baselines "
              "predict the training wrong share of the row's field, or of its field and extraction rule; a model "
              "that does not beat them adds nothing over the rule that fired.", ""]
    if "realSet" in results:
        lines += _real_set_lines(results["realSet"])
    for scheme, data in results["schemes"].items():
        first = next(iter(data["models"].values()))
        lines += [f"## {scheme}", "",
                  f"{data['folds']} outer folds, {first['rows']} held-out fields, clusters `{data['clusters']}` "
                  f"({first['clusters']}).", "",
                  "| Model | AUC | Average precision | Brier | Reliability | Resolution | Log loss | ECE |",
                  "|---|---|---|---|---|---|---|---|"]
        for name, values in data["models"].items():
            parts = values["brierParts"]
            lines.append(f"| {NAMES[name]} | {_cell(values['auc'])} | {_cell(values['averagePrecision'])} | "
                         f"{_cell(values['brier'])} | {parts['reliability']:.4f} | {parts['resolution']:.4f} | "
                         f"{_cell(values['logLoss'])} | {_cell(values['ece'])} |")
        for name, values in data.get("baselines", {}).items():
            parts = values["brierParts"]
            lines.append(f"| {BASELINE_NAMES[name]} | {_cell(values['auc'])} | {_cell(values['averagePrecision'])} | "
                         f"{_cell(values['brier'])} | {parts['reliability']:.4f} | {parts['resolution']:.4f} | "
                         f"{_cell(values['logLoss'])} | {_cell(values['ece'])} |")
        if data.get("differences"):
            lines += ["", f"Brier difference {results['chosen']} minus baseline, paired cluster bootstrap (the same "
                      "resampled clusters score both): below 0 the model is better. "
                      "Figure: `brier-difference.png`.", "",
                      "| Baseline | Difference [95 % interval] | Bootstrap p | Interval holds 0 |", "|---|---|---|---|"]
            lines += [_difference_row(BASELINE_NAMES[name], value) for name, value in data["differences"].items()]
            lines += ["", f"The resampling unit has {first['clusters']} clusters: with few clusters the interval is "
                      "narrow and the p-value optimistic, and a p below 1/rounds only means no resample crossed 0."]
        lines += ["", f"Figures: `reliability-{scheme}.png`, `roc-{scheme}.png`, `pr-{scheme}.png`.", ""]
    lines += ["## Calibration (AC-3.4)", "", "| Model | Kept |", "|---|---|"]
    lines += [f"| {NAMES[name]} | {method} |" for name, method in results["calibration"].items()]
    cost = results["cost"]
    lines += ["", "## Cost per document (AC-3.5)", "",
              f"{cost['documents']} documents, {cost['wrongDocuments']} with a wrong field; cost in units of one "
              "unnecessary review (a reviewed document without an error), a passed document with an error costs "
              "the ratio.", "",
              "| c_miss / c_review | Bayes τ* | Cost at τ* | Reviewed at τ* | 0.7 rule | Reviewed (0.7) | Best τ | "
              "Cost at best τ | Review all | Review none |", "|---|---|---|---|---|---|---|---|---|---|"]
    for row in cost["ratios"]:
        lines.append(f"| {row['ratio']} | {row['bayesThreshold']:.3f} | {row['atBayesThreshold']:.3f} | "
                     f"{row['reviewedAtBayesThreshold']:.2f} | {row['rule07']:.3f} | {row['reviewedRule07']:.2f} | "
                     f"{row['bestThreshold']:.2f} | {row['atBestThreshold']:.3f} | {row['reviewAll']:.3f} | "
                     f"{row['reviewNone']:.3f} |")
    lines += ["", "Figure: `cost.png`.", "", "## Learning curve", "", "| Share kept | Documents per fold | Brier |",
              "|---|---|---|"]
    lines += [f"| {row['fraction']:.2f} | {row['documents']:.0f} | {row['brier']:.4f} |"
              for row in results["learningCurve"]]
    lines += ["", "Figure: `learning-curve.png`.", ""]
    if "baselineCheck" in results:
        lines += _baseline_check_lines(results)
    units = model["calibrationUnits"]
    lines += ["## Shipped file", "",
              f"`field-model.json`: family `{model['family']}` fitted on the {results.get('trainingSet', 'synthetic')} "
              f"rows of the main scheme, {len(model['features'])} features "
              f"(features version {model['featuresVersion']}), fallback calibration of the raw confidence, "
              f"{units['units']} calibration units ({units['wrong']} wrong, source `{units['source']}`) for 3.4.5.",
              ""]
    return "\n".join(lines)

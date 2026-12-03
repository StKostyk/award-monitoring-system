"""Figures and the Markdown report of the model study (3.4.3 AC-3.3, AC-3.5, AC-3.7); aggregates only."""

from __future__ import annotations

from pathlib import Path

import matplotlib

matplotlib.use("Agg")

import matplotlib.pyplot as plt  # noqa: E402
from sklearn.metrics import precision_recall_curve, roc_curve  # noqa: E402

import study_metrics  # noqa: E402

NAMES = {"M0": "M0 confidence (isotonic)", "M1": "M1 logistic (L2)", "M2": "M2 logistic + issuer intercept",
         "M3": "M3 random forest", "M4": "M4 gradient boosting", "M5": "M5 neural network"}


def metrics_summary(results: dict) -> dict:
    """Brier, AUC and ECE with intervals per scheme and model, for the model file."""
    return {"mainScheme": results["mainScheme"], "chosen": results["chosen"],
            "rule": "lowest grouped Brier score; the simplest model whose interval overlaps it",
            "schemes": {scheme: {model: {name: [values[name]["value"], values[name]["low"], values[name]["high"]]
                                         for name in ("brier", "auc", "ece")}
                                 for model, values in data["models"].items()}
                        for scheme, data in results["schemes"].items()}}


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
              "named below are written to the run directory (`--out`), not to the repository.", ""]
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
    units = model["calibrationUnits"]
    lines += ["", "Figure: `learning-curve.png`.", "", "## Shipped file", "",
              f"`field-model.json`: family `{model['family']}`, {len(model['features'])} features "
              f"(features version {model['featuresVersion']}), fallback calibration of the raw confidence, "
              f"{units['units']} calibration units ({units['wrong']} wrong, source `{units['source']}`) for 3.4.5.",
              ""]
    return "\n".join(lines)

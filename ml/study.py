"""The model study of Feature 3.4 (story 3.4.3): which model predicts a wrongly read field best, calibrated.

Usage:
    python ml/study.py --out build/ml/study [--private D:/Secrets/ocr-samples] [--rounds 1000] [--seed 42]
                       [--publish]

Inputs are ``build/ml/synthetic.csv`` and, with ``--private``, ``<dir>/ml/real.csv`` (3.4.2). Fits M0-M5, evaluates
them by leave-one-person-out and 5-fold grouped by issuer on the real set, trained on synthetic and tested on real,
and trained on synthetic plus real folds; writes ``report.md``, ``results.json``, the figures and ``field-model.json``
to ``--out``. Without a real set only a synthetic 5-fold grouped by issuer runs (a development run). ``--publish``
also writes ``backend/src/main/resources/ocr/field-model.json`` and ``docs/ml/MODEL_REPORT.md``. Only aggregates are
written; the real rows stay in the private directory.
"""

from __future__ import annotations

import argparse
import datetime
import json
import sys
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from sklearn.model_selection import GroupKFold, LeaveOneGroupOut

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parent))

import study_export  # noqa: E402
import study_metrics  # noqa: E402
import study_report  # noqa: E402
from study_data import Dataset, build, concat, read_csv, subset  # noqa: E402
from study_models import BASELINES, MODELS, Lookup, fit_tuned  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
SHIPPED = ROOT / "backend" / "src" / "main" / "resources" / "ocr" / "field-model.json"
REPORT = ROOT / "docs" / "ml" / "MODEL_REPORT.md"
OTHER_STUDIES = ("## Duplicate model (3.4.6)", "## Kind word classifier (3.4.10)")
SIMPLICITY = ("M1", "M2", "M5", "M4", "M3")
RATIOS = (5, 10, 20)
RULE = 0.7
FRACTIONS = (0.25, 0.5, 0.75, 1.0)
OUTER_FOLDS = 5
LOOKUP = "field+rule"
MIN_PERSONS = 15


@dataclass
class Scheme:
    """One validation scheme: outer folds (train, test, inner grouping key) and the bootstrap cluster key."""

    name: str
    folds: list
    clusters: str


def grouped(data: Dataset, key: str, folds: int | None) -> list:
    """Train/test pairs of ``data`` split by a grouping column (leave-one-group-out when ``folds`` is None)."""
    groups = data.groups(key)
    if len(set(groups)) < 2:
        raise ValueError(f"the {data.origin[0] if data.size else 'empty'} set has fewer than two {key} groups")
    splitter = LeaveOneGroupOut() if folds is None else GroupKFold(n_splits=min(folds, len(set(groups))))
    return [(subset(data, train), subset(data, test)) for train, test in splitter.split(data.x, data.y, groups)]


def schemes(synthetic: Dataset, real: Dataset | None) -> list[Scheme]:
    """The four schemes of AC-3.2, or the synthetic development scheme without a real set."""
    if real is None:
        return [Scheme("synthetic-issuer-5-fold",
                       [(tr, te, "issuer") for tr, te in grouped(synthetic, "issuer", OUTER_FOLDS)], "issuer")]
    persons = grouped(real, "person", None)
    return [
        Scheme("leave-one-person-out", [(tr, te, "person") for tr, te in persons], "person"),
        Scheme("issuer-5-fold", [(tr, te, "issuer") for tr, te in grouped(real, "issuer", OUTER_FOLDS)], "issuer"),
        Scheme("synthetic-to-real", [(synthetic, real, "issuer")], "person"),
        Scheme("synthetic-plus-real", [(concat(synthetic, tr), te, "issuer") for tr, te in persons], "person"),
    ]


def evaluate(scheme: Scheme, seed: int, fast: bool) -> tuple[Dataset, dict]:
    """Pooled held-out predictions of every model: raw and, for M1-M5, both calibrations."""
    tests = [test for _, test, _ in scheme.folds]
    pooled = tests[0]
    for test in tests[1:]:
        pooled = concat(pooled, test)
    out = {}
    for name, spec in MODELS.items():
        parts = {"raw": [], "platt": [], "isotonic": []}
        for train, test, key in scheme.folds:
            fitted = fit_tuned(spec, train, key, seed, fast)
            parts["raw"].append(fitted.predict(test))
            for method in fitted.calibrators:
                parts[method].append(fitted.predict(test, method))
        out[name] = {method: np.concatenate(values) for method, values in parts.items() if values}
    return pooled, out


def baselines(scheme: Scheme) -> dict:
    """Pooled held-out predictions of the lookup baselines (wrong share per field, per field and rule)."""
    return {name: np.concatenate([Lookup(columns).fit(train).predict(test) for train, test, _ in scheme.folds])
            for name, columns in BASELINES.items()}


def pick_calibration(predictions: dict, y: np.ndarray) -> str:
    """The calibration with the lower held-out Brier score (AC-3.4); Platt on a tie."""
    briers = {method: study_metrics.brier(predictions[method], y) for method in ("platt", "isotonic")}
    return min(("platt", "isotonic"), key=lambda method: briers[method])


def choose(scores: dict) -> str:
    """The lowest Brier score wins; the simplest model whose interval overlaps the winner's is chosen (AC-3.6)."""
    best = min(scores, key=lambda name: scores[name][0])
    _, low, high = scores[best]
    overlapping = [name for name in scores if scores[name][1] <= high and scores[name][2] >= low]
    return min(overlapping, key=SIMPLICITY.index)


def baseline_check(difference: dict, persons: int) -> dict:
    """The comparison of every retraining (9.7.22): Brier of the chosen model minus that of the (field, rule) lookup
    on the main scheme. The lookup is shipped only when the whole 95 % paired interval lies above 0 and the real set
    holds more than ``MIN_PERSONS`` persons; otherwise the chosen model is."""
    better = difference["rounds"] > 0 and difference["low"] > 0
    return {"baseline": LOOKUP, "difference": difference, "persons": persons, "minPersons": MIN_PERSONS,
            "lookupBetter": bool(better), "switched": bool(better and persons > MIN_PERSONS)}


def per_document(data: Dataset, wrong_probability: np.ndarray) -> dict:
    """Per document: the highest probability of a wrong field, any wrong field and the lowest raw confidence."""
    names, index = np.unique(data.document, return_inverse=True)
    worst = np.zeros(names.size)
    np.maximum.at(worst, index, wrong_probability)
    wrong = np.zeros(names.size, dtype=int)
    np.maximum.at(wrong, index, data.y)
    lowest_confidence = np.ones(names.size)
    np.minimum.at(lowest_confidence, index, data.confidence)
    return {"worst": worst, "wrong": wrong, "confidence": lowest_confidence}


def cost(documents: dict) -> dict:
    """Expected cost per document over the threshold and at the Bayes threshold against the 0.7 rule (AC-3.5)."""
    worst, wrong = documents["worst"], documents["wrong"]
    grid = np.round(np.arange(0.0, 1.0001, 0.01), 2)
    curves, rows = {}, []
    for ratio in RATIOS:
        curve = [study_metrics.document_cost(worst > tau, wrong, ratio) for tau in grid]
        tau = study_metrics.bayes_threshold(ratio)
        best = int(np.argmin(curve))
        curves[ratio] = curve
        rows.append({"ratio": ratio, "bayesThreshold": tau,
                     "atBayesThreshold": study_metrics.document_cost(worst > tau, wrong, ratio),
                     "reviewedAtBayesThreshold": float(np.mean(worst > tau)),
                     "rule07": study_metrics.document_cost(documents["confidence"] < RULE, wrong, ratio),
                     "reviewedRule07": float(np.mean(documents["confidence"] < RULE)),
                     "bestThreshold": float(grid[best]), "atBestThreshold": curve[best],
                     "reviewAll": float(1 - wrong.mean()), "reviewNone": float(ratio * wrong.mean())})
    return {"documents": int(worst.size), "wrongDocuments": int(wrong.sum()), "grid": grid.tolist(),
            "curves": {str(ratio): curve for ratio, curve in curves.items()}, "ratios": rows}


def learning_curve(scheme: Scheme, name: str, method: str, seed: int, fast: bool) -> list[dict]:
    """Brier score of the chosen model against the share of the real (or synthetic) training documents kept; the
    kept sets are nested (prefixes of one permutation per fold)."""
    orders = []
    for fold, (train, _, _) in enumerate(scheme.folds):
        growable = train.origin == ("real" if "real" in set(train.origin) else "synthetic")
        orders.append((growable, np.random.default_rng(seed + fold).permutation(np.unique(train.document[growable]))))
    out = []
    for fraction in FRACTIONS:
        predictions, labels, sizes = [], [], []
        for (train, test, key), (growable, order) in zip(scheme.folds, orders):
            kept = set(order[:max(1, round(fraction * order.size))].tolist())
            mask = ~growable | np.isin(train.document, list(kept))
            fitted = fit_tuned(MODELS[name], subset(train, mask), key, seed, fast)
            predictions.append(fitted.predict(test, method if fitted.calibrators else None))
            labels.append(test.y)
            sizes.append(len(kept))
        out.append({"fraction": fraction, "documents": float(np.mean(sizes)),
                    "brier": study_metrics.brier(np.concatenate(predictions), np.concatenate(labels))})
    return out


def run(args: argparse.Namespace) -> dict:
    """The whole study; returns the results and writes every output."""
    synthetic = build(read_csv(Path(args.synthetic)), "synthetic")
    real, real_set = None, None
    if args.private:
        real_rows = read_csv(Path(args.private) / "ml" / "real.csv")
        real = build(real_rows, "real")
        real_set = study_report.real_set(real_rows)
    plans = schemes(synthetic, real)
    main_scheme = plans[0]
    evaluated = {scheme.name: evaluate(scheme, args.seed, args.fast) for scheme in plans}
    pooled, predictions = evaluated[main_scheme.name]
    calibration = {name: pick_calibration(predictions[name], pooled.y) for name in MODELS if name != "M0"}
    chosen_predictions, results = {}, {"mainScheme": main_scheme.name, "calibration": calibration, "schemes": {}}
    baseline_predictions = {}
    for scheme in plans:
        data, models = evaluated[scheme.name]
        final = {name: models[name][calibration.get(name, "raw")] for name in MODELS}
        chosen_predictions[scheme.name] = (data, final)
        baseline_predictions[scheme.name] = baselines(scheme)
        results["schemes"][scheme.name] = {
            "clusters": scheme.clusters, "folds": len(scheme.folds),
            "models": {name: study_metrics.summary(p, data.y, data.groups(scheme.clusters), args.rounds, args.seed)
                       for name, p in final.items()},
            "baselines": {name: study_metrics.summary(p, data.y, data.groups(scheme.clusters), args.rounds,
                                                      args.seed)
                          for name, p in baseline_predictions[scheme.name].items()}}
    main_models = results["schemes"][main_scheme.name]["models"]
    chosen = choose({name: (main_models[name]["brier"]["value"], main_models[name]["brier"]["low"],
                            main_models[name]["brier"]["high"]) for name in SIMPLICITY})
    results["chosen"] = chosen
    for scheme in plans:
        data, final = chosen_predictions[scheme.name]
        results["schemes"][scheme.name]["differences"] = {
            name: study_metrics.paired_difference(final[chosen], p, data.y, data.groups(scheme.clusters),
                                                  args.rounds, args.seed)
            for name, p in baseline_predictions[scheme.name].items()}
    if real_set is not None:
        results["realSet"] = real_set
    persons = len(set(real.groups("person"))) if real is not None else 0
    check = baseline_check(results["schemes"][main_scheme.name]["differences"][LOOKUP], persons)
    results["baselineCheck"] = check
    results["shipped"] = LOOKUP if check["switched"] else chosen
    shipped_predictions = (baseline_predictions[main_scheme.name][LOOKUP] if check["switched"]
                           else chosen_predictions[main_scheme.name][1][chosen])
    documents = per_document(pooled, shipped_predictions)
    results["cost"] = cost(documents)
    results["learningCurve"] = learning_curve(main_scheme, chosen, calibration[chosen], args.seed, args.fast)
    results["calibrationUnitsSource"] = "synthetic" if real is None else "real"
    results["trainingSet"] = results["calibrationUnitsSource"]
    shipped = synthetic if real is None else real
    final = fit_tuned(MODELS[chosen], shipped, main_scheme.folds[0][2], args.seed, args.fast)
    extras = {"fallback": study_export.fallback(shipped.confidence, shipped.y),
              "calibrationUnits": study_export.units(1 - documents["worst"], documents["wrong"],
                                                     results["calibrationUnitsSource"]),
              "metrics": study_report.metrics_summary(results)}
    if check["switched"]:
        model = study_export.lookup_document(Lookup(BASELINES[LOOKUP]).fit(shipped), LOOKUP, args.trained_at, extras)
    else:
        model = study_export.document(final, calibration[chosen] if final.calibrators else "", args.trained_at,
                                      extras)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    study_export.write(out / "field-model.json", model)
    clean = study_export.rounded(results)
    (out / "results.json").write_text(json.dumps(clean, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    study_report.figures(out, chosen_predictions, results)
    text = study_report.markdown(clean, model, real is not None)
    (out / "report.md").write_text(text, encoding="utf-8")
    if args.publish:
        study_export.write(SHIPPED, model)
        REPORT.parent.mkdir(parents=True, exist_ok=True)
        old = REPORT.read_text(encoding="utf-8") if REPORT.is_file() else ""
        REPORT.write_text(with_other_studies(text, old), encoding="utf-8")
    return clean


def with_other_studies(text: str, old: str) -> str:
    """Keeps the sections the duplicate and kind word studies wrote into the report."""
    kept = []
    for heading in OTHER_STUDIES:
        if heading in old:
            section = old[old.index(heading):]
            rest = section.split("\n## ", 1)
            kept.append(rest[0].rstrip("\n"))
    return text.rstrip("\n") + "".join("\n\n" + section for section in kept) + "\n"



def main(argv: list[str] | None = None) -> int:
    """Command line entry."""
    parser = argparse.ArgumentParser(description="Model study of Feature 3.4 (story 3.4.3).")
    parser.add_argument("--synthetic", default=str(ROOT / "build" / "ml" / "synthetic.csv"))
    parser.add_argument("--private", help="private directory whose ml/real.csv holds the real set")
    parser.add_argument("--out", required=True)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--rounds", type=int, default=1000, help="cluster bootstrap rounds")
    parser.add_argument("--trained-at", default=datetime.date.today().isoformat())
    parser.add_argument("--fast", action="store_true", help="small grids and ensembles (tests only)")
    parser.add_argument("--publish", action="store_true", help="write the shipped model and docs/ml/MODEL_REPORT.md")
    args = parser.parse_args(argv)
    if args.private and not (Path(args.private) / "ml" / "real.csv").is_file():
        print(f"No ml/real.csv in {args.private}; run tools/ml-dataset.ps1 -Private first.", file=sys.stderr)
        return 2
    try:
        results = run(args)
    except ValueError as error:
        print(f"Study not run: {error}.", file=sys.stderr)
        return 2
    print(f"Chosen {results['chosen']} on {results['mainScheme']}; report in {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

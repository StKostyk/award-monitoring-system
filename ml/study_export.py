"""The shipped model file of 3.4.3 AC-3.6: ``field-model.json`` with aggregates only.

The application evaluates it without an ML runtime (PRD D1): a scaled dot product and a sigmoid, a loop over split
tables, two dense layers, or a (field, rule) cell table when the retraining ships the lookup baseline (9.7.22);
then the calibration step function or Platt map; the probability that the field is right is one minus the
calibrated probability of a wrong field.
"""

from __future__ import annotations

import json
import math
import os
from pathlib import Path

import numpy as np
from scipy.special import logit
from sklearn.isotonic import IsotonicRegression

from study_data import feature_spec
from study_models import LEAF, ConfidenceIsotonic, Constant, Fitted, Isotonic, Lookup, Platt, RandomIntercept

VERSION = 1
FEATURES_VERSION = 1
UNIT_STEP = 0.01


def rounded(value):
    """Floats rounded to 6 decimals, recursively, so the file is stable and readable."""
    if isinstance(value, float | np.floating):
        return None if math.isnan(value) else round(float(value), 6)
    if isinstance(value, dict):
        return {key: rounded(item) for key, item in value.items()}
    if isinstance(value, list | tuple | np.ndarray):
        return [rounded(item) for item in value]
    if isinstance(value, np.integer):
        return int(value)
    return value


def _scaler(scaler) -> dict:
    return {"mean": scaler.mean_.tolist(), "scale": scaler.scale_.tolist()}


def _tree(tree, value: np.ndarray) -> dict:
    return {"feature": tree.feature.tolist(), "threshold": tree.threshold.tolist(),
            "left": tree.children_left.tolist(), "right": tree.children_right.tolist(),
            "value": value.tolist(), "samples": tree.n_node_samples.tolist()}


def parameters(fitted: Fitted) -> dict:
    """The fitted estimator as plain numbers."""
    estimator = fitted.estimator
    if isinstance(estimator, Constant):
        return {"constant": estimator.share}
    if isinstance(estimator, ConfidenceIsotonic):
        return {"x": estimator.iso.X_thresholds_.tolist(), "y": estimator.iso.y_thresholds_.tolist()}
    if isinstance(estimator, RandomIntercept):
        return {"mean": estimator.mean.tolist(), "scale": estimator.scale.tolist(),
                "coefficients": estimator.weights.tolist(), "intercept": estimator.bias,
                "groupIntercepts": estimator.intercepts, "unseenGroup": 0.0}
    classifier = estimator.classifier
    family = fitted.spec.family
    if family == "logistic":
        return {**_scaler(estimator.scaler), "coefficients": classifier.coef_[0].tolist(),
                "intercept": float(classifier.intercept_[0])}
    if family == "forest":
        trees = []
        for tree in (member.tree_ for member in classifier.estimators_):
            counts = tree.value[:, 0, :]
            trees.append(_tree(tree, counts[:, 1] / counts.sum(axis=1)))
        return {"split": "x[feature] <= threshold goes left; feature -1 is a leaf", "aggregate": "mean",
                "trees": trees}
    if family == "boosting":
        prior = float(classifier.init_.class_prior_[1])
        return {"split": "x[feature] <= threshold goes left; feature -1 is a leaf",
                "aggregate": "sigmoid(init + rate * sum of leaf values)", "init": float(logit(prior)),
                "rate": classifier.learning_rate,
                "trees": [_tree(member.tree_, member.tree_.value[:, 0, 0]) for member in classifier.estimators_[:, 0]]}
    return {**_scaler(estimator.scaler), "activation": "relu", "output": "sigmoid",
            "layers": [{"weights": w.tolist(), "biases": b.tolist()}
                       for w, b in zip(classifier.coefs_, classifier.intercepts_)]}


def calibration(fitted: Fitted, method: str) -> dict:
    """The calibration map applied to the raw probability of a wrong field."""
    if not method:
        return {"method": "none"}
    calibrator = fitted.calibrators[method]
    if isinstance(calibrator, Platt):
        return {"method": "platt", "formula": "sigmoid(a * logit(p) + b)", "a": calibrator.a, "b": calibrator.b}
    assert isinstance(calibrator, Isotonic)
    return {"method": "isotonic", "formula": "linear interpolation between the points, clipped",
            "x": calibrator.iso.X_thresholds_.tolist(), "y": calibrator.iso.y_thresholds_.tolist()}


def fallback(confidence: np.ndarray, wrong: np.ndarray) -> dict:
    """Isotonic map from the raw field confidence to the probability that the field is right (readings without
    features)."""
    iso = IsotonicRegression(increasing=True, y_min=0.0, y_max=1.0, out_of_bounds="clip").fit(confidence, 1 - wrong)
    return {"input": "confidence", "output": "probability right", "method": "isotonic",
            "x": iso.X_thresholds_.tolist(), "y": iso.y_thresholds_.tolist()}


def units(lowest: np.ndarray, wrong: np.ndarray, source: str) -> dict:
    """The calibration units of 3.4.5 as counts per 0.01 step of the lowest field probability (floored), so k(λ)
    for every λ on the 0.01 grid is the sum of the bins at or above λ."""
    steps = np.floor(np.clip(lowest, 0, 1) / UNIT_STEP + 1e-9).astype(int)
    bins = []
    for step in sorted(set(steps.tolist())):
        mask = steps == step
        bins.append({"lowest": round(step * UNIT_STEP, 2), "units": int(mask.sum()), "wrong": int(wrong[mask].sum())})
    return {"source": source, "units": int(lowest.size), "wrong": int(wrong.sum()), "step": UNIT_STEP,
            "bins": bins}


def document(fitted: Fitted, method: str, trained_at: str, extras: dict) -> dict:
    """The whole model file."""
    return rounded({"version": VERSION, "trainedAt": trained_at, "featuresVersion": FEATURES_VERSION,
                    "model": fitted.spec.name, "family": fitted.spec.family,
                    "target": "probability that the read value is wrong; shown as 1 - calibrated probability",
                    "features": feature_spec(), "hyperparameters": fitted.params,
                    "parameters": parameters(fitted), "calibration": calibration(fitted, method), **extras})


def lookup_document(lookup: Lookup, name: str, trained_at: str, extras: dict) -> dict:
    """The whole model file of a lookup baseline (9.7.22): the wrong share and row count per cell, the overall share
    for a cell unseen in training; a category outside the one-hot columns is the empty value."""
    spec = [feature_spec()[index] for index in lookup.indices]
    cells = []
    for key in sorted(lookup.shares):
        values = dict.fromkeys(lookup.columns, "")
        for flag, feature in zip(key, spec):
            if flag:
                values[feature["column"]] = feature["value"]
        cells.append({**values, "wrong": lookup.shares[key], "rows": lookup.counts[key]})
    return rounded({"version": VERSION, "trainedAt": trained_at, "featuresVersion": FEATURES_VERSION,
                    "model": name, "family": "lookup",
                    "target": "probability that the read value is wrong; shown as 1 - calibrated probability",
                    "features": spec, "hyperparameters": {},
                    "parameters": {"cells": cells, "overall": lookup.overall, "unseen": "overall share"},
                    "calibration": {"method": "none"}, **extras})


def check_leaves(model: dict) -> None:
    """Refuses a tree model with a leaf of fewer than 20 rows (AC-3.6)."""
    for tree in model["parameters"].get("trees", []):
        for feature, samples in zip(tree["feature"], tree["samples"]):
            if feature < 0 and samples < LEAF:
                raise ValueError(f"a leaf holds {samples} rows; at least {LEAF} are required")


def write(path: Path, model: dict) -> None:
    """Writes the file atomically with sorted keys."""
    check_leaves(model)
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(model, ensure_ascii=False, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    os.replace(temporary, path)

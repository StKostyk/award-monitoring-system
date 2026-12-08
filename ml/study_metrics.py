"""Scores of the model study (3.4.3 AC-3.3, AC-3.5): proper scores, calibration error, cluster bootstrap, cost."""

from __future__ import annotations

import math

import numpy as np
from sklearn.metrics import average_precision_score, roc_auc_score

BINS = 15
EPSILON = 1e-6
NAMES = ("auc", "averagePrecision", "brier", "logLoss", "ece")


def brier(p: np.ndarray, y: np.ndarray) -> float:
    """Mean squared difference between the probability of a wrong field and the label."""
    return float(np.mean((p - y) ** 2))


def log_loss(p: np.ndarray, y: np.ndarray) -> float:
    """Mean negative log-likelihood, probabilities clipped to [1e-6, 1 - 1e-6]."""
    q = np.clip(p, EPSILON, 1 - EPSILON)
    return float(-np.mean(y * np.log(q) + (1 - y) * np.log(1 - q)))


def auc(p: np.ndarray, y: np.ndarray) -> float:
    """Area under the ROC curve; NaN when only one class is present."""
    return float(roc_auc_score(y, p)) if 0 < y.sum() < y.size else math.nan


def average_precision(p: np.ndarray, y: np.ndarray) -> float:
    """Average precision of finding the wrong fields; NaN without a wrong field."""
    return float(average_precision_score(y, p)) if y.sum() > 0 else math.nan


def equal_mass_bins(p: np.ndarray, bins: int = BINS) -> list[np.ndarray]:
    """Row indices split into ``bins`` groups of (almost) equal size in the order of ``p`` (stable sort)."""
    order = np.argsort(p, kind="stable")
    return [part for part in np.array_split(order, min(bins, p.size)) if part.size]


def ece(p: np.ndarray, y: np.ndarray, bins: int = BINS) -> float:
    """Expected calibration error over equal-mass bins."""
    return float(sum(part.size * abs(p[part].mean() - y[part].mean()) for part in equal_mass_bins(p, bins)) / p.size)


def decomposition(p: np.ndarray, y: np.ndarray, bins: int = BINS) -> dict:
    """Murphy's split of the Brier score over equal-mass bins; ``residual`` is the within-bin remainder."""
    base = y.mean()
    reliability = resolution = 0.0
    for part in equal_mass_bins(p, bins):
        reliability += part.size * (p[part].mean() - y[part].mean()) ** 2
        resolution += part.size * (y[part].mean() - base) ** 2
    score = brier(p, y)
    reliability, resolution, uncertainty = reliability / p.size, resolution / p.size, base * (1 - base)
    return {"reliability": float(reliability), "resolution": float(resolution), "uncertainty": float(uncertainty),
            "brier": score, "residual": float(score - (reliability - resolution + uncertainty))}


def scores(p: np.ndarray, y: np.ndarray) -> dict:
    """Every metric of AC-3.3 on one set of predictions."""
    return {"auc": auc(p, y), "averagePrecision": average_precision(p, y), "brier": brier(p, y),
            "logLoss": log_loss(p, y), "ece": ece(p, y)}


def summary(p: np.ndarray, y: np.ndarray, clusters: np.ndarray, rounds: int, seed: int) -> dict:
    """The metrics with 95 % cluster bootstrap intervals: whole clusters are resampled with replacement."""
    values = scores(p, y)
    names = sorted(set(clusters))
    members = [np.flatnonzero(clusters == name) for name in names]
    rng = np.random.default_rng(seed)
    draws = {name: [] for name in NAMES}
    for _ in range(rounds):
        picked = rng.integers(0, len(members), size=len(members))
        rows = np.concatenate([members[i] for i in picked])
        for name, value in scores(p[rows], y[rows]).items():
            if not math.isnan(value):
                draws[name].append(value)
    out = {}
    for name in NAMES:
        low, high = (np.percentile(draws[name], [2.5, 97.5]) if draws[name] else (math.nan, math.nan))
        out[name] = {"value": values[name], "low": float(low), "high": float(high)}
    out["brierParts"] = decomposition(p, y)
    out["rows"] = int(y.size)
    out["clusters"] = len(names)
    return out


def paired_difference(p_a: np.ndarray, p_b: np.ndarray, y: np.ndarray, clusters: np.ndarray, rounds: int,
                      seed: int) -> dict:
    """Brier score of ``p_a`` minus that of ``p_b`` with a paired cluster bootstrap: each round resamples whole
    clusters once and scores both predictions on the same rows. ``low`` and ``high`` bound the 95 % percentile
    interval; ``pValue`` is the two-sided bootstrap p-value of a zero difference."""
    names = sorted(set(clusters))
    members = [np.flatnonzero(clusters == name) for name in names]
    rng = np.random.default_rng(seed)
    draws = np.empty(rounds)
    for index in range(rounds):
        picked = rng.integers(0, len(members), size=len(members))
        rows = np.concatenate([members[i] for i in picked])
        draws[index] = brier(p_a[rows], y[rows]) - brier(p_b[rows], y[rows])
    value = brier(p_a, y) - brier(p_b, y)
    if rounds < 1:
        return {"value": value, "low": math.nan, "high": math.nan, "pValue": math.nan, "rounds": 0}
    low, high = np.percentile(draws, [2.5, 97.5])
    p_value = min(1.0, 2 * min(np.mean(draws <= 0), np.mean(draws >= 0)))
    return {"value": value, "low": float(low), "high": float(high), "pValue": float(p_value), "rounds": rounds}


def bayes_threshold(ratio: float) -> float:
    """The Bayes threshold on the probability of a wrong field for c_miss / c_review = ``ratio``."""
    return 1.0 / (1.0 + ratio)


def document_cost(reviewed: np.ndarray, wrong: np.ndarray, ratio: float) -> float:
    """Mean cost per document in units of one unnecessary review: 1 per reviewed document without an error,
    ``ratio`` per passed document with an error; under this cost the Bayes threshold is 1 / (1 + ratio)."""
    reviewed, wrong = reviewed.astype(bool), wrong.astype(bool)
    return float(np.mean((reviewed & ~wrong) + ratio * (~reviewed & wrong)))

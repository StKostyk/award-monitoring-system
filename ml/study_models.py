"""The six models of the study (3.4.3 AC-3.1), tuned on grouped inner folds (AC-3.2) and calibrated (AC-3.4).

Every estimator predicts the probability that a read field is wrong.
"""

from __future__ import annotations

import warnings
from dataclasses import dataclass, field
from itertools import product
from typing import Callable

import numpy as np
from scipy.optimize import minimize
from scipy.special import expit, logit
from sklearn.ensemble import GradientBoostingClassifier, RandomForestClassifier
from sklearn.exceptions import ConvergenceWarning
from sklearn.isotonic import IsotonicRegression
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import GroupKFold
from sklearn.neural_network import MLPClassifier
from sklearn.preprocessing import StandardScaler

from study_data import Dataset, feature_spec, subset

INNER_FOLDS = 3
CLIP = 1e-6
LEAF = 20


class Constant:
    """The training share of wrong fields; used when a training set holds one class only."""

    def __init__(self, share: float) -> None:
        self.share = share

    def predict(self, data: Dataset) -> np.ndarray:
        """The same probability for every row."""
        return np.full(data.size, self.share)


class Lookup:
    """A baseline: the training wrong share of the row's cell over one-hot columns (field, or field and rule)."""

    def __init__(self, columns: tuple[str, ...]) -> None:
        self.columns = columns
        names = [entry["name"] for entry in feature_spec()]
        self.indices = [i for i, name in enumerate(names) if name.split("=")[0] in columns]
        self.shares: dict[tuple, float] = {}
        self.counts: dict[tuple, int] = {}
        self.overall = 0.0

    def keys(self, data: Dataset) -> list[tuple]:
        """The cell of every row: the one-hot values of the chosen columns."""
        return [tuple(row) for row in data.x[:, self.indices].astype(int)]

    def fit(self, data: Dataset) -> Lookup:
        """The wrong share per cell and over all rows."""
        self.overall = float(data.y.mean()) if data.size else 0.0
        cells: dict[tuple, list[int]] = {}
        for key, wrong in zip(self.keys(data), data.y):
            cells.setdefault(key, []).append(int(wrong))
        self.shares = {key: float(np.mean(values)) for key, values in cells.items()}
        self.counts = {key: len(values) for key, values in cells.items()}
        return self

    def predict(self, data: Dataset) -> np.ndarray:
        """The share of each row's cell; the overall share for a cell unseen in training."""
        return np.array([self.shares.get(key, self.overall) for key in self.keys(data)])


BASELINES = {"field": ("field",), "field+rule": ("field", "rule")}


class ConfidenceIsotonic:
    """M0: the current field confidence, mapped by a decreasing isotonic step function."""

    def fit(self, data: Dataset) -> ConfidenceIsotonic:
        """Fits the step function on the confidence column."""
        self.iso = IsotonicRegression(increasing=False, y_min=0.0, y_max=1.0, out_of_bounds="clip")
        self.iso.fit(data.confidence, data.y)
        return self

    def predict(self, data: Dataset) -> np.ndarray:
        """Probability of a wrong field from the confidence alone."""
        return self.iso.predict(data.confidence)


class Sklearn:
    """A scikit-learn classifier, optionally behind a standard scaler."""

    def __init__(self, classifier, scale: bool) -> None:
        self.classifier = classifier
        self.scaler = StandardScaler() if scale else None

    def fit(self, data: Dataset) -> Sklearn:
        """Fits the scaler and the classifier."""
        x = self.scaler.fit_transform(data.x) if self.scaler else data.x
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", ConvergenceWarning)
            self.classifier.fit(x, data.y)
        return self

    def predict(self, data: Dataset) -> np.ndarray:
        """Probability of the class 1 (wrong)."""
        x = self.scaler.transform(data.x) if self.scaler else data.x
        return self.classifier.predict_proba(x)[:, 1]


class RandomIntercept:
    """M2: logistic regression with a Gaussian random intercept per issuer group (penalised likelihood).

    Minimises the negative log-likelihood plus |w|^2 / 2c plus |u|^2 / 2 sigma^2; an unseen group gets 0.
    """

    def __init__(self, c: float, sigma: float) -> None:
        self.c = c
        self.sigma = sigma

    def fit(self, data: Dataset) -> RandomIntercept:
        """Fits the fixed effects and the group intercepts with L-BFGS."""
        self.mean = data.x.mean(axis=0)
        scale = data.x.std(axis=0)
        self.scale = np.where(scale > 0, scale, 1.0)
        x = (data.x - self.mean) / self.scale
        names = sorted(set(data.issuer))
        index = np.searchsorted(names, data.issuer)
        width = x.shape[1]

        def objective(theta):
            w, b, u = theta[:width], theta[width], theta[width + 1:]
            z = x @ w + b + u[index]
            r = expit(z) - data.y
            loss = np.sum(np.logaddexp(0, z) - data.y * z) + w @ w / (2 * self.c) + u @ u / (2 * self.sigma ** 2)
            grad = np.concatenate([x.T @ r + w / self.c, [r.sum()],
                                   np.bincount(index, r, len(names)) + u / self.sigma ** 2])
            return loss, grad

        result = minimize(objective, np.zeros(width + 1 + len(names)), jac=True, method="L-BFGS-B",
                          options={"maxiter": 2000})
        self.weights, self.bias = result.x[:width], float(result.x[width])
        self.intercepts = {name: float(value) for name, value in zip(names, result.x[width + 1:])}
        return self

    def predict_fixed(self, data: Dataset) -> np.ndarray:
        """Probability with the fixed effects only (the intercept of an unseen group)."""
        return expit((data.x - self.mean) / self.scale @ self.weights + self.bias)

    def predict(self, data: Dataset) -> np.ndarray:
        """Probability with the group intercept; 0 for a group not seen in training."""
        offsets = np.array([self.intercepts.get(name, 0.0) for name in data.issuer])
        return expit((data.x - self.mean) / self.scale @ self.weights + self.bias + offsets)


@dataclass(frozen=True)
class Spec:
    """One model of AC-3.1: its grid and how to build an estimator from a grid point."""

    name: str
    family: str
    grid: dict
    fast_grid: dict
    make: Callable[[dict, int, bool], object]

    def candidates(self, fast: bool) -> list[dict]:
        """Every grid point, in a fixed order."""
        grid = self.fast_grid if fast else self.grid
        keys = sorted(grid)
        return [dict(zip(keys, values)) for values in product(*(grid[key] for key in keys))]


def _logistic(params: dict, seed: int, fast: bool) -> Sklearn:
    return Sklearn(LogisticRegression(C=params["c"], max_iter=5000), scale=True)


def _intercept(params: dict, seed: int, fast: bool) -> RandomIntercept:
    return RandomIntercept(c=params["c"], sigma=params["sigma"])


def _forest(params: dict, seed: int, fast: bool) -> Sklearn:
    return Sklearn(RandomForestClassifier(n_estimators=10 if fast else 200, min_samples_leaf=params["leaf"],
                                          max_features="sqrt", bootstrap=False, random_state=seed, n_jobs=1),
                   scale=False)


def _boosting(params: dict, seed: int, fast: bool) -> Sklearn:
    return Sklearn(GradientBoostingClassifier(n_estimators=10 if fast else 150, learning_rate=params["rate"],
                                              max_depth=params["depth"], min_samples_leaf=LEAF,
                                              random_state=seed), scale=False)


def _network(params: dict, seed: int, fast: bool) -> Sklearn:
    return Sklearn(MLPClassifier(hidden_layer_sizes=(params["hidden"],), alpha=params["alpha"], solver="lbfgs",
                                 max_iter=100 if fast else 2000, random_state=seed), scale=True)


MODELS = {
    "M0": Spec("M0", "confidence", {}, {}, lambda params, seed, fast: ConfidenceIsotonic()),
    "M1": Spec("M1", "logistic", {"c": [0.01, 0.1, 1.0, 10.0, 100.0]}, {"c": [0.1, 10.0]}, _logistic),
    "M2": Spec("M2", "randomIntercept", {"c": [0.1, 1.0, 10.0], "sigma": [0.1, 0.5, 1.0, 2.0]},
               {"c": [1.0], "sigma": [0.5, 2.0]}, _intercept),
    "M3": Spec("M3", "forest", {"leaf": [LEAF, 50]}, {"leaf": [LEAF]}, _forest),
    "M4": Spec("M4", "boosting", {"rate": [0.05, 0.1], "depth": [2, 3]}, {"rate": [0.1], "depth": [2]}, _boosting),
    "M5": Spec("M5", "network", {"hidden": [4, 8], "alpha": [0.001, 0.1]}, {"hidden": [8], "alpha": [0.01]},
               _network),
}


class Platt:
    """Platt scaling: a logistic map of the logit of the raw probability."""

    def __init__(self, a: float, b: float) -> None:
        self.a, self.b = a, b

    def apply(self, p: np.ndarray) -> np.ndarray:
        """Calibrated probability."""
        return expit(self.a * logit(np.clip(p, CLIP, 1 - CLIP)) + self.b)


class Isotonic:
    """Isotonic calibration: an increasing step function of the raw probability."""

    def __init__(self, iso: IsotonicRegression) -> None:
        self.iso = iso

    def apply(self, p: np.ndarray) -> np.ndarray:
        """Calibrated probability."""
        return self.iso.predict(p)


def fit_calibrators(raw: np.ndarray, y: np.ndarray) -> dict:
    """Platt and isotonic maps fitted on out-of-fold raw probabilities."""
    if 0 < y.sum() < y.size:
        platt = LogisticRegression(C=1e6, max_iter=5000).fit(logit(np.clip(raw, CLIP, 1 - CLIP)).reshape(-1, 1), y)
        a, b = float(platt.coef_[0, 0]), float(platt.intercept_[0])
    else:
        a, b = 0.0, float(logit(np.clip(y.mean(), CLIP, 1 - CLIP)))
    iso = IsotonicRegression(y_min=0.0, y_max=1.0, out_of_bounds="clip").fit(raw, y)
    return {"platt": Platt(a, b), "isotonic": Isotonic(iso)}


@dataclass
class Fitted:
    """A tuned model: grid point, estimator fitted on the whole training set, calibrators and the inner OOF."""

    spec: Spec
    params: dict
    estimator: object
    calibrators: dict = field(default_factory=dict)
    oof: np.ndarray | None = None

    def predict(self, data: Dataset, calibration: str | None = None) -> np.ndarray:
        """Raw probability, or the one of the named calibrator."""
        raw = self.estimator.predict(data)
        return self.calibrators[calibration].apply(raw) if calibration else raw


def _fit(spec: Spec, params: dict, data: Dataset, seed: int, fast: bool):
    if 0 < data.y.sum() < data.size:
        return spec.make(params, seed, fast).fit(data)
    return Constant(float(data.y.mean()) if data.size else 0.0)


def fit_tuned(spec: Spec, data: Dataset, group_key: str, seed: int, fast: bool = False,
              observe: Callable[[Dataset], None] | None = None) -> Fitted:
    """Chooses the grid point by grouped inner cross-validation (Brier score), refits on all of ``data`` and fits
    the calibrators on the inner out-of-fold predictions of that grid point (AC-3.2, AC-3.4); a training set with
    one group only is split by document."""
    groups = data.groups(group_key)
    if len(set(groups)) < 2:
        groups = data.document
    folds = min(INNER_FOLDS, len(set(groups)))
    candidates = spec.candidates(fast) or [{}]
    splits = list(GroupKFold(n_splits=folds).split(data.x, data.y, groups))
    best = None
    for params in candidates:
        oof = np.zeros(data.size)
        for train, test in splits:
            inner = subset(data, train)
            if observe:
                observe(inner)
            oof[test] = _fit(spec, params, inner, seed, fast).predict(subset(data, test))
        score = float(np.mean((oof - data.y) ** 2))
        if best is None or score < best[0]:
            best = (score, params, oof)
    _, params, oof = best
    estimator = _fit(spec, params, data, seed, fast)
    calibrators = {} if spec.name == "M0" else fit_calibrators(oof, data.y)
    return Fitted(spec, params, estimator, calibrators, oof)

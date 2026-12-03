"""Labelled sets of the model study (3.4.3) as design matrices with a fixed, Java-reproducible encoding."""

from __future__ import annotations

import csv
import math
from dataclasses import dataclass
from pathlib import Path

import numpy as np

FIELDS = ("titleUk", "awardingOrganization", "awardDate")
RULES = ("ANCHORED", "POSITIONAL", "FALLBACK", "GUESSED")
SOURCES = ("OCR", "TEXT_LAYER")
NUMERIC = (("pages", "identity"), ("angle", "abs"), ("grayRange", "identity"), ("meanConfidence", "identity"),
           ("lineCount", "log1p"), ("lineConfidence", "identity"), ("issuerSimilarity", "identity"),
           ("length", "log1p"), ("letterShare", "identity"), ("dateComplete", "identity"),
           ("confidence", "identity"))
ONE_HOT = (("field", FIELDS), ("rule", RULES), ("source", SOURCES))


@dataclass
class Dataset:
    """One labelled set: features, label (1 = the read value is wrong) and the grouping columns."""

    x: np.ndarray
    y: np.ndarray
    confidence: np.ndarray
    document: np.ndarray
    person: np.ndarray
    issuer: np.ndarray
    origin: np.ndarray

    @property
    def size(self) -> int:
        """Number of rows."""
        return int(self.y.size)

    def groups(self, key: str) -> np.ndarray:
        """The grouping column named ``person``, ``issuer`` or ``document``."""
        return {"person": self.person, "issuer": self.issuer, "document": self.document}[key]


def feature_spec() -> list[dict]:
    """The encoded features in matrix order: column, transform and, for one-hot columns, the value."""
    spec = [{"name": name, "column": name, "transform": transform} for name, transform in NUMERIC]
    for column, values in ONE_HOT:
        spec += [{"name": f"{column}={value}", "column": column, "transform": "oneHot", "value": value}
                 for value in values]
    return spec


def number(text: str) -> float:
    """A CSV cell as a number; an empty cell (feature absent) is 0."""
    return float(text) if text not in ("", None) else 0.0


def encode(row: dict) -> list[float]:
    """One CSV row as the feature vector of ``feature_spec``."""
    values = []
    for name, transform in NUMERIC:
        value = number(row[name])
        if transform == "abs":
            value = abs(value)
        elif transform == "log1p":
            value = math.log1p(max(value, 0.0))
        values.append(value)
    for column, categories in ONE_HOT:
        values += [1.0 if row[column] == value else 0.0 for value in categories]
    return values


def read_csv(path: Path) -> list[dict]:
    """The rows of a dataset CSV."""
    with path.open(encoding="utf-8", newline="") as file:
        return list(csv.DictReader(file))


def build(rows: list[dict], origin: str) -> Dataset:
    """The design matrix of ``rows``; document keys are prefixed with the origin so sets never collide."""
    x = np.array([encode(row) for row in rows], dtype=float)
    confidence_column = [name for name, _ in NUMERIC].index("confidence")
    return Dataset(
        x=x,
        y=np.array([int(row["wrong"]) for row in rows], dtype=int),
        confidence=x[:, confidence_column].copy(),
        document=np.array([f"{origin}:{row['document']}" for row in rows]),
        person=np.array([row.get("person", "") for row in rows]),
        issuer=np.array([row["issuerGroup"] for row in rows]),
        origin=np.array([origin] * len(rows)))


def subset(data: Dataset, mask: np.ndarray) -> Dataset:
    """The rows selected by a boolean mask or an index array (copies)."""
    return Dataset(*(np.array(getattr(data, name)[mask]) for name in
                     ("x", "y", "confidence", "document", "person", "issuer", "origin")))


def concat(first: Dataset, second: Dataset) -> Dataset:
    """Both sets, one after the other."""
    return Dataset(*(np.concatenate([getattr(first, name), getattr(second, name)]) for name in
                     ("x", "y", "confidence", "document", "person", "issuer", "origin")))

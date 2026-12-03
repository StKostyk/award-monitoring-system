"""Small labelled sets for the study tests: rows with the CSV columns of 3.4.2 and a known signal."""

from __future__ import annotations

import numpy as np

ISSUERS = ("ministry", "university", "school", "sport", "city", "foundation")
RULES = ("ANCHORED", "POSITIONAL", "FALLBACK", "GUESSED")
CERTAINTY = {"ANCHORED": 1.0, "POSITIONAL": 0.8, "FALLBACK": 0.6, "GUESSED": 0.75}
FIELDS = ("titleUk", "awardingOrganization", "awardDate")


def rows(documents: int, seed: int, persons: int = 0, prefix: str = "") -> list[dict]:
    """Rows of ``documents`` documents; a field is wrong more often when its line confidence is low."""
    rng = np.random.default_rng(seed)
    out = []
    for doc in range(documents):
        issuer = ISSUERS[doc % len(ISSUERS)]
        quality = rng.uniform(0.3, 1.0)
        for field in FIELDS:
            line = float(np.clip(quality + rng.normal(0, 0.1), 0, 1))
            rule = RULES[int(rng.integers(0, 4))]
            chance = 1 / (1 + np.exp(-(4 - 9 * line + (0.8 if issuer == "sport" else 0))))
            row = {"document": f"{prefix}{doc}", "template": str(doc % 45), "condition": "SCAN",
                   "issuerGroup": issuer, "field": field, "featuresVersion": "1", "source": "OCR",
                   "pages": "1", "angle": f"{rng.normal(0, 2):.2f}", "grayRange": f"{rng.uniform(0.5, 1):.3f}",
                   "meanConfidence": f"{quality:.4f}", "lineCount": str(int(rng.integers(5, 20))),
                   "lineConfidence": f"{line:.4f}", "rule": rule,
                   "issuerSimilarity": f"{rng.uniform(0.6, 1):.3f}" if field == "awardingOrganization" else "",
                   "length": str(int(rng.integers(5, 60))), "letterShare": f"{rng.uniform(0.7, 1):.3f}",
                   "dateComplete": str(int(rng.integers(0, 2))) if field == "awardDate" else "",
                   "confidence": f"{line * CERTAINTY[rule]:.4f}",
                   "wrong": str(int(rng.uniform() < chance))}
            if persons:
                row["person"] = f"P{doc % persons + 1}"
            out.append(row)
    return out


def write(path, data: list[dict]) -> None:
    """Writes rows as a CSV with the columns of the first row."""
    import csv

    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as file:
        writer = csv.DictWriter(file, fieldnames=list(data[0]))
        writer.writeheader()
        writer.writerows(data)

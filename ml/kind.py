"""Kind word classifier of Feature 3.4 (story 3.4.10).

Fits a multinomial logistic model on the engine's own band features of synthetic pages (ml/kind_pages.py, then the
ocr test KindFeatureDump), and evaluates it on the real labelled certificates, one person left out at a time: the
document's answer is the kind with the highest probability over its bands, calibrated with Platt scaling on the
other persons' documents. The threshold is the lowest calibrated probability whose answers are right at least 95 %
of the time. Only aggregates leave the private directory; --publish writes the shipped kind-model.json and the fixed
rows of the Java check.

    python ml/kind.py --synthetic build/ml/kind-synth --pages build/ml/kind-pages --private D:/Secrets/awards
    python ml/kind.py ... --publish
"""
from __future__ import annotations

import argparse
import csv
import datetime
import hashlib
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
from scipy.optimize import minimize
from scipy.stats import beta
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import StratifiedKFold

sys.path.insert(0, str(Path(__file__).resolve().parent))
from dataset import documents  # noqa: E402
from kind_pages import KINDS, OTHER  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
SHIPPED = ROOT / "ocr" / "src" / "main" / "resources" / "kind" / "kind-model.json"
FIXED_ROWS = ROOT / "ocr" / "src" / "test" / "resources" / "kind" / "kind-fixed-rows.json"
REPORT = ROOT / "build" / "ml" / "kind-report.md"
MODEL_REPORT = ROOT / "docs" / "ml" / "MODEL_REPORT.md"
VERSION = 1
CLASSES = (*KINDS, OTHER)
LENGTH = 1624
FEATURES = {"height": 32, "width": 128, "cell": 8, "bins": 9, "block": 2, "geometry": 4, "length": LENGTH}
INSIDE = 0.5
TARGET_PRECISION = 0.95
GRID = tuple(round(0.30 + 0.01 * i, 2) for i in range(70))
C_GRID = (0.01, 0.03, 0.1, 0.3, 1.0)
MIN_ANSWERS = 10
REAL_WEIGHT = 10.0
DIGITS = 6
FIXED = 4
SECTION = "## Kind word classifier (3.4.10)"
TRUTH_CLASSES = (("грамот", "грамота"), ("диплом", "диплом"), ("подяк", "подяка"), ("сертифікат", "сертифікат"),
                 ("посвідчення", "посвідчення"), ("свідоцтво", "свідоцтво"), ("відзнак", "відзнака"),
                 ("certificate", "certificate"), ("diploma", "diploma"), ("dyplom", "dyplom"))


def read_bands(directory: Path) -> tuple[list[dict], np.ndarray]:
    """Reads bands.csv and features.f32 written by KindFeatureDump."""
    with (directory / "bands.csv").open(encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle))
    features = np.fromfile(directory / "features.f32", dtype="<f4").astype(np.float64)
    if features.size != len(rows) * LENGTH:
        raise ValueError(f"{directory}: {features.size} values for {len(rows)} bands")
    return rows, features.reshape(len(rows), LENGTH)


def label_synthetic(rows: list[dict], pages: Path) -> np.ndarray:
    """Labels each band with the page's kind when it holds the kind word, "other" when it misses it, None between."""
    labels = {}
    with (pages / "labels.jsonl").open(encoding="utf-8") as handle:
        for line in handle:
            entry = json.loads(line)
            labels[entry["file"]] = entry
    out = []
    for row in rows:
        entry = labels[row["file"]]
        box = entry["box"]
        if box is None:
            out.append(OTHER)
            continue
        left, top = int(row["left"]), int(row["top"])
        right, bottom = left + int(row["width"]), top + int(row["height"])
        width = max(0, min(right, box[2]) - max(left, box[0]))
        height = max(0, min(bottom, box[3]) - max(top, box[1]))
        inter = width * height
        word = (box[2] - box[0]) * (box[3] - box[1])
        band = (right - left) * (bottom - top)
        if inter >= INSIDE * word and inter >= INSIDE * band:
            out.append(entry["kind"])
        else:
            out.append(OTHER if inter == 0 else None)
    return np.array(out, dtype=object)


def truth_class(title: str | None) -> str:
    text = (title or "").lower()
    for stem, kind in TRUTH_CLASSES:
        if stem in text:
            return kind
    return OTHER


def real_documents(private: Path, rows: list[dict], readings_file: Path, real_csv: Path) -> list[dict]:
    """The labelled real documents read by OCR, each with its bands, truth kind, person and extractor title rule."""
    truth = json.loads((private / "truth.json").read_text(encoding="utf-8"))
    readings = {}
    with readings_file.open(encoding="utf-8") as handle:
        for line in handle:
            entry = json.loads(line)
            readings[entry["document"]] = (entry.get("answer") or {}).get("source")
    numbers = documents(truth)
    rules = {}
    if real_csv.exists():
        with real_csv.open(encoding="utf-8") as handle:
            for row in csv.DictReader(handle):
                if row["field"] == "titleUk":
                    rules[row["document"]] = row["rule"]
    bands = defaultdict(list)
    for i, row in enumerate(rows):
        name = row["file"]
        if name.startswith("ml/kind-pdf/"):
            name = name[len("ml/kind-pdf/"):-len(".png")]
        bands[name].append(i)
    docs = []
    for name, entry in sorted(truth.items()):
        if entry.get("status") != "labelled" or readings.get(name) != "OCR":
            continue
        docs.append({"name": name, "person": name.split("/")[0], "kind": truth_class(entry.get("titleUk")),
                     "bands": bands.get(name, []), "rule": rules.get(str(numbers[name]), "NONE")})
    return docs


def probabilities(x: np.ndarray, mean: np.ndarray, scale: np.ndarray, coef: np.ndarray, intercept: np.ndarray) -> np.ndarray:
    z = ((x - mean) / scale) @ coef.T + intercept
    z -= z.max(axis=1, keepdims=True)
    e = np.exp(z)
    return e / e.sum(axis=1, keepdims=True)


def answer(p: np.ndarray, classes: list[str]) -> tuple[str, float]:
    """The kind with the highest probability over a document's bands, other classes excluded."""
    kinds = [i for i, k in enumerate(classes) if k != OTHER]
    if p.size == 0:
        return OTHER, 0.0
    sub = p[:, kinds]
    band, column = np.unravel_index(np.argmax(sub), sub.shape)
    return classes[kinds[column]], float(sub[band, column])


def logit(s: np.ndarray) -> np.ndarray:
    s = np.clip(s, 1e-6, 1 - 1e-6)
    return np.log(s / (1 - s))


def platt(scores: np.ndarray, right: np.ndarray) -> tuple[float, float]:
    """Fits P(right) = sigmoid(a * logit(score) + b) by maximum likelihood with Platt's smoothed targets."""
    positives = right.sum()
    negatives = right.size - positives
    target = np.where(right, (positives + 1) / (positives + 2), 1 / (negatives + 2))
    z = logit(scores)

    def loss(params: np.ndarray) -> float:
        q = 1 / (1 + np.exp(-(params[0] * z + params[1])))
        q = np.clip(q, 1e-12, 1 - 1e-12)
        return float(-(target * np.log(q) + (1 - target) * np.log(1 - q)).sum())

    result = minimize(loss, np.array([1.0, 0.0]), method="Nelder-Mead")
    return float(result.x[0]), float(result.x[1])


def calibrated(scores: np.ndarray, a: float, b: float) -> np.ndarray:
    return 1 / (1 + np.exp(-(a * logit(scores) + b)))


def clopper(k: int, n: int) -> tuple[float, float]:
    if n == 0:
        return 0.0, 1.0
    low = 0.0 if k == 0 else float(beta.ppf(0.025, k, n - k + 1))
    high = 1.0 if k == n else float(beta.ppf(0.975, k + 1, n - k))
    return low, high


def ece(p: np.ndarray, right: np.ndarray, bins: int = 10) -> float:
    total = 0.0
    for i in range(bins):
        mask = (p >= i / bins) & ((p < (i + 1) / bins) if i < bins - 1 else (p <= 1))
        if mask.any():
            total += mask.sum() / p.size * abs(p[mask].mean() - right[mask].mean())
    return total


def threshold(p: np.ndarray, right: np.ndarray) -> float:
    for tau in GRID:
        chosen = p >= tau
        if chosen.sum() >= MIN_ANSWERS and right[chosen].mean() >= TARGET_PRECISION:
            return tau
    return 1.0


def fit(x: np.ndarray, y: np.ndarray, c: float,
        weights: np.ndarray | None = None) -> tuple[np.ndarray, np.ndarray, LogisticRegression]:
    mean = x.mean(axis=0)
    scale = x.std(axis=0)
    scale[scale < 1e-9] = 1.0
    model = LogisticRegression(C=c, max_iter=3000)
    model.fit((x - mean) / scale, y, sample_weight=weights)
    return mean, scale, model


def weak_labels(docs: list[dict], real_x: np.ndarray, base: tuple, classes: list[str]) -> list[tuple[int, str]]:
    """Labels the real bands from the document's truth: the band the synthetic model finds most like the true kind
    takes the kind, the others "other" unless they look like it too (a repeated heading); a document whose truth is
    no kind word gives "other" to all its bands."""
    mean, scale, model = base
    labels = []
    for doc in docs:
        if not doc["bands"]:
            continue
        if doc["kind"] not in classes or doc["kind"] == OTHER:
            labels.extend((band, OTHER) for band in doc["bands"])
            continue
        p = probabilities(real_x[doc["bands"]], mean, scale, model.coef_, model.intercept_)[:, classes.index(doc["kind"])]
        best = int(np.argmax(p))
        for i, band in enumerate(doc["bands"]):
            if i == best:
                labels.append((band, doc["kind"]))
            elif p[i] < INSIDE:
                labels.append((band, OTHER))
    return labels


def with_real(x: np.ndarray, y: np.ndarray, real_x: np.ndarray, labels: list[tuple[int, str]],
              c: float) -> tuple[np.ndarray, np.ndarray, LogisticRegression]:
    bands = [band for band, _ in labels]
    xs = np.vstack([x, real_x[bands]])
    ys = np.concatenate([y, np.array([kind for _, kind in labels])])
    weights = np.concatenate([np.ones(len(y)), np.full(len(bands), REAL_WEIGHT)])
    return fit(xs, ys, c, weights)


def score_documents(docs: list[dict], real_x: np.ndarray, fitted: tuple, classes: list[str]) -> None:
    mean, scale, model = fitted
    for doc in docs:
        p = probabilities(real_x[doc["bands"]], mean, scale, model.coef_, model.intercept_) if doc["bands"] \
            else np.zeros((0, 0))
        doc["answer"], doc["score"] = answer(p, classes)
        doc["right"] = doc["answer"] == doc["kind"]


def evaluate(docs: list[dict]) -> dict:
    """Leave-one-person-out Platt calibration of out-of-sample scores, the threshold and the aggregates."""
    persons = sorted({d["person"] for d in docs})
    for person in persons:
        train = [d for d in docs if d["person"] != person]
        a, b = platt(np.array([d["score"] for d in train]), np.array([d["right"] for d in train]))
        for d in docs:
            if d["person"] == person:
                d["p"] = float(calibrated(np.array([d["score"]]), a, b)[0])
    p = np.array([d["p"] for d in docs])
    right = np.array([d["right"] for d in docs])
    tau = threshold(p, right)
    answered = p >= tau
    no_line = np.array([d["rule"] in ("POSITIONAL", "IMAGE", "NONE") for d in docs])
    return {"top1": round(float(right.mean()), 4), "ece": round(ece(p, right), 4), "threshold": tau,
            "answered": int(answered.sum()), "answeredRight": int((answered & right).sum()),
            "precision": round(float(right[answered].mean()), 4) if answered.any() else None,
            "precisionInterval": [round(v, 3) for v in clopper(int((answered & right).sum()), int(answered.sum()))],
            "noKindLine": int(no_line.sum()), "noKindLineAnswered": int((answered & no_line).sum()),
            "noKindLineRight": int((answered & no_line & right).sum()),
            "confusions": dict(Counter(f"{d['kind']}->{d['answer']}" for d in docs
                                       if d["p"] >= tau and not d["right"]))}


def study(args: argparse.Namespace) -> dict:
    synth_rows, synth_x = read_bands(Path(args.synthetic))
    synth_y = label_synthetic(synth_rows, Path(args.pages))
    keep = np.array([y is not None for y in synth_y])
    x, y = synth_x[keep], synth_y[keep].astype(str)
    folds = StratifiedKFold(n_splits=5, shuffle=True, random_state=0)
    cv = {}
    for c in C_GRID:
        right = 0
        for train, test in folds.split(x, y):
            mean, scale, model = fit(x[train], y[train], c)
            right += int((model.predict((x[test] - mean) / scale) == y[test]).sum())
        cv[c] = right / y.size
    best_c = max(cv, key=cv.get)
    base = fit(x, y, best_c)
    classes = [str(k) for k in base[2].classes_]
    ml_dir = Path(args.private) / "ml"
    real_rows, real_x = read_bands(ml_dir / "kind-real")
    docs = real_documents(Path(args.private), real_rows, ml_dir / args.readings, ml_dir / args.real_csv)
    score_documents(docs, real_x, base, classes)
    synthetic_only = evaluate(docs)
    for person in sorted({d["person"] for d in docs}):
        train = [d for d in docs if d["person"] != person]
        held = [d for d in docs if d["person"] == person]
        score_documents(held, real_x, with_real(x, y, real_x, weak_labels(train, real_x, base, classes), best_c),
                        classes)
    combined = evaluate(docs)
    final = with_real(x, y, real_x, weak_labels(docs, real_x, base, classes), best_c)
    a, b = platt(np.array([d["score"] for d in docs]), np.array([d["right"] for d in docs]))
    result = {
        "date": datetime.date.today().isoformat(),
        "synthetic": {"bands": int(keep.sum()), "dropped": int((~keep).sum()), "classes": dict(Counter(y)),
                      "cv": {str(c): round(v, 4) for c, v in cv.items()}, "c": best_c},
        "documents": len(docs), "persons": len({d["person"] for d in docs}),
        "truth": dict(Counter(d["kind"] for d in docs)),
        "syntheticOnly": synthetic_only, "real": combined,
        "platt": {"a": round(a, DIGITS), "b": round(b, DIGITS)},
    }
    write_report(result)
    if args.publish:
        mean, scale, model = final
        publish(result, [str(k) for k in model.classes_], mean, scale, model.coef_, model.intercept_, a, b,
                combined["threshold"], x[:FIXED])
    return result


def rounded(values: np.ndarray) -> list:
    return np.vectorize(lambda v: float(f"{v:.{DIGITS}g}"))(values).tolist()


def publish(result: dict, classes: list[str], mean: np.ndarray, scale: np.ndarray, coef: np.ndarray,
            intercept: np.ndarray, a: float, b: float, tau: float, fixed: np.ndarray) -> None:
    model = {"version": VERSION, "family": "logistic", "features": FEATURES, "bands": 3, "classes": classes,
             "other": OTHER, "mean": rounded(mean), "scale": rounded(scale), "coefficients": rounded(coef),
             "intercepts": rounded(intercept), "calibration": {"method": "platt", "a": round(a, DIGITS),
                                                              "b": round(b, DIGITS)},
             "threshold": tau, "study": {"date": result["date"], "documents": result["documents"],
                                         "real": {k: result["real"][k] for k in ("top1", "ece", "answered", "precision")}}}
    SHIPPED.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(model, ensure_ascii=False, separators=(",", ":"))
    SHIPPED.write_text(text, encoding="utf-8")
    shipped = json.loads(text)
    probs = probabilities(fixed, np.array(shipped["mean"]), np.array(shipped["scale"]),
                          np.array(shipped["coefficients"]), np.array(shipped["intercepts"]))
    rows = [{"features": [float(v) for v in row], "probabilities": [float(v) for v in prob]}
            for row, prob in zip(fixed, probs)]
    FIXED_ROWS.parent.mkdir(parents=True, exist_ok=True)
    FIXED_ROWS.write_text(json.dumps({"rows": rows}), encoding="utf-8")
    digest = hashlib.sha256(SHIPPED.read_bytes()).hexdigest()[:16]
    report_section(REPORT.read_text(encoding="utf-8").rstrip("\n") + f"\n\nShipped `kind-model.json` {digest}.\n")
    print(f"published {SHIPPED.relative_to(ROOT)} ({digest})")


def report_section(section: str) -> None:
    """Replaces this study's section of docs/ml/MODEL_REPORT.md, or appends it."""
    text = MODEL_REPORT.read_text(encoding="utf-8") if MODEL_REPORT.is_file() else ""
    if SECTION in text:
        head, _, tail = text.partition(SECTION)
        rest = tail.split("\n## ", 1)
        text = head + section + ("\n## " + rest[1] if len(rest) > 1 else "")
    else:
        text = text.rstrip("\n") + "\n\n" + section
    MODEL_REPORT.write_text(text, encoding="utf-8")


def write_report(result: dict) -> None:
    lines = [SECTION, "", f"Run {result['date']}.", "",
             f"- Synthetic bands: {result['synthetic']['bands']} ({result['synthetic']['dropped']} ambiguous "
             f"dropped); 5-fold accuracy by C {result['synthetic']['cv']}, chosen C {result['synthetic']['c']}.",
             f"- Real documents read by OCR: {result['documents']} of {result['persons']} persons; truth "
             f"{result['truth']}.",
             "- Reproduce: `python ml/kind_pages.py fonts`, `python ml/kind_pages.py render --count 3000`; in `ocr/` "
             "`mvnw test -Dtest=KindFeatureDump -Dkind.in=../build/ml/kind-pages -Dkind.out=../build/ml/kind-synth` "
             "and the same with `-Dkind.in=<dir> -Dkind.out=<dir>/ml/kind-real` (after `python ml/kind_pages.py pdf-pages "
             "--private <dir>`); then `python ml/kind.py --synthetic build/ml/kind-synth --pages "
             "build/ml/kind-pages --private <dir> --publish`.", ""]
    for name, key in (("Synthetic training only", "syntheticOnly"),
                      ("Synthetic and the other persons' weakly labelled bands (shipped)", "real")):
        m = result[key]
        lines += [f"{name}: top-1 kind right {m['top1']:.1%}; leave-one-person-out Platt ECE {m['ece']:.3f}; "
                  f"threshold {m['threshold']}: {m['answered']} answered, {m['answeredRight']} right (precision "
                  f"{m['precision']}, 95 % interval {m['precisionInterval']}); without a kind line in the text "
                  f"{m['noKindLine']}: {m['noKindLineAnswered']} answered, {m['noKindLineRight']} right; wrong above "
                  f"the threshold {m['confusions'] or 'none'}.", ""]
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text("\n".join(lines), encoding="utf-8")
    sys.stdout.reconfigure(encoding="utf-8")
    print("\n".join(lines))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--synthetic", required=True)
    parser.add_argument("--pages", required=True)
    parser.add_argument("--private", required=True)
    parser.add_argument("--readings", default="readings.jsonl")
    parser.add_argument("--real-csv", default="real.csv")
    parser.add_argument("--publish", action="store_true")
    study(parser.parse_args(argv))
    return 0


if __name__ == "__main__":
    sys.exit(main())

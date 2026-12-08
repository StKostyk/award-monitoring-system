"""Duplicate study of Feature 3.4 (story 3.4.6).

Compares the Fellegi-Sunter model with three latent classes (duplicate, series, unrelated) fitted by EM, the same
model with supervised parameters, the two-class EM baseline and the current rule (same date and title similarity
of at least 0.6) by precision, recall and F1 on synthetic perturbed copies and, with --private, on the real labelled
awards. Only aggregates leave the private directory; --publish writes the shipped duplicate-model.json.
"""
from __future__ import annotations

import argparse
import datetime
import json
import math
import re
import sys
from collections import Counter
from pathlib import Path

import numpy as np

from common import replace_section

ROOT = Path(__file__).resolve().parent.parent
SHIPPED = ROOT / "backend" / "src" / "main" / "resources" / "duplicates" / "duplicate-model.json"
REPORT = ROOT / "docs" / "ml" / "MODEL_REPORT.md"
VERSION = 1
FIELDS = ("title", "date", "issuer", "category", "file")
LEVELS = (4, 4, 4, 2, 2)
CLASSES = ("D", "S", "U")
CANDIDATE = 0.3
RULE = 0.6
MATCH = 0.5
REPORTED_TITLE_LEVEL = 2
TOLERANCE = 1e-6
MAX_ITERATIONS = 300
STARTS = 20
SAME_OPTIMUM = 1e-3
MAX_SHARE = 0.5
DIGITS = 6
SECTION = "## Duplicate model (3.4.6)"
WORD = re.compile(r"[^\w]+", re.UNICODE)


def trigrams(text: str | None) -> set[str]:
    """The trigrams of pg_trgm: lower-cased words padded with two spaces in front and one behind."""
    grams: set[str] = set()
    for word in WORD.split((text or "").lower()):
        if word:
            padded = f"  {word} "
            grams.update(padded[i:i + 3] for i in range(len(padded) - 2))
    return grams


def similarity(a: str | None, b: str | None) -> float:
    """pg_trgm similarity: shared trigrams over all trigrams."""
    left, right = trigrams(a), trigrams(b)
    union = len(left | right)
    return len(left & right) / union if union else 0.0


def title_similarity(a: dict, b: dict) -> float:
    """The highest similarity of the Ukrainian and English titles."""
    return max(similarity(a.get("titleUk"), b.get("titleUk")), similarity(a.get("title"), b.get("title")))


def normalised(text: str | None) -> str:
    return " ".join((text or "").lower().split())


def levels(a: dict, b: dict) -> tuple[int, ...]:
    """The comparison vector of AC-6.1, level 0 the closest."""
    title = title_similarity(a, b)
    title_level = 0 if title >= 0.9 else 1 if title >= 0.7 else 2 if title >= 0.5 else 3
    if a.get("date") is None or b.get("date") is None:
        date_level = 3
    else:
        gap = abs((a["date"] - b["date"]).days)
        date_level = 0 if gap == 0 else 1 if gap <= 7 else 2 if gap <= 366 else 3
    left, right = normalised(a.get("issuer")), normalised(b.get("issuer"))
    if not left or not right:
        issuer_level = 3
    else:
        issuer_level = 0 if left == right else 1 if similarity(left, right) >= 0.8 else 2
    category_level = 0 if a.get("category") is not None and a.get("category") == b.get("category") else 1
    file_level = 0 if a.get("file") and a.get("file") == b.get("file") else 1
    return title_level, date_level, issuer_level, category_level, file_level


def candidates(awards: list[dict]) -> list[tuple[dict, dict]]:
    """Pairs of one block (same person) with a title similarity of at least 0.3."""
    pairs = []
    for i, a in enumerate(awards):
        for b in awards[i + 1:]:
            if a["person"] == b["person"] and title_similarity(a, b) >= CANDIDATE:
                pairs.append((a, b))
    return pairs


def reported(model: dict, vector: tuple[int, ...]) -> bool:
    """A possible duplicate: P(D | vector) of at least 0.5 and a title similarity of at least 0.5."""
    return vector[0] <= REPORTED_TITLE_LEVEL and probability(model, vector) >= MATCH


def rule(a: dict, b: dict) -> bool:
    """The rule before 3.4.6: same date and a title similarity of at least 0.6."""
    return a.get("date") is not None and a.get("date") == b.get("date") and title_similarity(a, b) >= RULE


def patterns(vectors: list[tuple[int, ...]]) -> tuple[np.ndarray, np.ndarray]:
    counted = Counter(vectors)
    keys = sorted(counted)
    return np.array(keys, dtype=int).reshape(-1, len(FIELDS)), np.array([counted[k] for k in keys], dtype=float)


def likelihoods(model: dict, x: np.ndarray) -> np.ndarray:
    """Per pattern and class: weight times the product of the level probabilities."""
    weights = np.array(model["weights"])
    result = np.tile(weights, (len(x), 1))
    for j, field in enumerate(FIELDS):
        theta = np.array(model["theta"][field])
        result *= theta[:, x[:, j]].T
    return result


def probability(model: dict, vector: tuple[int, ...]) -> float:
    """P(D | vector), class 0 being D."""
    joint = likelihoods(model, np.array([vector]))[0]
    return float(joint[0] / joint.sum())


def maximise(x: np.ndarray, w: np.ndarray, r: np.ndarray) -> dict:
    """M step with add-one smoothing of the level probabilities."""
    mass = (w[:, None] * r).sum(axis=0)
    theta = {}
    for j, field in enumerate(FIELDS):
        counts = np.array([[(w * r[:, c] * (x[:, j] == level)).sum() for level in range(LEVELS[j])]
                           for c in range(r.shape[1])])
        theta[field] = ((counts + 1) / (mass[:, None] + LEVELS[j])).tolist()
    return {"weights": (mass / mass.sum()).tolist(), "theta": theta}


def start(x: np.ndarray, classes: int) -> np.ndarray:
    """Initial responsibilities: close title and date as D, close title another year as S, the rest as U."""
    duplicate = (x[:, 0] == 0) & (x[:, 1] <= 1)
    r = np.full((len(x), classes), 0.1)
    if classes == 3:
        series = (x[:, 0] <= 1) & (x[:, 1] >= 2)
        r[duplicate, 0] = 1
        r[series & ~duplicate, 1] = 1
        r[~duplicate & ~series, 2] = 1
    else:
        r[duplicate, 0] = 1
        r[~duplicate, 1] = 1
    return r / r.sum(axis=1, keepdims=True)


def ordered(model: dict) -> dict:
    """D is the class with the most pairs at the top title level and a date within 7 days, S the next by title."""
    score = [model["weights"][c] * model["theta"]["title"][c][0] * (model["theta"]["date"][c][0]
             + model["theta"]["date"][c][1]) for c in range(len(model["weights"]))]
    first = int(np.argmax(score))
    rest = sorted((c for c in range(len(score)) if c != first), key=lambda c: -model["theta"]["title"][c][0])
    order = [first, *rest]
    return {"weights": [model["weights"][c] for c in order],
            "theta": {field: [model["theta"][field][c] for c in order] for field in FIELDS}}


def plausible(model: dict) -> bool:
    """The D-class check of the backend: the D class has the top title level more often than U, a date within 7
    days more often than every other class, and a weight of at most one half."""
    title, date, weights = model["theta"]["title"], model["theta"]["date"], model["weights"]
    near = [date[c][0] + date[c][1] for c in range(len(weights))]
    return weights[0] <= MAX_SHARE and title[0][0] > title[-1][0] and all(near[0] > v for v in near[1:])


def em(x: np.ndarray, w: np.ndarray, responsibilities: np.ndarray) -> dict:
    """EM from one start; stops on a log-likelihood gain under 1e-6 or after 300 iterations."""
    model = maximise(x, w, responsibilities)
    previous = -np.inf
    iterations = 0
    for iterations in range(1, MAX_ITERATIONS + 1):
        joint = likelihoods(model, x)
        total = joint.sum(axis=1)
        log_likelihood = float((w * np.log(total)).sum())
        model = maximise(x, w, joint / total[:, None])
        if log_likelihood - previous < TOLERANCE:
            break
        previous = log_likelihood
    log_likelihood = float((w * np.log(likelihoods(model, x).sum(axis=1))).sum())
    return {**ordered(model), "iterations": iterations, "logLikelihood": log_likelihood}


def posterior(model: dict, x: np.ndarray) -> np.ndarray:
    joint = likelihoods(model, x)
    return joint[:, 0] / joint.sum(axis=1)


def decisions(model: dict, x: np.ndarray) -> np.ndarray:
    return np.array([reported(model, tuple(int(v) for v in row)) for row in x])


def fit(vectors: list[tuple[int, ...]], classes: int = 3, starts: int = STARTS, seed: int = 42) -> dict:
    """EM from the heuristic start and from random responsibilities drawn with the seed; keeps the start with the
    highest log-likelihood among those passing the D-class check, the heuristic start when none passes. Agreement
    is the lowest pair-weighted share of possible-duplicate decisions a passing start shares with the kept one, the
    spread the largest log-likelihood gap and the probability gap the largest P(D | vector) difference to it."""
    x, w = patterns(vectors)
    rng = np.random.default_rng(seed)
    initial = [start(x, classes)] + [rng.dirichlet(np.ones(classes), size=len(x)) for _ in range(starts)]
    fits = [em(x, w, r) for r in initial]
    passing = [i for i, f in enumerate(fits) if plausible(f)]
    chosen = max(passing, key=lambda i: fits[i]["logLikelihood"]) if passing else 0
    best = fits[chosen]
    kept = decisions(best, x)
    agreement = min((float((w * (decisions(fits[i], x) == kept)).sum() / w.sum()) for i in passing), default=1.0)
    at_best = sum(1 for i in passing if fits[i]["logLikelihood"] >= best["logLikelihood"] - SAME_OPTIMUM)
    spread = max((best["logLikelihood"] - fits[i]["logLikelihood"] for i in passing), default=0.0)
    probabilities = posterior(best, x)
    gap = max((float(np.abs(posterior(fits[i], x) - probabilities).max()) for i in passing), default=0.0)
    return {**best, "pairs": int(w.sum()),
            "starts": {"total": len(fits), "passing": len(passing), "atBest": at_best, "chosen": chosen,
                       "agreement": round(agreement, DIGITS), "logLikelihoodSpread": round(spread, 3),
                       "probabilityGap": round(gap, DIGITS)}}


def supervised(vectors: list[tuple[int, ...]], labels: list[str]) -> dict:
    """Parameters counted from the labelled classes, with the same smoothing."""
    x = np.array(vectors, dtype=int).reshape(-1, len(FIELDS))
    r = np.array([[1.0 if label == c else 0.0 for c in CLASSES] for label in labels])
    return maximise(x, np.ones(len(x)), r)


def scores(predicted: np.ndarray, truth: np.ndarray) -> dict:
    hits = float((predicted & truth).sum())
    precision = hits / predicted.sum() if predicted.sum() else 0.0
    recall = hits / truth.sum() if truth.sum() else 0.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    return {"precision": precision, "recall": recall, "f1": f1}


def evaluate(predicted: np.ndarray, truth: np.ndarray, persons: np.ndarray, rounds: int, seed: int) -> dict:
    """Precision, recall and F1 with 95 % percentile intervals of a bootstrap over persons."""
    point = scores(predicted, truth)
    rng = np.random.default_rng(seed)
    unique = np.unique(persons)
    draws = {name: [] for name in point}
    for _ in range(rounds):
        chosen = rng.choice(unique, size=len(unique), replace=True)
        index = np.concatenate([np.flatnonzero(persons == p) for p in chosen])
        for name, value in scores(predicted[index], truth[index]).items():
            draws[name].append(value)
    return {name: {"value": round(value, 3),
                   "interval": [round(float(np.percentile(draws[name], q)), 3) for q in (2.5, 97.5)]}
            for name, value in point.items()}


TITLES = (
    "Грамота за сумлінну працю", "Почесна грамота Міністерства освіти і науки України",
    "Диплом переможця обласної олімпіади з математики", "Подяка за участь у науковій конференції",
    "Диплом І ступеня чемпіонату області з легкої атлетики", "Грамота за перемогу в міському турнірі з шахів",
    "Подяка ректора за організацію студентської олімпіади", "Диплом лауреата конкурсу молодих науковців",
    "Сертифікат учасника міжнародного семінару", "Грамота за активну громадську діяльність",
    "Диплом ІІ ступеня Всеукраїнського конкурсу студентських робіт", "Почесний знак «Відмінник освіти»",
    "Подяка за підготовку призерів чемпіонату України з плавання", "Диплом кандидата у майстри спорту",
    "Грамота обласної ради за багаторічну працю", "Медаль «За наукові досягнення»",
)
ISSUERS = (
    "Чернівецький національний університет імені Юрія Федьковича", "Міністерство освіти і науки України",
    "Чернівецька обласна державна адміністрація", "Федерація легкої атлетики України",
    "Чернівецька міська рада", "Національна академія наук України",
)
KINDS = ("sport", "science", "university", "school", "other")


def typo(text: str, rng: np.random.Generator) -> str:
    if len(text) < 4:
        return text
    i = int(rng.integers(1, len(text) - 1))
    kind = rng.integers(3)
    if kind == 0:
        return text[:i] + text[i + 1:]
    if kind == 1:
        return text[:i] + text[i] + text[i:]
    return text[:i] + text[i + 1] + text[i] + text[i + 2:] if i + 2 <= len(text) else text


def synthetic(seed: int, persons: int = 120) -> tuple[list[dict], set[tuple[int, int]], set[tuple[int, int]]]:
    """Awards of synthetic persons with perturbed copies (duplicates) and the same event in other years (series)."""
    rng = np.random.default_rng(seed)
    events = [{"titleUk": title if variant == 0 else f"{title} {variant}", "issuer": str(rng.choice(ISSUERS)),
               "category": str(rng.choice(KINDS)), "day": int(rng.integers(0, 365))}
              for title in TITLES for variant in range(4)]
    awards: list[dict] = []
    duplicates: set[tuple[int, int]] = set()
    series: set[tuple[int, int]] = set()
    for person in range(persons):
        for event_index in rng.choice(len(events), size=int(rng.integers(3, 9)), replace=False):
            event = events[int(event_index)]
            year = int(rng.integers(2012, 2024))
            award = {"id": len(awards), "person": person, "titleUk": event["titleUk"], "title": None,
                     "date": datetime.date(year, 1, 1) + datetime.timedelta(days=event["day"]),
                     "issuer": event["issuer"] if rng.random() < 0.8 else None,
                     "category": event["category"], "file": f"f{len(awards)}" if rng.random() < 0.7 else None}
            awards.append(award)
            original = award["id"]
            if rng.random() < 0.4:
                other = events[int(rng.integers(len(events)))]
                if other["titleUk"] != event["titleUk"]:
                    awards.append({**award, "id": len(awards), "titleUk": other["titleUk"],
                                   "category": other["category"] if rng.random() < 0.5 else award["category"],
                                   "file": f"f{len(awards)}" if award["file"] else None})
            if rng.random() < 0.3:
                later = datetime.date(year + int(rng.integers(1, 4)), 1, 1)
                awards.append({**award, "id": len(awards), "file": f"f{len(awards)}" if award["file"] else None,
                               "date": later + datetime.timedelta(days=event["day"] + int(rng.integers(-3, 4)))})
                series.add((original, len(awards) - 1))
            if rng.random() < 0.25:
                copy = {**award, "id": len(awards)}
                if rng.random() < 0.6:
                    copy["titleUk"] = typo(award["titleUk"], rng)
                if rng.random() < 0.4:
                    copy["date"] = award["date"] + datetime.timedelta(days=int(rng.choice([-5, -2, -1, 1, 2, 3, 30])))
                if copy["issuer"] and rng.random() < 0.3:
                    copy["issuer"] = copy["issuer"].upper()
                if rng.random() < 0.15:
                    copy["category"] = str(rng.choice(KINDS))
                if rng.random() < 0.5:
                    copy["file"] = f"f{len(awards)}" if award["file"] else None
                awards.append(copy)
                duplicates.add((original, copy["id"]))
    return awards, duplicates, series


def real(directory: Path) -> tuple[list[dict], set[tuple[int, int]], set[tuple[int, int]]]:
    """The labelled awards of the private set: sameAs pairs are duplicates, the same title another year a series."""
    truth = json.loads((directory / "truth.json").read_text(encoding="utf-8"))
    names = sorted(name for name, entry in truth.items() if entry.get("status") == "labelled")
    ids = {name: i for i, name in enumerate(names)}
    awards = []
    for name in names:
        entry = truth[name]
        try:
            date = datetime.date.fromisoformat(str(entry.get("awardDate")))
        except ValueError:
            date = None
        awards.append({"id": ids[name], "person": name.split("/")[0], "titleUk": entry.get("titleUk"), "title": None,
                       "date": date, "issuer": entry.get("awardingOrganization"), "category": entry.get("kind"),
                       "file": None})
    duplicates = {tuple(sorted((ids[name], ids[truth[name]["sameAs"]]))) for name in names
                  if truth[name].get("sameAs") in ids}
    series = {(a["id"], b["id"]) for a, b in candidates(awards) if (a["id"], b["id"]) not in duplicates
              and normalised(a["titleUk"]) == normalised(b["titleUk"]) and a["date"] and b["date"]
              and a["date"].year != b["date"].year}
    return awards, duplicates, series


def label(pair: tuple[dict, dict], duplicates: set, series: set) -> str:
    key = tuple(sorted((pair[0]["id"], pair[1]["id"])))
    return "D" if key in duplicates else "S" if key in series else "U"


def compare(name: str, awards: list[dict], duplicates: set, series: set, em: dict, args) -> dict:
    """The four methods on one set; EM parameters are those fitted on the synthetic pairs."""
    pairs = candidates(awards)
    vectors = [levels(a, b) for a, b in pairs]
    labels = [label(p, duplicates, series) for p in pairs]
    truth = np.array([lab == "D" for lab in labels])
    persons = np.array([str(a["person"]) for a, _ in pairs])
    methods = {
        "rule": np.array([rule(a, b) for a, b in pairs]),
        "em3": np.array([reported(em["three"], v) for v in vectors]),
        "em2": np.array([reported(em["two"], v) for v in vectors]),
        "supervised": np.array([reported(em["supervised"], v) for v in vectors]),
    }
    missed = len({tuple(sorted(d)) for d in duplicates}) - int(truth.sum())
    return {"set": name, "awards": len(awards), "pairs": len(pairs), "duplicates": int(truth.sum()),
            "series": labels.count("S"), "duplicatesOutsideCandidates": missed,
            "methods": {m: evaluate(p, truth, persons, args.rounds, args.seed) for m, p in methods.items()}}


def rounded(model: dict) -> dict:
    return {"classes": list(CLASSES[:len(model["weights"])]),
            "weights": [round(v, DIGITS) for v in model["weights"]],
            "theta": {f: [[round(v, DIGITS) for v in row] for row in model["theta"][f]] for f in FIELDS}}


def run(args) -> dict:
    awards, duplicates, series = synthetic(args.seed)
    pairs = candidates(awards)
    vectors = [levels(a, b) for a, b in pairs]
    labels = [label(p, duplicates, series) for p in pairs]
    shipped_vectors = list(vectors)
    private = real(Path(args.private)) if args.private else None
    if private:
        shipped_vectors += [levels(a, b) for a, b in candidates(private[0])]
    em = {"three": fit(vectors, starts=args.starts, seed=args.seed),
          "two": fit(vectors, 2, starts=args.starts, seed=args.seed), "supervised": supervised(vectors, labels)}
    held_out = synthetic(args.seed + 1)
    results = {"sets": [compare("synthetic (held out)", *held_out, em, args)]}
    if private:
        results["sets"].append(compare("real", *private, em, args))
    shipped = fit(shipped_vectors, starts=args.starts, seed=args.seed)
    results["shipped"] = {"pairs": shipped["pairs"], "iterations": shipped["iterations"],
                          "logLikelihood": round(shipped["logLikelihood"], 3),
                          "matchShare": round(shipped["weights"][0], 5), "starts": shipped["starts"]}
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    (out / "duplicates.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
    (out / "duplicates.md").write_text(report(results), encoding="utf-8")
    if args.publish and not shipped["starts"]["passing"]:
        raise RuntimeError("No EM start passes the D-class check; duplicate-model.json is left unchanged.")
    if args.publish:
        document = {"version": VERSION, "trainedAt": args.trained_at, **results["shipped"],
                    "parameters": rounded(shipped)}
        SHIPPED.parent.mkdir(parents=True, exist_ok=True)
        SHIPPED.write_text(json.dumps(document, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        publish(report(results))
    return results


def report(results: dict) -> str:
    lines = [SECTION, "",
             "Fellegi-Sunter with three latent classes (duplicate, series, unrelated) by EM, against the two-class "
             "EM baseline, supervised parameters and the rule before 3.4.6 (same date, title similarity ≥ 0.6). "
             "A pair is a possible duplicate at P(D | γ) ≥ 0.5 with a title similarity of at least 0.5; intervals are 95 % percentile intervals of a "
             "bootstrap over persons.", ""]
    names = {"rule": "rule", "em3": "EM, 3 classes", "em2": "EM, 2 classes", "supervised": "supervised"}
    for entry in results["sets"]:
        lines += [f"**{entry['set']}**: {entry['awards']} awards, {entry['pairs']} candidate pairs, "
                  f"{entry['duplicates']} duplicates, {entry['series']} series pairs"
                  f" ({entry['duplicatesOutsideCandidates']} duplicates below the candidate similarity).", "",
                  "| Method | Precision | Recall | F1 |", "|---|---|---|---|"]
        for key, label_ in names.items():
            m = entry["methods"][key]
            cells = [f"{m[s]['value']:.3f} [{m[s]['interval'][0]:.3f}, {m[s]['interval'][1]:.3f}]"
                     for s in ("precision", "recall", "f1")]
            lines.append(f"| {label_} | " + " | ".join(cells) + " |")
        lines.append("")
    if any(entry["set"] == "real" for entry in results["sets"]):
        lines += ["The real set holds few duplicate pairs (`sameAs`), so its intervals are wide; its false matches are "
                  "different certificates of one person with a similar title on a near date, and the rule has them "
                  "too.", ""]
    shipped = results["shipped"]
    starts = shipped["starts"]
    lines += [f"Shipped parameters: EM on {shipped['pairs']} candidate pairs, {shipped['iterations']} iterations, "
              f"duplicate share {shipped['matchShare']}.", "", dependence(starts), ""]
    return "\n".join(lines)


def dependence(starts: dict) -> str:
    """The start paragraph; the agreement is floored and the probability gap raised to the printed digits."""
    tried = f"Dependence on the start: EM ran from the heuristic start and {starts['total'] - 1} random starts; "
    if not starts["passing"]:
        return tried + "none passes the D-class check of the backend, so the parameters are not shipped."
    origin = "the heuristic start" if starts["chosen"] == 0 else f"random start {starts['chosen']}"
    agreement = math.floor(starts["agreement"] * 1000) / 10
    gap = math.ceil(starts["probabilityGap"] * 10_000) / 10_000
    return (tried + f"{starts['passing']} of {starts['total']} pass the D-class check of the backend and end at "
            f"most {starts['logLikelihoodSpread']} below the best log-likelihood ({starts['atBest']} within "
            f"{SAME_OPTIMUM}); the shipped parameters come from {origin}. Over the observed comparison vectors, "
            f"P(D | γ) of a passing start differs from the shipped one by at most {gap:.4f}, and the "
            f"possible-duplicate decisions agree on at least {agreement:.1f} % of the candidate pairs.")


def publish(section: str) -> None:
    replace_section(REPORT, SECTION, section)


def main(argv: list[str] | None = None) -> int:
    """Command line entry."""
    parser = argparse.ArgumentParser(description="Duplicate study of Feature 3.4 (story 3.4.6).")
    parser.add_argument("--private", help="private directory whose truth.json holds the labelled awards")
    parser.add_argument("--out", required=True)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--rounds", type=int, default=1000, help="bootstrap rounds over persons")
    parser.add_argument("--starts", type=int, default=STARTS, help="random EM starts next to the heuristic one")
    parser.add_argument("--trained-at", default=datetime.date.today().isoformat())
    parser.add_argument("--publish", action="store_true", help="write duplicate-model.json and the report section")
    args = parser.parse_args(argv)
    if args.private and not (Path(args.private) / "truth.json").is_file():
        print(f"No truth.json in {args.private}.", file=sys.stderr)
        return 2
    results = run(args)
    best = max(results["sets"][0]["methods"].items(), key=lambda kv: kv[1]["f1"]["value"])[0]
    print(f"Best F1 on the held-out synthetic set: {best}; report in {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

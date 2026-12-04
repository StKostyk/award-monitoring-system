"""Turns the extractor rows into the labelled dataset (3.4.2 AC-2.1, AC-2.2, AC-2.4).

Usage:
    python ml/dataset.py synthetic --rows build/ml/synthetic-rows.jsonl --out build/ml/synthetic.csv
    python ml/dataset.py private --dir <private dir>

The rows come from the backend harness ``DatasetRows``: one JSON object per document field with the read value, the
recognised text, the truth (synthetic only) and the reading features. The synthetic set writes one CSV row per found
field and prints the wrong share per condition. The private set joins ``truth.json`` of the private directory,
writes ``<dir>/ml/real.csv`` there and only counts to ``build/ml/real-summary.md``.
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parent))

from compare import issuer_forms, normalise, wrong  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
GROUPS = ROOT / "ocr" / "src" / "test" / "resources" / "dataset" / "issuers.txt"
FIELDS = ("titleUk", "awardingOrganization", "awardDate")
FEATURES = ("featuresVersion", "source", "pages", "angle", "grayRange", "meanConfidence", "lineCount",
            "lineConfidence", "rule", "issuerSimilarity", "length", "letterShare", "dateComplete")
COLUMNS = ("document", "template", "condition", "issuerGroup", "field", *FEATURES, "confidence", "wrong")
REAL_COLUMNS = ("document", "person", "template", "condition", "issuerGroup", "field", *FEATURES, "confidence",
                "wrong")
PERSON = re.compile(r"^P\d+$")
LARGE_SHARE = 0.4


def read_rows(path: Path) -> list[dict]:
    """Reads the JSON lines written by the backend harness."""
    with path.open(encoding="utf-8") as lines:
        return [json.loads(line) for line in lines if line.strip()]


def csv_row(row: dict, label: int, columns: tuple[str, ...], extra: dict | None = None) -> dict:
    """One CSV row: the identifying columns, every feature (empty when absent) and the label."""
    features = row.get("features") or {}
    values = {**row, **(extra or {})}
    out = {}
    for column in columns:
        if column in FEATURES:
            value = features.get(column, "")
            out[column] = int(value) if isinstance(value, bool) else value
        elif column == "wrong":
            out[column] = label
        else:
            out[column] = values.get(column, "")
    return out


def write_csv(path: Path, columns: tuple[str, ...], rows: list[dict]) -> None:
    """Writes the rows atomically with the given columns in this order."""
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".tmp")
    try:
        with temporary.open("w", encoding="utf-8", newline="") as out:
            writer = csv.DictWriter(out, fieldnames=list(columns), extrasaction="raise")
            writer.writeheader()
            writer.writerows(rows)
        os.replace(temporary, path)
    finally:
        temporary.unlink(missing_ok=True)


def synthetic(rows: list[dict], out: Path, forms: dict[str, int]) -> dict:
    """Labels the synthetic rows and writes the CSV; returns the wrong and not-found counts per condition."""
    written = []
    stats: dict[str, Counter] = defaultdict(Counter)
    for row in rows:
        counts = stats[row["condition"]]
        counts["fields"] += 1
        if not row.get("found"):
            counts["notFound"] += 1
            continue
        label = wrong(row["field"], row.get("value"), row.get("recognised"), row.get("truth"), forms)
        counts["wrong"] += label
        if "javaWrong" in row and row["javaWrong"] != label:
            counts["disagree"] += 1
        written.append(csv_row(row, label, COLUMNS))
    write_csv(out, COLUMNS, written)
    return stats


def issuer_groups(path: Path = GROUPS) -> dict[str, str]:
    """Maps every normalised form of a generated issuer to its group."""
    groups: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        entry = line.strip()
        if entry and not entry.startswith("#"):
            group, *names = (part.strip() for part in entry.split("|"))
            for name in names:
                groups.setdefault(normalise(name), group)
    return groups


def documents(truth: dict) -> dict[str, int]:
    """Numbers the labelled documents; a document named as the same certificate as another gets its number."""
    numbers: dict[str, int] = {}
    for name in sorted(truth):
        numbers[name] = len(numbers) + 1
    for name, entry in truth.items():
        target = entry.get("sameAs")
        seen = {name}
        while target in truth and target not in seen:
            seen.add(target)
            numbers[name] = numbers[target]
            target = truth[target].get("sameAs")
    return numbers


def private(directory: Path, summary: Path, forms: dict[str, int]) -> dict:
    """Labels the real rows, writes ``<dir>/ml/real.csv`` and a summary of counts only; returns the counts."""
    truth = {name: entry
             for name, entry in json.loads((directory / "truth.json").read_text(encoding="utf-8")).items()
             if isinstance(entry, dict)}
    numbers = documents(truth)
    groups = issuer_groups()
    written = []
    counts: dict[str, Counter] = {"field": Counter(), "person": Counter(), "kind": Counter()}
    totals = Counter()
    for row in read_rows(directory / "ml" / "rows.jsonl"):
        name = row["document"]
        entry = truth.get(name)
        if entry is None or entry.get("status") != "labelled":
            continue
        person = name.split("/", 1)[0]
        if not PERSON.match(person):
            raise ValueError("a document lies outside the P1 ... Pn subdirectories")
        kind = entry.get("kind") or "other"
        totals["fields"] += 1
        if not row.get("found"):
            totals["notFound"] += 1
            continue
        label = wrong(row["field"], row.get("value"), row.get("recognised"), entry.get(row["field"]), forms)
        group = groups.get(normalise(entry.get("awardingOrganization")), "other")
        written.append(csv_row(row, label, REAL_COLUMNS, {
            "document": numbers[name], "person": person, "template": kind, "condition": "real",
            "issuerGroup": group}))
        for key, value in (("field", row["field"]), ("person", person), ("kind", kind)):
            counts[key][value, "rows"] += 1
            counts[key][value, "wrong"] += label
    write_csv(directory / "ml" / "real.csv", REAL_COLUMNS, written)
    statuses = Counter(entry.get("status") for entry in truth.values())
    write_summary(summary, statuses, totals, counts, len(written))
    return {"rows": len(written), **totals}


def write_summary(path: Path, statuses: Counter, totals: Counter, counts: dict[str, Counter], rows: int) -> None:
    """Writes the real-set summary: counts and shares only, never a name, a value or a text."""
    lines = ["# Real set summary", "",
             f"Documents: {statuses['labelled']} labelled, {statuses['unreadable']} unreadable, "
             f"{statuses[None] + statuses['pending']} not labelled", "",
             f"Fields: {totals['fields']}, rows: {rows}, not found: {share(totals['notFound'], totals['fields'])}"]
    for key in ("field", "person", "kind"):
        lines += ["", f"| {key.capitalize()} | Rows | Wrong share |", "|---|---|---|"]
        for value in sorted({value for value, _ in counts[key]}):
            lines.append(f"| {value} | {counts[key][value, 'rows']} | "
                         f"{share(counts[key][value, 'wrong'], counts[key][value, 'rows'])} |")
    people = {value: counts["person"][value, "rows"] for value, _ in counts["person"]}
    large = [person for person, number in sorted(people.items()) if rows and number / rows > LARGE_SHARE]
    if large:
        lines += ["", f"More than 40 % of the rows come from {', '.join(large)}."]
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def share(part: int, whole: int) -> str:
    """A share as a whole percentage."""
    return f"{100 * part / whole:.0f} %" if whole else "n/a"


def inside(path: Path, parent: Path) -> bool:
    """Whether a path lies in a directory."""
    try:
        path.resolve().relative_to(parent.resolve())
        return True
    except ValueError:
        return False


def main(argv: list[str] | None = None) -> int:
    """Runs one of the two commands."""
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    commands = parser.add_subparsers(dest="command", required=True)
    synthetic_command = commands.add_parser("synthetic")
    synthetic_command.add_argument("--rows", type=Path, default=ROOT / "build" / "ml" / "synthetic-rows.jsonl")
    synthetic_command.add_argument("--out", type=Path, default=ROOT / "build" / "ml" / "synthetic.csv")
    private_command = commands.add_parser("private")
    private_command.add_argument("--dir", type=Path, required=True)
    args = parser.parse_args(argv)
    forms = issuer_forms()
    if args.command == "synthetic":
        stats = synthetic(read_rows(args.rows), args.out, forms)
        print("| Condition | Fields | Not found | Wrong share of found |")
        for condition, counts in sorted(stats.items()):
            found = counts["fields"] - counts["notFound"]
            print(f"| {condition} | {counts['fields']} | {share(counts['notFound'], counts['fields'])} | "
                  f"{share(counts['wrong'], found)} |")
        disagree = sum(counts["disagree"] for counts in stats.values())
        if disagree:
            print(f"{disagree} labels differ from the Java comparison; fix compare.py first.", file=sys.stderr)
            return 1
        return 0
    if inside(args.dir, ROOT):
        print("The private directory must lie outside the repository.", file=sys.stderr)
        return 1
    totals = private(args.dir, ROOT / "build" / "ml" / "real-summary.md", forms)
    print(f"Real set: {totals['rows']} rows; summary in build/ml/real-summary.md")
    return 0


if __name__ == "__main__":
    sys.exit(main())

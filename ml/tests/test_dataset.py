"""AC-2.1, AC-2.2 and AC-2.4: the CSV column set, the not-found share and the counts-only summary."""

import csv
import json

import pytest

import dataset
from compare import issuer_forms

FORMS = issuer_forms()
FEATURES = {"featuresVersion": 1, "source": "IMAGE", "pages": 1, "angle": -9.8, "grayRange": 201.0,
            "meanConfidence": 0.91, "lineCount": 12, "lineConfidence": 0.88, "rule": "ANCHORED", "length": 15,
            "letterShare": 0.93}


def row(document, field, value, truth=None, found=True, condition="SCAN", **extra):
    features = {**FEATURES, **({"dateComplete": True} if field == "awardDate" else {})}
    return {"document": document, "template": 3, "condition": condition, "issuerGroup": "ministry",
            "field": field, "found": found, "value": value, "recognised": None, "truth": truth,
            "features": features if found else {}, **extra}


def read_csv(path):
    with path.open(encoding="utf-8", newline="") as file:
        return list(csv.DictReader(file))


def test_ac25_synthetic_csv_has_exactly_the_column_set(tmp_path):
    out = tmp_path / "synthetic.csv"
    dataset.synthetic([row(1, "titleUk", "Грамота", "Грамота")], out, FORMS)
    with out.open(encoding="utf-8", newline="") as file:
        header = next(csv.reader(file))
    assert header == ["document", "template", "condition", "issuerGroup", "field", "featuresVersion", "source",
                      "pages", "angle", "grayRange", "meanConfidence", "lineCount", "lineConfidence", "rule",
                      "issuerSimilarity", "length", "letterShare", "dateComplete", "confidence", "wrong"]
    assert dataset.REAL_COLUMNS == ("document", "person", *dataset.COLUMNS[1:])


def test_ac21_one_row_per_found_field_with_features_and_label(tmp_path):
    out = tmp_path / "synthetic.csv"
    rows = [row(1, "titleUk", "Грамота", "Грамота"), row(1, "awardDate", "2024-03-13", "2024-03-12"),
            row(1, "awardingOrganization", None, "Вчена рада", found=False)]
    stats = dataset.synthetic(rows, out, FORMS)
    written = read_csv(out)
    assert [(r["field"], r["wrong"]) for r in written] == [("titleUk", "0"), ("awardDate", "1")]
    assert written[1]["dateComplete"] == "1"
    assert written[0]["issuerSimilarity"] == ""
    assert written[0]["angle"] == "-9.8"
    assert stats["SCAN"] == {"fields": 3, "notFound": 1, "wrong": 1}


def test_ac25_label_differing_from_java_fails_the_run(tmp_path, capsys):
    rows_file = tmp_path / "rows.jsonl"
    rows_file.write_text(json.dumps(row(1, "titleUk", "Грамота", "Грамота", javaWrong=1), ensure_ascii=False),
                         encoding="utf-8")
    code = dataset.main(["synthetic", "--rows", str(rows_file), "--out", str(tmp_path / "out.csv")])
    assert code == 1
    assert "differ from the Java comparison" in capsys.readouterr().err


def test_ac21_console_shows_wrong_share_per_condition(tmp_path, capsys):
    rows_file = tmp_path / "rows.jsonl"
    rows = [row(1, "titleUk", "Грамота", "Грамота", javaWrong=0),
            row(2, "titleUk", "Подяка", "Грамота", condition="BLUR", javaWrong=1)]
    rows_file.write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in rows), encoding="utf-8")
    assert dataset.main(["synthetic", "--rows", str(rows_file), "--out", str(tmp_path / "out.csv")]) == 0
    printed = capsys.readouterr().out
    assert "| BLUR | 1 | 0 % | 100 % |" in printed
    assert "| SCAN | 1 | 0 % | 0 % |" in printed


def test_ac24_interrupted_csv_write_leaves_no_temporary_file(tmp_path, monkeypatch):
    def broken(*_):
        raise OSError("interrupted")

    monkeypatch.setattr(dataset.os, "replace", broken)
    with pytest.raises(OSError):
        dataset.write_csv(tmp_path / "synthetic.csv", dataset.COLUMNS, [])
    assert list(tmp_path.iterdir()) == []


def test_ac22_not_found_field_gives_no_row(tmp_path):
    out = tmp_path / "synthetic.csv"
    stats = dataset.synthetic([row(1, "titleUk", None, "Грамота", found=False)], out, FORMS)
    assert read_csv(out) == []
    assert stats["SCAN"]["notFound"] == 1


@pytest.fixture
def private_dir(tmp_path):
    directory = tmp_path / "private"
    (directory / "ml").mkdir(parents=True)
    truth = {
        "P1/a.jpg": {"status": "labelled", "kind": "university", "sameAs": None, "titleUk": "Подяка",
                     "awardingOrganization": "Міністерство освіти і науки України", "awardDate": "2023-05-04"},
        "P1/b.jpg": {"status": "labelled", "kind": "university", "sameAs": "P1/a.jpg", "titleUk": "Подяка",
                     "awardingOrganization": "Міністерство освіти і науки України", "awardDate": "2023-05-04"},
        "P2/c.pdf": {"status": "unreadable", "kind": "other", "sameAs": None, "titleUk": None,
                     "awardingOrganization": None, "awardDate": None},
    }
    (directory / "truth.json").write_text(json.dumps(truth, ensure_ascii=False), encoding="utf-8")
    rows = [row("P1/a.jpg", "titleUk", "Подяка"), row("P1/a.jpg", "awardingOrganization",
                                                         "Міністерства освіти і науки України"),
            row("P1/a.jpg", "awardDate", None, found=False), row("P1/b.jpg", "titleUk", "Подяка ректора"),
            row("P2/c.pdf", "titleUk", "Секретне")]
    (directory / "ml" / "rows.jsonl").write_text(
        "\n".join(json.dumps(r, ensure_ascii=False) for r in rows), encoding="utf-8")
    return directory


def test_ac24_real_csv_stays_in_the_private_dir_with_person_and_numbers(private_dir, tmp_path):
    summary = tmp_path / "build" / "real-summary.md"
    dataset.private(private_dir, summary, FORMS)
    written = read_csv(private_dir / "ml" / "real.csv")
    assert [(r["document"], r["person"], r["field"], r["wrong"]) for r in written] == [
        ("1", "P1", "titleUk", "0"), ("1", "P1", "awardingOrganization", "0"), ("1", "P1", "titleUk", "1")]
    assert {r["template"] for r in written} == {"university"}
    assert {r["condition"] for r in written} == {"real"}
    assert {r["issuerGroup"] for r in written} == {"ministry"}


def test_ac24_entries_that_are_not_documents_are_ignored(private_dir, tmp_path):
    truth = json.loads((private_dir / "truth.json").read_text(encoding="utf-8"))
    truth["_note"] = "free text"
    (private_dir / "truth.json").write_text(json.dumps(truth, ensure_ascii=False), encoding="utf-8")
    summary = tmp_path / "build" / "real-summary.md"
    dataset.private(private_dir, summary, FORMS)
    assert "2 labelled, 1 unreadable" in summary.read_text(encoding="utf-8")


def test_ac24_summary_holds_counts_only(private_dir, tmp_path):
    summary = tmp_path / "build" / "real-summary.md"
    dataset.private(private_dir, summary, FORMS)
    text = summary.read_text(encoding="utf-8")
    assert "2 labelled, 1 unreadable" in text
    assert "| P1 | 3 | 33 % |" in text
    for secret in ("a.jpg", "b.jpg", "c.pdf", "Подяка", "Міністер", "2023", "Секретне"):
        assert secret not in text
    assert "More than 40 % of the rows come from P1." in text


def test_ac24_document_outside_person_dirs_is_refused(private_dir, tmp_path):
    truth = json.loads((private_dir / "truth.json").read_text(encoding="utf-8"))
    truth["loose.jpg"] = truth["P1/a.jpg"]
    (private_dir / "truth.json").write_text(json.dumps(truth, ensure_ascii=False), encoding="utf-8")
    with (private_dir / "ml" / "rows.jsonl").open("a", encoding="utf-8") as rows:
        rows.write("\n" + json.dumps(row("loose.jpg", "titleUk", "Подяка"), ensure_ascii=False))
    with pytest.raises(ValueError):
        dataset.private(private_dir, tmp_path / "summary.md", FORMS)


def test_ac24_private_dir_inside_the_repository_is_refused(capsys):
    assert dataset.main(["private", "--dir", str(dataset.ROOT / "build")]) == 1
    assert "outside the repository" in capsys.readouterr().err


def test_ac24_sameas_chain_shares_one_number():
    numbers = dataset.documents({"a": {"sameAs": None}, "b": {"sameAs": "c"}, "c": {"sameAs": "a"},
                                 "d": {"sameAs": "d"}})
    assert numbers["b"] == numbers["c"] == numbers["a"] == 1
    assert numbers["d"] == 4

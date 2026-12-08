"""AC-3.2, AC-3.3, AC-3.5, AC-3.6 and AC-3.7: the study run end to end on a small synthetic and real set."""

import json

import pytest

import study
import study_export
from study_fixture import rows, write

SCHEMES = {"leave-one-person-out", "issuer-5-fold", "synthetic-to-real", "synthetic-plus-real"}


@pytest.fixture(scope="module")
def run(tmp_path_factory):
    base = tmp_path_factory.mktemp("study")
    synthetic = base / "synthetic.csv"
    private = base / "private"
    write(synthetic, rows(documents=180, seed=21, prefix="SYN-DOC-"))
    write(private / "ml" / "real.csv", rows(documents=120, seed=22, persons=4, prefix="REAL-DOC-"))
    out = base / "out"
    code = study.main(["--synthetic", str(synthetic), "--private", str(private), "--out", str(out),
                       "--rounds", "20", "--seed", "3", "--trained-at", "2026-12-03", "--fast"])
    assert code == 0
    return [out]


def results(out):
    return json.loads((out / "results.json").read_text(encoding="utf-8"))


def test_ac32_all_four_schemes_with_the_six_models(run):
    data = results(run[0])

    assert set(data["schemes"]) == SCHEMES
    for scheme in data["schemes"].values():
        assert set(scheme["models"]) == {"M0", "M1", "M2", "M3", "M4", "M5"}


def test_ac33_metrics_with_intervals_and_figures(run):
    lopo = results(run[0])["schemes"]["leave-one-person-out"]["models"]["M1"]

    for name in ("auc", "averagePrecision", "brier", "logLoss", "ece"):
        assert {"value", "low", "high"} <= set(lopo[name])
    for figure in ("reliability-leave-one-person-out.png", "roc-leave-one-person-out.png",
                   "pr-leave-one-person-out.png", "cost.png", "learning-curve.png"):
        assert (run[0] / figure).stat().st_size > 0
    assert len(results(run[0])["learningCurve"]) >= 3


def test_ac34_a_calibrator_per_model(run):
    calibration = results(run[0])["calibration"]

    assert set(calibration) == {"M1", "M2", "M3", "M4", "M5"}
    assert set(calibration.values()) <= {"platt", "isotonic"}


def test_ac35_cost_against_the_07_rule(run):
    cost = results(run[0])["cost"]

    assert [row["ratio"] for row in cost["ratios"]] == [5, 10, 20]
    for row in cost["ratios"]:
        assert row["bayesThreshold"] == pytest.approx(1 / (1 + row["ratio"]), abs=1e-6)
        assert {"atBayesThreshold", "rule07", "bestThreshold", "reviewAll", "reviewNone"} <= set(row)


def test_ac36_export_holds_the_contract_and_no_real_identifiers(run):
    model = json.loads((run[0] / "field-model.json").read_text(encoding="utf-8"))
    text = (run[0] / "field-model.json").read_text(encoding="utf-8")

    assert {"version", "trainedAt", "family", "featuresVersion", "features", "parameters", "calibration",
            "fallback", "calibrationUnits", "metrics"} <= set(model)
    assert model["model"] in {"M1", "M2", "M3", "M4", "M5"}
    assert "REAL-DOC-" not in text and "SYN-DOC-" not in text and '"P1"' not in text
    assert model["calibrationUnits"]["units"] == 120
    study_export.check_leaves(model)


def test_ac36_the_simplest_model_wins_overlapping_intervals():
    scores = {"M1": (0.100, 0.090, 0.110), "M3": (0.095, 0.085, 0.105), "M4": (0.050, 0.045, 0.055)}

    assert study.choose(scores) == "M4"
    scores["M4"] = (0.094, 0.080, 0.108)
    assert study.choose(scores) == "M1"


def test_ac32_ac37_without_a_real_set_a_development_run_that_repeats_exactly(tmp_path):
    synthetic = tmp_path / "synthetic.csv"
    write(synthetic, rows(documents=150, seed=23))
    for name in ("first", "second"):
        code = study.main(["--synthetic", str(synthetic), "--out", str(tmp_path / name), "--rounds", "20",
                           "--trained-at", "2026-12-03", "--fast"])
        assert code == 0

    data = results(tmp_path / "first")
    assert set(data["schemes"]) == {"synthetic-issuer-5-fold"}
    assert data["calibrationUnitsSource"] == "synthetic"
    assert data == results(tmp_path / "second")
    first, second = ((tmp_path / name / "field-model.json").read_text(encoding="utf-8") for name in ("first", "second"))
    assert first == second


def test_ac31_a_missing_real_set_is_refused(tmp_path):
    assert study.main(["--private", str(tmp_path), "--out", str(tmp_path / "out")]) == 2


def test_ac3_baselines_per_field_and_per_field_and_rule_are_reported(run):
    for scheme in results(run[0])["schemes"].values():
        assert set(scheme["baselines"]) == {"field", "field+rule"}
        assert {"value", "low", "high"} <= set(scheme["baselines"]["field+rule"]["auc"])
        assert set(scheme["differences"]) == {"field", "field+rule"}
        assert {"value", "low", "high", "pValue", "rounds"} <= set(scheme["differences"]["field+rule"])
    report = (run[0] / "report.md").read_text(encoding="utf-8")
    assert "Baseline: wrong share per (field, rule)" in report
    assert "Baseline: wrong share per field" in report
    assert "Brier difference" in report
    assert (run[0] / "brier-difference.png").stat().st_size > 0


def test_ac3_the_report_describes_the_real_set_and_its_labels_without_identifiers(run):
    data = results(run[0])["realSet"]
    report = (run[0] / "report.md").read_text(encoding="utf-8")

    assert data["persons"] == 4
    assert data["documents"] == 120
    assert 0 < data["largestTwoShare"] <= 1
    assert sum(cell["rows"] for cell in data["cells"]) == data["rows"]
    assert "## Real set" in report and "## Labels" in report
    assert "| Field | Rule | Rows | Wrong |" in report
    assert "REAL-DOC-" not in report


def test_ac36_with_a_real_set_the_shipped_model_is_fitted_on_the_validated_real_rows(run):
    data = results(run[0])

    assert data["mainScheme"] == "leave-one-person-out"
    assert data["trainingSet"] == "real"
    assert data["calibrationUnitsSource"] == "real"

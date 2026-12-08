"""Tests of the duplicate study (story 3.4.6)."""
import datetime
import json

import numpy as np
import pytest

import duplicates as d

DAY = datetime.date(2024, 5, 17)


def award(**fields) -> dict:
    base = {"id": 0, "person": 1, "titleUk": "Грамота за сумлінну працю", "title": None, "date": DAY,
            "issuer": "Чернівецька міська рада", "category": "university", "file": None}
    return {**base, **fields}


def test_ac6_1_similarity_follows_pg_trgm():
    assert d.similarity("word", "word") == 1.0
    assert d.similarity("word", "") == 0.0
    assert abs(d.similarity("word", "two words") - 4 / 11) < 1e-9
    assert d.similarity("Слово", "слово") == 1.0


def test_ac6_1_comparison_levels():
    same = award()
    assert d.levels(same, award(id=1)) == (0, 0, 0, 0, 1)
    assert d.levels(same, award(id=1, date=DAY + datetime.timedelta(days=2)))[1] == 1
    assert d.levels(same, award(id=1, date=DAY + datetime.timedelta(days=300)))[1] == 2
    assert d.levels(same, award(id=1, date=DAY.replace(year=2026)))[1] == 3
    assert d.levels(same, award(id=1, date=None))[1] == 3
    assert d.levels(same, award(id=1, issuer="ЧЕРНІВЕЦЬКА  міська рада"))[2] == 0
    assert d.levels(same, award(id=1, issuer="Міністерство освіти і науки України"))[2] == 2
    assert d.levels(same, award(id=1, issuer=None))[2] == 3
    assert d.levels(same, award(id=1, category="sport"))[3] == 1
    assert d.levels(award(file="a"), award(id=1, file="a"))[4] == 0
    assert d.levels(same, award(id=1, titleUk="Диплом переможця олімпіади"))[0] == 3


def test_ac6_1_candidates_stay_in_the_block_above_the_similarity():
    awards = [award(), award(id=1), award(id=2, person=2), award(id=3, titleUk="Медаль «За наукові досягнення»")]
    assert [(a["id"], b["id"]) for a, b in d.candidates(awards)] == [(0, 1)]


def test_ac6_2_em_recovers_the_classes_and_orders_them():
    awards, duplicates, series = d.synthetic(42)
    pairs = d.candidates(awards)
    vectors = [d.levels(a, b) for a, b in pairs]
    model = d.fit(vectors)
    truth = [d.label(p, duplicates, series) == "D" for p in pairs]
    found = [d.reported(model, v) for v in vectors]

    assert d.scores(np.array(found), np.array(truth))["f1"] > 0.9
    assert model["theta"]["title"][0][0] > model["theta"]["title"][2][0]
    assert model["theta"]["date"][0][0] > model["theta"]["date"][1][0]
    assert 0 < model["iterations"] <= d.MAX_ITERATIONS


def test_ac6_2_yearly_event_stays_below_and_a_date_typo_with_the_same_file_above():
    model = json.loads(d.SHIPPED.read_text(encoding="utf-8"))["parameters"]

    assert model["classes"] == ["D", "S", "U"]
    assert d.probability(model, d.levels(award(), award(id=1, date=DAY.replace(year=2025)))) < d.MATCH
    typo = award(id=1, date=DAY + datetime.timedelta(days=2))
    assert d.probability(model, d.levels(award(), typo)) >= d.MATCH
    assert d.probability(model, d.levels(award(file="a", issuer=None), {**typo, "file": "a", "issuer": None})) \
        >= d.MATCH


def test_ac6_5_rule_needs_the_same_date():
    assert d.rule(award(), award(id=1))
    assert not d.rule(award(), award(id=1, date=DAY + datetime.timedelta(days=1)))


def test_ac6_5_study_writes_aggregates_only(tmp_path):
    args = type("Args", (), {"seed": 3, "rounds": 20, "private": None, "out": str(tmp_path), "publish": False,
                             "trained_at": "2026-12-04", "starts": 4})()

    results = d.run(args)

    methods = results["sets"][0]["methods"]
    assert set(methods) == {"rule", "em3", "em2", "supervised"}
    assert methods["em3"]["f1"]["value"] > methods["rule"]["f1"]["value"]
    text = (tmp_path / "duplicates.md").read_text(encoding="utf-8")
    assert d.SECTION in text
    assert "Грамота" not in text
    assert "starts" in text
    assert results["shipped"]["starts"]["total"] == 5


def synthetic_vectors(seed: int = 42) -> list[tuple[int, ...]]:
    awards, _, _ = d.synthetic(seed)
    return [d.levels(a, b) for a, b in d.candidates(awards)]


def test_ac19_1_random_starts_are_reproducible_with_the_seed():
    vectors = synthetic_vectors()

    first = d.fit(vectors, starts=3, seed=7)
    again = d.fit(vectors, starts=3, seed=7)

    assert first["starts"] == again["starts"]
    assert first["theta"] == again["theta"]
    assert first["starts"]["total"] == 4


def test_ac19_2_check_refuses_a_duplicate_class_without_close_titles_or_near_dates():
    model = d.fit(synthetic_vectors(), starts=0)
    assert d.plausible(model)

    swapped = d.ordered({"weights": model["weights"][::-1],
                         "theta": {f: rows[::-1] for f, rows in model["theta"].items()}})
    large = {**model, "weights": [0.6, 0.3, 0.1]}
    far = {**model, "theta": {**model["theta"], "date": [model["theta"]["date"][2]] + model["theta"]["date"][1:]}}

    assert d.plausible(swapped)
    assert not d.plausible(large)
    assert not d.plausible(far)


def test_ac19_3_best_passing_start_is_kept_and_agreement_reported():
    model = d.fit(synthetic_vectors(), starts=6, seed=11)
    starts = model["starts"]

    assert d.plausible(model)
    assert 1 <= starts["passing"] <= starts["total"] == 7
    assert 1 <= starts["atBest"] <= starts["passing"]
    assert 0 <= starts["chosen"] < starts["total"]
    heuristic = d.fit(synthetic_vectors(), starts=0)
    assert d.plausible(heuristic)
    assert model["logLikelihood"] >= heuristic["logLikelihood"]
    assert 0 < starts["agreement"] <= 1
    assert starts["logLikelihoodSpread"] >= 0
    assert 0 <= starts["probabilityGap"] <= 1


def test_ac19_3_no_passing_start_keeps_the_heuristic_start(monkeypatch):
    monkeypatch.setattr(d, "plausible", lambda model: False)

    model = d.fit(synthetic_vectors(), starts=2, seed=1)

    assert model["starts"]["passing"] == 0
    assert model["starts"]["chosen"] == 0
    assert "none passes" in d.dependence(model["starts"])


def test_ac19_3_study_refuses_to_publish_without_a_passing_start(monkeypatch, tmp_path):
    monkeypatch.setattr(d, "plausible", lambda model: False)
    monkeypatch.setattr(d, "SHIPPED", tmp_path / "model.json")
    args = type("Args", (), {"seed": 3, "rounds": 5, "private": None, "out": str(tmp_path), "publish": True,
                             "trained_at": "2026-12-08", "starts": 1})()

    with pytest.raises(RuntimeError):
        d.run(args)
    assert not (tmp_path / "model.json").exists()


def test_ac19_3_agreement_is_floored_and_the_gap_raised():
    text = d.dependence({"total": 3, "passing": 3, "atBest": 1, "chosen": 0, "agreement": 0.99996,
                         "logLikelihoodSpread": 0.1, "probabilityGap": 0.00421})

    assert "99.9 %" in text
    assert "0.0043" in text

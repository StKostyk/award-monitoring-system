"""Tests of the duplicate study (story 3.4.6)."""
import datetime
import json

import numpy as np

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
                             "trained_at": "2026-12-04"})()

    results = d.run(args)

    methods = results["sets"][0]["methods"]
    assert set(methods) == {"rule", "em3", "em2", "supervised"}
    assert methods["em3"]["f1"]["value"] > methods["rule"]["f1"]["value"]
    text = (tmp_path / "duplicates.md").read_text(encoding="utf-8")
    assert d.SECTION in text
    assert "Грамота" not in text

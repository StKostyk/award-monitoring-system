"""AC-2.2 and AC-2.5: the label comparison on the fixture shared with the Java comparison (DatasetComparisonTest)."""

import json
from pathlib import Path

import pytest

from compare import issuer_forms, normalise, same, wrong

CASES = json.loads((Path(__file__).parent / "fixtures" / "comparison.json").read_text(encoding="utf-8"))
FORMS = issuer_forms()


@pytest.mark.parametrize("case", CASES, ids=[case["case"] for case in CASES])
def test_ac22_label_matches_the_java_comparison(case):
    assert wrong(case["field"], case["value"], case["recognised"], case["truth"], FORMS) == case["wrong"]


def test_ac22_normalise_folds_like_the_backend():
    assert normalise("  «Подяка»  м’яч — Х ") == "подяка м'яч - х"
    assert normalise(None) == ""


def test_ac22_empty_truth_is_never_equal():
    assert not same("", "")
    assert not same(None, None)


def test_ac22_issuer_list_holds_both_forms():
    assert FORMS[normalise("Міністерство освіти і науки України")] == \
        FORMS[normalise("Міністерства освіти і науки України")]

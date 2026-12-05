"""Tests of the kind word study and renderer (story 3.4.10)."""
import json
import random

import numpy as np

import kind as k
import kind_pages as pages


def test_ac5_truth_titles_map_to_the_kind_classes():
    assert k.truth_class("Почесна грамота") == "грамота"
    assert k.truth_class("DIPLOMA of participation") == "diploma"
    assert k.truth_class("Подяка") == "подяка"
    assert k.truth_class("European record") == k.OTHER
    assert k.truth_class(None) == k.OTHER


def test_ac5_a_band_takes_the_kind_only_when_it_holds_the_kind_word(tmp_path):
    (tmp_path / "labels.jsonl").write_text("\n".join(json.dumps(x, ensure_ascii=False) for x in (
        {"file": "a.png", "kind": "диплом", "box": [100, 100, 500, 200]},
        {"file": "b.png", "kind": "other", "box": None})), encoding="utf-8")
    rows = [{"file": "a.png", "left": "95", "top": "95", "width": "410", "height": "110"},
            {"file": "a.png", "left": "100", "top": "400", "width": "300", "height": "50"},
            {"file": "a.png", "left": "100", "top": "150", "width": "1500", "height": "400"},
            {"file": "b.png", "left": "0", "top": "0", "width": "10", "height": "10"}]

    labels = k.label_synthetic(rows, tmp_path)

    assert labels.tolist() == ["диплом", k.OTHER, None, k.OTHER]


def test_ac2_the_answer_is_the_best_kind_over_bands_and_ignores_other():
    classes = ["диплом", "грамота", k.OTHER]
    p = np.array([[0.1, 0.2, 0.7], [0.6, 0.3, 0.1]])

    assert k.answer(p, classes) == ("диплом", 0.6)
    assert k.answer(np.zeros((0, 0)), classes) == (k.OTHER, 0.0)


def test_ac5_platt_calibration_is_monotonic_and_follows_the_outcomes():
    rng = np.random.default_rng(1)
    scores = rng.uniform(0.2, 0.99, 400)
    right = rng.uniform(size=400) < scores

    a, b = k.platt(scores, right)
    p = k.calibrated(np.array([0.3, 0.6, 0.9]), a, b)

    assert a > 0
    assert p[0] < p[1] < p[2]
    assert k.equal_width_ece(k.calibrated(scores, a, b), right) < 0.08


def test_ac5_the_threshold_is_the_lowest_with_enough_precision():
    p = np.array([0.95] * 20 + [0.5] * 20)
    right = np.array([True] * 20 + [False] * 20)

    assert k.threshold(p, right) == 0.51
    assert k.threshold(np.array([0.9] * 5), np.array([True] * 5)) == 1.0
    assert k.clopper(10, 10)[1] == 1.0
    assert 0.0 < k.clopper(5, 10)[0] < 0.5 < k.clopper(5, 10)[1] < 1.0


def test_ac2_softmax_probabilities_sum_to_one():
    x = np.array([[1.0, 2.0], [0.0, -1.0]])
    p = k.probabilities(x, np.zeros(2), np.ones(2), np.array([[1.0, 0.0], [0.0, 1.0], [0.0, 0.0]]), np.zeros(3))

    assert np.allclose(p.sum(axis=1), 1.0)
    assert p[0, 1] > p[0, 0]


def test_ac2_a_page_is_rendered_with_its_kind_box_inside_the_page():
    files = pages.font_files()
    rng = random.Random(7)

    page, kind, box = pages.render_page(files, rng)

    assert kind in (*pages.KINDS, pages.OTHER)
    if box is not None:
        assert 0 <= box[0] < box[2] <= page.width and 0 <= box[1] < box[3] <= page.height


def test_ac5_the_field_study_keeps_the_sections_of_the_other_studies():
    import study

    old = "# Report\n\nold body\n\n## Duplicate model (3.4.6)\n\ndup\n\n## Kind word classifier (3.4.10)\n\nkind\n"

    text = study.with_other_studies("# Report\n\nnew body\n", old)

    assert text.startswith("# Report\n\nnew body")
    assert "## Duplicate model (3.4.6)\n\ndup" in text
    assert text.rstrip().endswith("## Kind word classifier (3.4.10)\n\nkind")
    assert "old body" not in text

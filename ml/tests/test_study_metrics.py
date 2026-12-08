"""AC-3.3 and AC-3.5: the metric functions, the cluster bootstrap and the Bayes threshold."""

import math

import numpy as np
import pytest

import study_metrics as metrics


def test_ac33_brier_and_log_loss_on_known_vectors():
    p = np.array([0.1, 0.9, 0.5, 0.2])
    y = np.array([0, 1, 1, 0])

    assert metrics.brier(p, y) == pytest.approx((0.01 + 0.01 + 0.25 + 0.04) / 4)
    expected = -(math.log(0.9) + math.log(0.9) + math.log(0.5) + math.log(0.8)) / 4
    assert metrics.log_loss(p, y) == pytest.approx(expected)


def test_ac33_ece_uses_fifteen_equal_mass_bins():
    rng = np.random.default_rng(1)
    p = rng.uniform(size=1500)
    y = (rng.uniform(size=1500) < p).astype(int)

    bins = metrics.equal_mass_bins(p, 15)

    assert len(bins) == 15
    assert {len(b) for b in bins} == {100}
    assert metrics.ece(p, y) < 0.06
    assert metrics.ece(np.full(1500, 0.9), np.zeros(1500, dtype=int)) == pytest.approx(0.9)


def test_ac33_brier_decomposition_sums_when_predictions_are_constant_within_bins():
    p = np.repeat(np.linspace(0.05, 0.95, 15), 20)
    rng = np.random.default_rng(2)
    y = (rng.uniform(size=p.size) < p).astype(int)

    parts = metrics.decomposition(p, y)

    assert parts["reliability"] - parts["resolution"] + parts["uncertainty"] == pytest.approx(parts["brier"])
    assert parts["residual"] == pytest.approx(0.0, abs=1e-12)


def test_ac33_auc_is_nan_with_one_class():
    assert math.isnan(metrics.auc(np.array([0.2, 0.4]), np.array([0, 0])))


def test_ac33_cluster_bootstrap_is_deterministic_and_brackets_the_value():
    rng = np.random.default_rng(3)
    p = rng.uniform(size=400)
    y = (rng.uniform(size=400) < p).astype(int)
    clusters = np.array([f"c{i % 8}" for i in range(400)])

    first = metrics.summary(p, y, clusters, rounds=200, seed=7)
    second = metrics.summary(p, y, clusters, rounds=200, seed=7)

    assert first == second
    for name in ("auc", "averagePrecision", "brier", "logLoss", "ece"):
        assert first[name]["low"] <= first[name]["high"]
    for name in ("auc", "brier"):
        assert first[name]["low"] <= first[name]["value"] <= first[name]["high"]
    assert set(first["brierParts"]) == {"reliability", "resolution", "uncertainty", "brier", "residual"}


def test_ac35_bayes_threshold_for_the_three_cost_ratios():
    assert [metrics.bayes_threshold(r) for r in (5, 10, 20)] == pytest.approx([1 / 6, 1 / 11, 1 / 21])


def test_ac35_document_cost_counts_reviews_and_missed_wrong_documents():
    worst = np.array([0.05, 0.30, 0.60, 0.10])
    wrong = np.array([0, 0, 1, 1])

    # threshold 0.2: document 2 reviewed without need, document 3 reviewed with need, document 4 missed
    assert metrics.document_cost(worst > 0.2, wrong, ratio=10) == pytest.approx((1 + 10) / 4)


def test_ac35_the_bayes_threshold_minimises_the_expected_cost_of_one_field():
    p = np.linspace(0.001, 0.999, 999)
    for ratio in (5, 10, 20):
        expected = np.where(p > metrics.bayes_threshold(ratio), 1 - p, ratio * p)
        assert np.all(expected <= np.minimum(1 - p, ratio * p) + 1e-12)


def _clustered(seed: int, size: int = 400) -> tuple:
    rng = np.random.default_rng(seed)
    p = rng.uniform(size=size)
    y = (rng.uniform(size=size) < p).astype(int)
    return p, y, np.array([f"c{i % 10}" for i in range(size)])


def test_ac1_identical_predictions_differ_by_zero_in_every_round():
    p, y, clusters = _clustered(4)

    out = metrics.paired_difference(p, p.copy(), y, clusters, rounds=200, seed=7)

    assert out == {"value": 0.0, "low": 0.0, "high": 0.0, "pValue": 1.0, "rounds": 200}


def test_ac1_a_clearly_better_model_has_an_interval_below_zero():
    p, y, clusters = _clustered(5)
    worse = np.clip(p + 0.3 * (1 - 2 * y), 0, 1)

    out = metrics.paired_difference(p, worse, y, clusters, rounds=300, seed=7)

    assert out["value"] == pytest.approx(metrics.brier(p, y) - metrics.brier(worse, y))
    assert out["low"] <= out["value"] <= out["high"] < 0
    assert out["pValue"] < 0.01


def test_ac1_both_predictions_share_the_resampled_clusters():
    p, y, clusters = _clustered(6)
    shifted = np.clip(p + 0.05, 0, 1)

    paired = metrics.paired_difference(p, shifted, y, clusters, rounds=300, seed=7)
    separate_a = metrics.summary(p, y, clusters, rounds=300, seed=7)["brier"]
    separate_b = metrics.summary(shifted, y, clusters, rounds=300, seed=8)["brier"]

    assert paired["high"] - paired["low"] < (separate_a["high"] - separate_a["low"]
                                             + separate_b["high"] - separate_b["low"]) / 4
    assert metrics.paired_difference(p, shifted, y, clusters, rounds=300, seed=7) == paired


def test_ac1_without_rounds_the_difference_has_no_interval():
    p, y, clusters = _clustered(7)

    out = metrics.paired_difference(p, np.clip(p + 0.1, 0, 1), y, clusters, rounds=0, seed=7)

    assert out["rounds"] == 0
    assert math.isnan(out["low"]) and math.isnan(out["high"]) and math.isnan(out["pValue"])

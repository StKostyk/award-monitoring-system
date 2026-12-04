"""AC-3.1, AC-3.2 and AC-3.4: the six models, grouped tuning inside the training folds and the calibrator choice."""

import numpy as np
import pytest

import study
import study_data
import study_models
from study_fixture import rows


@pytest.fixture(scope="module")
def data():
    return study_data.build(rows(documents=240, seed=11), "synthetic")


@pytest.mark.parametrize("name", ["M0", "M1", "M2", "M3", "M4", "M5"])
def test_ac31_every_model_fits_and_predicts_probabilities(data, name):
    fitted = study_models.fit_tuned(study_models.MODELS[name], data, "issuer", seed=1, fast=True)

    p = fitted.predict(data)

    assert p.shape == (data.size,)
    assert np.all((p >= 0) & (p <= 1))


def test_ac31_random_intercept_gives_an_unseen_issuer_zero(data):
    model = study_models.RandomIntercept(c=1.0, sigma=1.0).fit(data)
    unseen = study_data.subset(data, np.arange(data.size) < 5)
    unseen.issuer[:] = "never-seen"

    assert model.intercepts.get("never-seen") is None
    np.testing.assert_allclose(model.predict(unseen), model.predict_fixed(unseen))


def test_ac31_random_intercept_shrinks_towards_zero_with_a_small_variance(data):
    wide = study_models.RandomIntercept(c=1.0, sigma=3.0).fit(data)
    narrow = study_models.RandomIntercept(c=1.0, sigma=0.01).fit(data)

    assert max(map(abs, narrow.intercepts.values())) < max(map(abs, wide.intercepts.values()))


def test_ac32_tuning_never_sees_the_test_groups(data):
    seen = []
    model = study_models.MODELS["M1"]
    train = study_data.subset(data, data.issuer != "ministry")

    study_models.fit_tuned(model, train, "issuer", seed=1, fast=True,
                           observe=lambda inner: seen.append(set(inner.issuer)))

    assert seen and all("ministry" not in groups and groups < set(train.issuer) for groups in seen)


def test_ac34_the_calibration_with_the_lower_held_out_brier_score_is_kept():
    rng = np.random.default_rng(5)
    raw = rng.uniform(size=600)
    y = (rng.uniform(size=600) < raw ** 3).astype(int)
    calibrators = study_models.fit_calibrators(raw[:300], y[:300])
    held_out = {name: c.apply(raw[300:]) for name, c in calibrators.items()}

    choice = study.pick_calibration(held_out, y[300:])

    briers = {name: np.mean((p - y[300:]) ** 2) for name, p in held_out.items()}
    assert choice == min(briers, key=briers.get)
    assert study.pick_calibration({"platt": np.full(4, 0.5), "isotonic": np.full(4, 0.5)},
                                  np.array([0, 1, 0, 1])) == "platt"


def test_ac32_a_training_set_of_one_group_is_tuned_on_document_folds(data):
    seen = []
    one = study_data.subset(data, data.issuer == "ministry")

    fitted = study_models.fit_tuned(study_models.MODELS["M3"], one, "issuer", seed=1, fast=True,
                                    observe=lambda inner: seen.append(set(inner.document)))

    assert len(seen) == 3 and all(documents < set(one.document) for documents in seen)
    assert set(fitted.calibrators) == {"platt", "isotonic"}


def test_ac3_lookup_baseline_predicts_the_training_wrong_share_of_its_cell(data):
    baseline = study_models.Lookup(("field", "rule")).fit(data)
    keys = baseline.keys(data)
    predicted = baseline.predict(data)

    first = keys[0]
    cell = np.array([key == first for key in keys])
    assert predicted[0] == pytest.approx(data.y[cell].mean())
    assert np.all((predicted >= 0) & (predicted <= 1))


def test_ac3_lookup_baseline_gives_an_unseen_cell_the_overall_share(data):
    keys = study_models.Lookup(("field",)).keys(data)
    unseen = np.array([key != keys[0] for key in keys])
    baseline = study_models.Lookup(("field",)).fit(study_data.subset(data, unseen))

    assert baseline.predict(data)[0] == pytest.approx(data.y[unseen].mean())

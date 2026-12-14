from pathlib import Path

import numpy as np
import onnxruntime as ort
import pytest
import torch

from sounddoctor.features import augment, features, mono, personalized, segments, RATE, LENGTH
from sounddoctor.networks import fit
from sounddoctor.evaluate import evaluate, threshold
from training.prepare import split_by_unit


def test_resample_and_channels():
    t = np.arange(48000 * 10) / 48000
    tone = np.sin(2 * np.pi * 500 * t)
    x = mono(np.stack([tone, tone], axis=1), 48000)
    assert len(x) == LENGTH
    v, image = features(x, "fan")
    assert v[9] == pytest.approx(500)
    assert v[0] == pytest.approx(2**-.5, rel=.002)
    assert image.shape == (48, 64)
    assert np.isfinite(v).all()


def test_invalid():
    for values in (np.zeros(LENGTH), np.zeros(10), np.full(LENGTH, np.nan)):
        with pytest.raises(ValueError):
            features(values, "pump")


def test_groups_augmentation():
    split = split_by_unit(["00", "02", "04", "06"] * 2)
    assert split == {"00": "train", "02": "train", "04": "validation", "06": "test"}
    with pytest.raises(ValueError):
        split_by_unit(["00", "02"])
    x = np.sin(2 * np.pi * np.arange(LENGTH * 2) * 200 / RATE)
    a, b = segments(x)
    modified = augment(a, np.random.default_rng(0))
    assert len(modified) == len(a)
    assert not np.allclose(modified, b)


def test_portable_distance():
    runtime = ort.InferenceSession("android-app/app/src/main/assets/distance.onnx", providers=["CPUExecutionProvider"])
    rng = np.random.default_rng(7)
    for _ in range(10):
        a, b = rng.dirichlet(np.ones(48), size=2).astype("float32")
        score = runtime.run(None, {"scan": a, "reference": b})[0]
        assert float(score) == pytest.approx(np.abs(a - b).sum() / 2, abs=1e-6)


def test_metrics():
    y = [0, 0, 1, 1]
    v = [.1, .5, .3, .8]
    result = evaluate(y, v, .4)
    assert result["confusion"] == [[1, 1], [1, 1]]
    assert result["roc_auc"] == .75
    assert threshold(y, v) == .3
    baseline = np.random.default_rng(0).normal(size=(15, 8))
    assert personalized(baseline.mean(0), baseline)["mahalanobis"] == 0


@pytest.mark.parametrize("name", ["cnn", "mobile", "autoencoder"])
def test_conversion(name, tmp_path):
    torch.set_num_threads(1)
    x = np.random.default_rng(72).normal(size=(4, 1, 48, 64)).astype("float32")
    model = fit(name, x, np.array([0, 0, 1, 1]), "cpu", 1)
    f = tmp_path / "model.onnx"
    inp = torch.from_numpy(x)
    torch.onnx.export(model, inp, f, opset_version=17, dynamo=False, input_names=["mel"])
    actual = ort.InferenceSession(str(f), providers=["CPUExecutionProvider"]).run(None, {"mel": x})[0]
    np.testing.assert_allclose(actual, model(inp).detach().numpy(), atol=1e-5)


def test_no_leakage_when_prepared():
    import pandas as pd
    files = list(Path("datasets/processed").glob("*/manifest.csv"))
    if not files:
        pytest.skip("No research data in this checkout")
    for path in files:
        frame = pd.read_csv(path)
        assert frame.groupby("unit").split.nunique().max() == 1
        assert frame.groupby("sha256").split.nunique().max() == 1
        assert not frame.loc[frame.split != "train", "copy"].any()

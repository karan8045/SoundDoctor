"""Fit and compare research models on grouped data. Never deploy automatically."""
import argparse
import json
import pickle
from pathlib import Path
from time import perf_counter
import numpy as np
import onnxruntime as ort
from onnxruntime.quantization import quantize_dynamic, QuantType
import psutil
import torch
from sklearn.ensemble import IsolationForest, RandomForestClassifier
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler
from sklearn.svm import SVC

from sounddoctor.evaluate import evaluate, threshold
from sounddoctor.networks import fit


def train(kind, device, epochs):
    torch.set_num_threads(2)
    data = np.load(f"datasets/processed/{kind}/features.npz")
    folder = Path("runs") / kind
    folder.mkdir(parents=True, exist_ok=True)
    train, valid, test = (data["split"] == name for name in ["train", "validation", "test"])
    x, y, images = data["x"], data["y"], data["images"][:, None]
    report = dict(machine=kind, dataset=str(data["version"]), epochs=epochs, device=device,
                  examples=[int(s.sum()) for s in (train, valid, test)], models={})
    candidates = {}

    def register(name, predict, features, size, **extra):
        val = predict(features[valid])
        cut = threshold(y[valid], val)
        validation = evaluate(y[valid], val, cut)
        if name in candidates and validation["roc_auc"] <= candidates[name][0]["validation"]["roc_auc"]:
            return
        candidates[name] = (dict(validation=validation, cutoff=cut, bytes=size, **extra), predict, features)

    for c in [.1, 1., 10.]:
        for name, clf in [("logistic", LogisticRegression(C=c, max_iter=2000, class_weight="balanced")),
                          ("svm", SVC(C=c, class_weight="balanced"))]:
            pipe = make_pipeline(StandardScaler(), clf).fit(x[train], y[train])
            register(name, pipe.decision_function, x, len(pickle.dumps(pipe)), C=c)
    forest = RandomForestClassifier(n_estimators=100, random_state=72, class_weight="balanced").fit(x[train], y[train])
    register("forest", lambda z: forest.predict_proba(z)[:, 1], x, len(pickle.dumps(forest)))
    iso = IsolationForest(random_state=72).fit(x[train & (y == 0)])
    register("isolation", lambda z: -iso.score_samples(z), x, len(pickle.dumps(iso)))

    for name in ["cnn", "mobile", "autoencoder"]:
        model = fit(name, images[train], y[train], device, epochs)
        path = folder / (name + ".onnx")
        sample = images[valid][:1]
        torch.onnx.export(model, torch.from_numpy(sample), path, input_names=["mel"], output_names=["score"],
                          dynamic_axes={"mel": {0: "batch"}, "score": {0: "batch"}}, opset_version=17, dynamo=False)
        options = ort.SessionOptions()
        options.intra_op_num_threads = 1
        session = ort.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])
        def infer(z, session=session):
            return session.run(None, {"mel": z})[0]
        with torch.no_grad():
            np.testing.assert_allclose(infer(sample), model(torch.from_numpy(sample)).numpy(), rtol=1e-4, atol=1e-5)
        register(name, infer, images, path.stat().st_size)
        if name == "mobile":
            quant = folder / "mobile-linear-int8.onnx"
            quantize_dynamic(path, quant, op_types_to_quantize=["Gemm", "MatMul"], weight_type=QuantType.QInt8)
            qsession = ort.InferenceSession(str(quant), options, providers=["CPUExecutionProvider"])
            register("mobile_linear_int8", lambda z: qsession.run(None, {"mel": z})[0], images, quant.stat().st_size)
    report["candidate_by_validation_auc"] = max(candidates, key=lambda n: candidates[n][0]["validation"]["roc_auc"])
    for name, (entry, predict, features) in candidates.items():
        scores = predict(features[test])
        entry["test"] = evaluate(y[test], scores, entry["cutoff"])
        durations = []
        for row in features[test]:
            start = perf_counter()
            predict(row[None])
            durations.append(1000 * (perf_counter() - start))
        entry["median_cpu_ms"] = float(np.median(durations))
        entry["process_rss_bytes"] = psutil.Process().memory_info().rss
        # Exploratory Platt mapping only. The validation unit is too small for deployment.
        val = predict(features[valid])[:, None]
        calibrator = LogisticRegression().fit(val, y[valid])
        prob = calibrator.predict_proba(scores[:, None])[:, 1]
        entry["exploratory_brier"] = float(np.mean((prob - y[test])**2))
        report["models"][name] = entry
        print(name, entry["test"])
    (folder / "evaluation.json").write_text(json.dumps(report, indent=2) + "\n")
    (folder / "MODEL_CARD.md").write_text(
        f"# {kind} experiment\n\nManifest {report['dataset']}. Custom unit-disjoint split. "
        f"Validation AUC candidate {report['candidate_by_validation_auc']}. "
        "See evaluation.json for every metric. Research only. No phone validation or physical diagnosis. "
        "Data terms and attribution in DATASET_CARD.md.\n")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("kind", choices=["fan", "pump", "motor"])
    p.add_argument("--device", choices=["cpu", "mps", "cuda"], default="cpu")
    p.add_argument("--epochs", type=int, default=8)
    train(**vars(p.parse_args()))

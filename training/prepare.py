"""Prepare a custom supervised split of labeled DCASE development clips, not an official score."""
import argparse
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import re
from zipfile import ZipFile

import numpy as np
import pandas as pd
import soundfile as sf
from sounddoctor.features import augment, features, mono, segments


def sources(kind):
    base = Path("datasets/raw")
    archive = base / f"dev_data_{kind}.zip"
    if archive.exists():
        with ZipFile(archive) as data:
            for item in sorted(data.infolist(), key=lambda i: i.filename):
                if "/test/" in item.filename and item.filename.endswith(".wav") and item.file_size < 10**7:
                    yield Path(item.filename).name, data.read(item)
    else:
        for path in sorted((base / kind).glob("*.wav")):
            yield path.name, path.read_bytes()


def split_by_unit(ids):
    units = sorted(set(ids))
    if len(units) < 3:
        raise ValueError("Need at least three distinct machine IDs")
    return dict(zip(units, ["train"] * (len(units) - 2) + ["validation", "test"]))


def prepare(kind, copies):
    output = Path("datasets/processed") / kind
    output.mkdir(parents=True, exist_ok=True)
    seen, rows, vectors, images = set(), [], [], []
    files = [(name, re.fullmatch(r"(normal|anomaly)_id_(\d+)_\d+\.wav", name)) for name, _ in sources(kind)]
    split = split_by_unit(m[2] for _, m in files if m)
    rng = np.random.default_rng(72)
    for name, data in sources(kind):
        match = re.fullmatch(r"(normal|anomaly)_id_(\d+)_\d+\.wav", name)
        if not match:
            continue
        label, unit = match.groups()
        raw, rate = sf.read(BytesIO(data))
        x = mono(raw, rate)
        digest = sha256(x.astype("<f4").tobytes()).hexdigest()
        if digest in seen:
            continue
        seen.add(digest)
        for index, clip in enumerate(segments(x)):
            for copy in range(1 + (copies if split[unit] == "train" else 0)):
                vector, image = features(augment(clip, rng) if copy else clip, kind)
                rows.append(dict(name=name, unit=unit, label=int(label == "anomaly"), rate=rate,
                                 split=split[unit], segment=index, copy=copy, sha256=digest))
                vectors.append(vector)
                images.append(image)
    frame = pd.DataFrame(rows)
    if frame.empty or frame.groupby("split").label.nunique().min() < 2 or frame.split.nunique() != 3:
        raise ValueError("Need both labels on each split")
    manifest = frame.to_csv(index=False)
    version = sha256(manifest.encode()).hexdigest()
    (output / "manifest.csv").write_text(manifest)
    np.savez_compressed(output / "features.npz", x=vectors, images=images, y=frame.label.values,
                        split=frame.split.to_numpy(dtype=str), version=version)
    print(kind, version, frame.groupby(["split", "label"]).size())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("kind", choices=["pump", "fan", "motor"])
    parser.add_argument("--copies", type=int, default=1)
    args = parser.parse_args()
    prepare(args.kind, args.copies)

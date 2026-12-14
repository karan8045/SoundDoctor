from pathlib import Path
import sys
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd

folder = Path("datasets/processed") / sys.argv[1]
frame = pd.read_csv(folder / "manifest.csv")
data = np.load(folder / "features.npz")
print(frame.groupby(["split", "unit", "label"]).size())
fig, axes = plt.subplots(1, 2, figsize=(10, 4), layout="constrained")
for label, name in enumerate(["Normal", "Anomaly"]):
    selected = (frame.split == "train") & (frame.label == label) & (frame["copy"] == 0)
    axes[label].imshow(data["images"][selected].mean(0), origin="lower", aspect="auto", cmap="magma")
    axes[label].set(title=name, xlabel="Time bin", ylabel="Mel band")
fig.savefig(folder / "training.png")

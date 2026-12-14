# Model artifacts

Regenerate the deterministic total variation graph with `python models/export_distance.py`. The [Android asset](../android-app/app/src/main/assets/distance.onnx) has no learned parameters. See the [model card](../MODEL_CARD.md).

Running the research scripts separately produces local CNN, autoencoder, depthwise model and partially quantized ONNX graphs under runs/fan and runs/pump. The code verifies float graph parity with PyTorch on a validation example and tests quantized inference separately. These files are research outputs from data with noncommercial terms. They have no direct role in mobile screening.
